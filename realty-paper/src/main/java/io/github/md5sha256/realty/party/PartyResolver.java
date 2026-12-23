package io.github.md5sha256.realty.party;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.economy.HoldingAccount;
import io.github.md5sha256.realty.localisation.MessageKeys;
import io.paradaux.treasury.api.TreasuryApi;
import io.paradaux.treasury.model.economy.Account;
import org.bukkit.OfflinePlayer;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Turns a {@link PartyName} into a {@link Party}, the way {@code /realty} commands accept one.
 *
 * <p>A prefixed name ({@code gov:Interior}) or an id ({@code #12}, {@code gov:#12}) is looked up as
 * that type. A bare name is looked up as every type the argument accepts; it resolves when exactly
 * one type has it, and is refused, with the prefixed forms to choose from, when more than one does.
 * Treasury's own {@code /pay} works the same way for players and governments.</p>
 *
 * <p>An account that Treasury would refuse to move money for - archived, requiring
 * authorization, or not of the requested type - is refused here too, so that the refusal is
 * seen before the role is assigned rather than the first time a payment fails.</p>
 */
public final class PartyResolver {

    /** The refusals of an account that is gone, archived or no longer of the type it was found as. */
    private static final Set<String> UNUSABLE = Set.of(MessageKeys.PARTY_UNKNOWN_ACCOUNT,
            MessageKeys.PARTY_ARCHIVED_ACCOUNT, MessageKeys.PARTY_TYPE_MISMATCH);

    private final Server server;
    private final TreasuryApi treasury;
    private final RealtyBackend backend;
    private final FirmLookup firms;
    private final HoldingAccount holding;

    /**
     * @param treasury {@code null} without Treasury, when only players can be named
     * @param firms    finds a firm by its name, or {@link FirmLookup#NONE}
     * @param holding  the account instalments are held in, which nobody may name
     */
    public PartyResolver(@NotNull Server server, @Nullable TreasuryApi treasury, @NotNull RealtyBackend backend,
                         @NotNull FirmLookup firms, @NotNull HoldingAccount holding) {
        this.server = server;
        this.treasury = treasury;
        this.backend = backend;
        this.firms = firms;
        this.holding = holding;
    }

    /** What {@link #resolve} gives: the party, or a {@link PartyRefusal} saying why there is none. */
    public sealed interface Resolution permits Resolution.Resolved, PartyRefusal {
        /**
         * @param name names {@code party} so that one lookup finds it again, such as {@code gov:#12}:
         *             the inverse of resolving
         */
        record Resolved(@NotNull Party party, @NotNull PartyName name) implements Resolution {

            /** A player, named by the name it was found by, as a {@link Party.Personal} holds only an id. */
            public static @NotNull Resolved player(@NotNull UUID player, @NotNull String foundBy) {
                return new Resolved(Party.personal(player), new PartyName.Typed(PartyType.PLAYER, foundBy));
            }

            /** An account, named by its type and id. */
            public static @NotNull Resolved account(int accountId, @NotNull AccountKind kind) {
                return new Resolved(Party.account(accountId, kind),
                        new PartyName.TypedId(PartyType.of(kind), accountId));
            }

            /** A group, named by its name. */
            public static @NotNull Resolved group(@NotNull Party.Group group) {
                return new Resolved(group, new PartyName.Typed(PartyType.GROUP, group.groupName()));
            }
        }
    }

    /**
     * Does blocking I/O (Treasury and the database); call it on the database executor.
     *
     * @param accepted the types the argument takes; a bare name is looked up as each of them
     * @param sender   who is resolving the name, whose own accounts a business or system name is
     *                 searched among; {@code null} for the console
     */
    public @NotNull Resolution resolve(@NotNull PartyName name, @NotNull Set<PartyType> accepted,
                                       @Nullable UUID sender) {
        return switch (name) {
            case PartyName.Bare bare -> resolveBare(bare.name(), accepted, sender);
            case PartyName.Typed typed -> resolveTyped(typed.type(), typed.name(), accepted, sender);
            case PartyName.Id id -> resolveId(id.accountId(), null, accepted, id.shown());
            case PartyName.TypedId id -> resolveId(id.accountId(), id.type(), accepted, id.shown());
        };
    }

    // --- By name ---

    private @NotNull Resolution resolveTyped(@NotNull PartyType type, @NotNull String name,
                                             @NotNull Set<PartyType> accepted, @Nullable UUID sender) {
        if (!accepted.contains(type)) {
            return notAccepted(accepted, name);
        }
        if (treasury == null && type != PartyType.PLAYER) {
            return new PartyRefusal(MessageKeys.PARTY_REQUIRES_TREASURY, name);
        }
        Lookups lookups = new Lookups(sender);
        Resolution found = find(type, name, lookups, true);
        return found != null ? found : notFound(type, name, lookups);
    }

    private @NotNull Resolution resolveBare(@NotNull String name, @NotNull Set<PartyType> accepted,
                                            @Nullable UUID sender) {
        // Without Treasury, only a player can be found, the same way as with Treasury.
        Set<PartyType> usable = treasury != null ? accepted
                : accepted.contains(PartyType.PLAYER) ? PartyType.PLAYERS : Set.of();
        if (usable.isEmpty()) {
            return new PartyRefusal(MessageKeys.PARTY_REQUIRES_TREASURY, name);
        }
        Lookups lookups = new Lookups(sender);
        Map<PartyType, Resolution> matches = new EnumMap<>(PartyType.class);
        List<Resolution> unusable = new ArrayList<>();
        // Every accepted type is tried, because a name is safe to use only when no other type has it.
        for (PartyType type : usable) {
            Resolution match = find(type, name, lookups, false);
            if (match == null) {
                continue;
            }
            if (canNeverBeUsed(match)) {
                unusable.add(match);
            } else {
                matches.put(type, match);
            }
        }
        if (matches.isEmpty()) {
            return unusable.size() == 1 ? unusable.getFirst() : new PartyRefusal(MessageKeys.PARTY_NOT_FOUND, name);
        }
        if (matches.size() > 1) {
            String choices = matches.keySet().stream().map(type -> type.typed(name)).collect(Collectors.joining(", "));
            return new PartyRefusal(MessageKeys.PARTY_AMBIGUOUS_NAME, name, Map.of(PartyPlaceholders.CHOICES, choices));
        }
        return matches.values().iterator().next();
    }

    /**
     * Whether {@code match} is a refusal that no form of the name gets past, such as a group whose
     * account is archived, so that offering it as a choice would lead nowhere. The other refusals
     * are of live accounts: one that requires authorization, or two of the sender's own with one
     * name. Those still make a name ambiguous, because a sender who means the account must not
     * silently get the player of the same name.
     */
    private static boolean canNeverBeUsed(@NotNull Resolution match) {
        return match instanceof PartyRefusal refusal && UNUSABLE.contains(refusal.messageKey());
    }

    /**
     * @param includeArchived whether an archived account counts as found, and is then refused as
     *                        archived. For a bare name it does not, so that it never makes the name
     *                        ambiguous.
     * @return {@code null} when no party of {@code type} has the name, else the resolution for it
     */
    private @Nullable Resolution find(@NotNull PartyType type, @NotNull String name, @NotNull Lookups lookups,
                                      boolean includeArchived) {
        return switch (type) {
            case PLAYER -> {
                UUID player = findPlayer(name);
                yield player != null ? Resolution.Resolved.player(player, name) : null;
            }
            case GOVERNMENT -> found(treasury.getGovernmentAccountByName(name), AccountKind.GOVERNMENT, name,
                    includeArchived);
            case BUSINESS -> searchesOwnAccounts(type, lookups)
                    ? findOwn(name, AccountKind.BUSINESS, lookups, includeArchived)
                    : found(firmAccount(Objects.requireNonNull(lookups.firms), name), AccountKind.BUSINESS, name,
                            includeArchived);
            case SYSTEM -> findOwn(name, AccountKind.SYSTEM, lookups, includeArchived);
            case GROUP -> {
                Party.Group group = backend.findGroupParty(name);
                yield group != null ? checkGroup(group, name) : null;
            }
        };
    }

    /**
     * Whether a name of {@code type} is searched among the sender's own accounts. A system account
     * always is: Treasury has no global name lookup for it. A firm is found through Business when it
     * is present; one with no live firm is then not searched among the sender's accounts, as
     * Treasury does not, so that a released firm name cannot reach an archived firm's accounts.
     */
    private static boolean searchesOwnAccounts(@NotNull PartyType type, @NotNull Lookups lookups) {
        return type == PartyType.SYSTEM || type == PartyType.BUSINESS && lookups.firms == null;
    }

    private @Nullable UUID findPlayer(@NotNull String name) {
        Player online = server.getPlayerExact(name);
        if (online != null) {
            return online.getUniqueId();
        }
        OfflinePlayer offline = server.getOfflinePlayerIfCached(name);
        return offline != null && offline.hasPlayedBefore() ? offline.getUniqueId() : null;
    }

    private @Nullable Account firmAccount(@NotNull FirmLookup.Firms firms, @NotNull String name) {
        OptionalInt id = firms.defaultAccountId(name);
        return id.isPresent() ? treasury.getAccountById(id.getAsInt()) : null;
    }

    private @Nullable Resolution found(@Nullable Account account, @NotNull AccountKind kind, @NotNull String name,
                                       boolean includeArchived) {
        if (account == null || account.isArchived() && !includeArchived) {
            return null;
        }
        return checkAccount(account, kind, name);
    }

    private @Nullable Resolution findOwn(@NotNull String name, @NotNull AccountKind kind, @NotNull Lookups lookups,
                                         boolean includeArchived) {
        List<Account> matches = lookups.ownAccounts().stream()
                .filter(account -> TreasuryAccountKinds.is(account.getAccountType(), kind))
                .filter(account -> name.equalsIgnoreCase(account.getDisplayName()))
                .filter(account -> includeArchived || !account.isArchived())
                .toList();
        if (matches.isEmpty()) {
            return null;
        }
        if (matches.size() > 1) {
            return refused(MessageKeys.PARTY_ACCOUNT_AMBIGUOUS, name, PartyType.of(kind));
        }
        Account account = matches.getFirst();
        return checkAccount(account, kind, name);
    }

    private @NotNull Resolution notFound(@NotNull PartyType type, @NotNull String name, @NotNull Lookups lookups) {
        return switch (type) {
            case PLAYER -> new PartyRefusal(MessageKeys.PARTY_PLAYER_NOT_FOUND, name);
            case GROUP -> new PartyRefusal(MessageKeys.PARTY_GROUP_NOT_MAPPED, name);
            // The console has no accounts of its own to search.
            case GOVERNMENT, BUSINESS, SYSTEM -> searchesOwnAccounts(type, lookups) && lookups.sender == null
                    ? refused(MessageKeys.PARTY_CONSOLE_NEEDS_ID, name, type)
                    : refused(MessageKeys.PARTY_UNKNOWN_ACCOUNT, name, type);
        };
    }

    // --- By id ---

    /** {@code #<id>}, or {@code gov:#<id>} and the like, which must then be of that type. */
    private @NotNull Resolution resolveId(int accountId, @Nullable PartyType type, @NotNull Set<PartyType> accepted,
                                          @NotNull String shown) {
        if (type != null && !accepted.contains(type)) {
            return notAccepted(accepted, shown);
        }
        if (treasury == null) {
            return new PartyRefusal(MessageKeys.PARTY_REQUIRES_TREASURY, shown);
        }
        Account account = treasury.getAccountById(accountId);
        if (account == null) {
            return new PartyRefusal(MessageKeys.PARTY_UNKNOWN_ID, shown);
        }
        Optional<AccountKind> found = TreasuryAccountKinds.of(account.getAccountType());
        if (found.isEmpty()) {
            return new PartyRefusal(MessageKeys.PARTY_PERSONAL_ACCOUNT_ID, shown);
        }
        AccountKind kind = found.get();
        PartyType actual = PartyType.of(kind);
        if (type != null && type != actual) {
            return refused(MessageKeys.PARTY_TYPE_MISMATCH, shown, type);
        }
        if (!accepted.contains(actual)) {
            return notAccepted(accepted, shown);
        }
        return checkAccount(account, kind, shown);
    }

    // --- Checks common to every account found ---

    /** A group's mapping stores its account's type, which the account must still have. */
    private @NotNull Resolution checkGroup(@NotNull Party.Group group, @NotNull String name) {
        Account account = treasury.getAccountById(group.accountId());
        if (account == null) {
            return refused(MessageKeys.PARTY_UNKNOWN_ACCOUNT, name, PartyType.GROUP);
        }
        return check(account, group.accountKind(), name, Resolution.Resolved.group(group));
    }

    /** @return the account as a party of {@code kind}, unless it cannot be one: see {@link AccountProblem} */
    private @NotNull Resolution checkAccount(@NotNull Account account, @NotNull AccountKind kind,
                                                    @NotNull String name) {
        return check(account, kind, name, Resolution.Resolved.account(account.getAccountId(), kind));
    }

    /**
     * @return {@code found}, unless the account cannot be named as {@code kind}, see {@link AccountProblem},
     *         or is the one Realty holds instalments in
     */
    private @NotNull Resolution check(@NotNull Account account, @NotNull AccountKind kind,
                                             @NotNull String name, @NotNull Resolution.Resolved found) {
        Optional<AccountProblem> problem = AccountProblem.of(account, kind);
        if (problem.isEmpty()) {
            return this.holding.isPaidInto(found.party())
                    ? new PartyRefusal(MessageKeys.PARTY_HOLDING_ACCOUNT, name) : found;
        }
        return switch (problem.get()) {
            case WRONG_KIND -> refused(MessageKeys.PARTY_TYPE_MISMATCH, name, PartyType.of(kind));
            case ARCHIVED -> new PartyRefusal(MessageKeys.PARTY_ARCHIVED_ACCOUNT, name);
            case REQUIRES_AUTHORIZATION -> new PartyRefusal(MessageKeys.PARTY_REQUIRES_AUTHORIZATION, name);
        };
    }

    /** Lists the prefixes the argument takes, which name a party of each type. */
    private static @NotNull Resolution notAccepted(@NotNull Set<PartyType> accepted, @NotNull String shown) {
        return new PartyRefusal(MessageKeys.PARTY_NOT_ACCEPTED, shown,
                Map.of(PartyPlaceholders.TYPES, PartyType.prefixes(accepted)));
    }

    private static @NotNull PartyRefusal refused(@NotNull String messageKey, @NotNull String name,
                                                 @NotNull PartyType type) {
        return new PartyRefusal(messageKey, name, Map.of(PartyPlaceholders.TYPE, type.typeName()));
    }

    /** What one resolution would otherwise read more than once, read once. */
    private final class Lookups {

        private final @Nullable UUID sender;
        /** Business's firms, read once, so that every type sees Business in the same state; null without it. */
        private final FirmLookup.@Nullable Firms firms;
        private @Nullable List<Account> ownAccounts;

        Lookups(@Nullable UUID sender) {
            this.sender = sender;
            this.firms = PartyResolver.this.firms.current().orElse(null);
        }

        @NotNull List<Account> ownAccounts() {
            if (ownAccounts == null) {
                ownAccounts = sender == null ? List.of() : treasury.getAccountsByMember(sender);
            }
            return ownAccounts;
        }
    }
}
