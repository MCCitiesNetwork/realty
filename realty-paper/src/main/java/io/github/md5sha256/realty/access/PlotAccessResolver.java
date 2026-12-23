package io.github.md5sha256.realty.access;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.github.md5sha256.realty.database.entity.PlotAccessEntity;
import io.github.md5sha256.realty.localisation.MessageKeys;
import io.github.md5sha256.realty.party.FirmLookup;
import io.github.md5sha256.realty.party.FirmStaff;
import io.github.md5sha256.realty.party.PartyName;
import io.github.md5sha256.realty.party.PartyPlaceholders;
import io.github.md5sha256.realty.party.PartyRefusal;
import io.github.md5sha256.realty.party.PartyResolver;
import io.github.md5sha256.realty.party.PartyType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.stream.Collectors;

/**
 * Finds who a {@link PlotAccessName} names. Both methods ask Treasury, Business and the database, so
 * call them on the database executor.
 */
public final class PlotAccessResolver {

    /** Who can be let in. A system account has no people. */
    public static final Set<PartyType> ACCEPTED = Collections.unmodifiableSet(
            EnumSet.of(PartyType.PLAYER, PartyType.GOVERNMENT, PartyType.BUSINESS, PartyType.GROUP));

    private final PartyResolver parties;
    private final FirmLookup firms;
    private final FirmStaff staff;
    private final RealtyBackend backend;
    private final Function<UUID, String> playerNames;
    private final IntFunction<String> accountNames;

    /**
     * @param playerNames  a player's last known name, which may be read from disk
     * @param accountNames an account's name in Treasury, or {@code #<id>} for one without a name
     */
    public PlotAccessResolver(@NotNull PartyResolver parties, @NotNull FirmLookup firms, @NotNull FirmStaff staff,
                              @NotNull RealtyBackend backend, @NotNull Function<UUID, String> playerNames,
                              @NotNull IntFunction<String> accountNames) {
        this.parties = parties;
        this.firms = firms;
        this.staff = staff;
        this.backend = backend;
        this.playerNames = playerNames;
        this.accountNames = accountNames;
    }

    /**
     * A firm must be open and have the role, and Business must be running to say so. A name without a
     * prefix is only ever a player: a firm can take the name of a player the server has forgotten, and its
     * whole staff would be let in instead.
     */
    public @NotNull AccessTarget toAdd(@NotNull PlotAccessName name, @Nullable UUID sender) {
        if (namesFirm(name.name()) && this.firms.current().isEmpty()) {
            return refused(MessageKeys.ACCESS_BUSINESS_REQUIRED, name);
        }
        AccessTarget target = resolve(name, sender);
        if (name.name() instanceof PartyName.Bare bare) {
            return switch (target) {
                case AccessTarget.Entry entry -> needsPrefix(PartyType.of(entry.account().kind()), bare);
                case AccessTarget.Group _ -> needsPrefix(PartyType.GROUP, bare);
                case AccessTarget.Player _, AccessTarget.Refused _ -> target;
            };
        }
        return target instanceof AccessTarget.Entry entry && entry.account().kind() == AccountKind.BUSINESS
                ? openFirm(name, entry) : target;
    }

    private static @NotNull AccessTarget needsPrefix(@NotNull PartyType type, @NotNull PartyName.Bare name) {
        return new AccessTarget.Refused(new PartyRefusal(MessageKeys.ACCESS_NAME_NEEDS_PREFIX, name.shown(),
                Map.of(PartyPlaceholders.EXAMPLE, type.typed(name.name()))));
    }

    /**
     * Finds who to remove among those who have access to the region, so that an account that has since
     * been archived, a role the firm has deleted and a player the server no longer knows by name can
     * all still be removed. A name that fits nobody there is resolved as any other.
     *
     * @param members the region's member players, read on the main thread
     */
    public @NotNull AccessTarget toRemove(@NotNull PlotAccessName name, @NotNull WorldGuardRegion region,
                                          @NotNull Set<UUID> members, @Nullable UUID sender) {
        List<AccessTarget> found = new ArrayList<>();
        for (PlotAccessEntity entry : this.backend.plotAccess(region.region().getId(), region.world().getUID())
                .entries()) {
            FirmStaff.Result firm = entry.accountKind() == AccountKind.BUSINESS
                    ? this.staff.forAccount(entry.accountId()) : new FirmStaff.Result.NoFirm();
            String shown = firm instanceof FirmStaff.Result.Staff staffed ? staffed.name()
                    : this.accountNames.apply(entry.accountId());
            if (PartyName.same(entry.roleName(), name.role()) && names(name.name(), entry, shown)) {
                found.add(new AccessTarget.Entry(new Party.Account(entry.accountId(), entry.accountKind()),
                        entry.roleName(), shown));
            }
        }
        Optional<String> playerName = playerName(name);
        if (playerName.isPresent()) {
            for (UUID member : members) {
                String known = this.playerNames.apply(member);
                if (PartyName.same(known, playerName.get()) || member.toString().equals(playerName.get())) {
                    found.add(new AccessTarget.Player(member, known));
                }
            }
        }
        if (found.size() == 1) {
            return found.getFirst();
        }
        if (found.isEmpty()) {
            return toRemoveUnmatched(name, sender);
        }
        // Two players can be known by one name, when one has given it up. Only their ids tell them apart.
        boolean namesakes = found.stream().filter(AccessTarget.Player.class::isInstance).count() > 1;
        String choices = found.stream().map(target -> typedExactly(target, namesakes))
                .collect(Collectors.joining(", "));
        return new AccessTarget.Refused(new PartyRefusal(MessageKeys.PARTY_AMBIGUOUS_NAME, name.name().shown(),
                Map.of(PartyPlaceholders.CHOICES, choices)));
    }

    /** What a sender types to mean this target and no other. */
    private static @NotNull String typedExactly(@NotNull AccessTarget target, boolean playerById) {
        return switch (target) {
            case AccessTarget.Player player ->
                    PartyType.PLAYER.typed(playerById ? player.id().toString() : player.name());
            case AccessTarget.Group group -> PartyType.GROUP.typed(group.name());
            case AccessTarget.Entry entry -> new PlotAccessName(new PartyName.TypedId(
                    PartyType.of(entry.account().kind()), entry.account().accountId()), entry.role()).typed();
            case AccessTarget.Refused refused -> refused.refusal().name();
        };
    }

    /** @param shown the entry's firm or account name */
    private static boolean names(@NotNull PartyName name, @NotNull PlotAccessEntity entry, @NotNull String shown) {
        PartyType type = PartyType.of(entry.accountKind());
        return switch (name) {
            case PartyName.Id id -> id.accountId() == entry.accountId();
            case PartyName.TypedId id -> id.accountId() == entry.accountId() && id.type() == type;
            case PartyName.Typed typed -> typed.type() == type && PartyName.same(typed.name(), shown);
            case PartyName.Bare bare -> PartyName.same(bare.name(), shown);
        };
    }

    private static @NotNull Optional<String> playerName(@NotNull PlotAccessName name) {
        return switch (name.name()) {
            case PartyName.Bare bare -> Optional.of(bare.name());
            case PartyName.Typed typed when typed.type() == PartyType.PLAYER -> Optional.of(typed.name());
            default -> Optional.empty();
        };
    }

    private @NotNull AccessTarget toRemoveUnmatched(@NotNull PlotAccessName name, @Nullable UUID sender) {
        AccessTarget target = resolve(name, sender);
        return target instanceof AccessTarget.Entry entry && entry.account().kind() == AccountKind.BUSINESS
                && this.staff.forAccount(entry.account().accountId()) instanceof FirmStaff.Result.Staff firm
                ? new AccessTarget.Entry(entry.account(), entry.role(), firm.name()) : target;
    }

    private static boolean namesFirm(@NotNull PartyName name) {
        return name instanceof PartyName.Typed typed && typed.type() == PartyType.BUSINESS
                || name instanceof PartyName.TypedId id && id.type() == PartyType.BUSINESS;
    }

    private @NotNull AccessTarget resolve(@NotNull PlotAccessName name, @Nullable UUID sender) {
        // WorldGuard takes any permission group, so one named with its prefix needs no account.
        if (name.name() instanceof PartyName.Typed typed && typed.type() == PartyType.GROUP) {
            return new AccessTarget.Group(typed.name());
        }
        return switch (this.parties.resolve(name.name(), ACCEPTED, sender)) {
            case PartyRefusal refusal -> new AccessTarget.Refused(refusal);
            case PartyResolver.Resolution.Resolved found -> switch (found.party()) {
                case Party.Personal player -> new AccessTarget.Player(player.playerUuid(), name.name().shown());
                case Party.Group group -> new AccessTarget.Group(group.groupName());
                case Party.Account account -> new AccessTarget.Entry(account, name.role(), name.name().shown());
            };
        };
    }

    private @NotNull AccessTarget openFirm(@NotNull PlotAccessName name, @NotNull AccessTarget.Entry entry) {
        return switch (this.staff.forAccount(entry.account().accountId())) {
            case FirmStaff.Result.Unavailable _ -> refused(MessageKeys.ACCESS_BUSINESS_REQUIRED, name);
            case FirmStaff.Result.NoFirm _ -> new AccessTarget.Refused(new PartyRefusal(
                    MessageKeys.PARTY_UNKNOWN_ACCOUNT, name.name().shown(),
                    Map.of(PartyPlaceholders.TYPE, PartyType.BUSINESS.typeName())));
            case FirmStaff.Result.Staff firm when firm.disbanded() -> refused(MessageKeys.PARTY_ARCHIVED_ACCOUNT, name);
            case FirmStaff.Result.Staff firm when entry.role().isEmpty() ->
                    new AccessTarget.Entry(entry.account(), "", firm.name());
            case FirmStaff.Result.Staff firm -> withRole(name, entry, firm);
        };
    }

    private @NotNull AccessTarget withRole(@NotNull PlotAccessName name, @NotNull AccessTarget.Entry entry,
                                           @NotNull FirmStaff.Result.Staff firm) {
        Optional<Set<String>> roles = this.staff.roles(firm.firmId());
        if (roles.isEmpty()) {
            return refused(MessageKeys.ACCESS_BUSINESS_REQUIRED, name);
        }
        return roles.get().stream()
                .filter(entry.role()::equalsIgnoreCase)
                .findFirst()
                .<AccessTarget>map(role -> new AccessTarget.Entry(entry.account(), role, firm.name()))
                .orElseGet(() -> new AccessTarget.Refused(new PartyRefusal(MessageKeys.ACCESS_UNKNOWN_ROLE,
                        name.name().shown(), Map.of(PartyPlaceholders.FIRM, firm.name(),
                        PartyPlaceholders.ROLE, entry.role()))));
    }

    private static @NotNull AccessTarget refused(@NotNull String messageKey, @NotNull PlotAccessName name) {
        return new AccessTarget.Refused(new PartyRefusal(messageKey, name.name().shown()));
    }
}
