package io.github.md5sha256.realty.access;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.Party;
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

import java.util.Collections;
import java.util.EnumSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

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

    public PlotAccessResolver(@NotNull PartyResolver parties, @NotNull FirmLookup firms, @NotNull FirmStaff staff) {
        this.parties = parties;
        this.firms = firms;
        this.staff = staff;
    }

    /** A firm must be open and have the role, and Business must be running to say so. */
    public @NotNull AccessTarget toAdd(@NotNull PlotAccessName name, @Nullable UUID sender) {
        if (namesFirm(name.name()) && this.firms.current().isEmpty()) {
            return refused(MessageKeys.ACCESS_BUSINESS_REQUIRED, name);
        }
        AccessTarget target = resolve(name, sender);
        return target instanceof AccessTarget.Entry entry && entry.account().kind() == AccountKind.BUSINESS
                ? openFirm(name, entry) : target;
    }

    /**
     * Finds what an entry was stored as. The role is not looked up, because the firm may have
     * deleted it since, and the entry must still be removable.
     */
    public @NotNull AccessTarget toRemove(@NotNull PlotAccessName name, @Nullable UUID sender) {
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
