package io.github.md5sha256.realty.command.util;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.localisation.MessageKeys;
import io.paradaux.treasury.api.BusinessAccountLookup;
import io.paradaux.treasury.api.TreasuryApi;
import io.paradaux.treasury.model.economy.Account;
import io.paradaux.treasury.model.economy.AccountType;
import org.bukkit.OfflinePlayer;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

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

    private final Server server;
    private final TreasuryApi treasury;
    private final RealtyBackend backend;
    private final Supplier<@Nullable BusinessAccountLookup> businessLookup;

    /**
     * @param businessLookup the Business plugin's firm lookup, read at each call because Business may
     *                       load after Realty; it gives {@code null} when Business is absent
     */
    public PartyResolver(@NotNull Server server, @Nullable TreasuryApi treasury, @NotNull RealtyBackend backend,
                         @NotNull Supplier<@Nullable BusinessAccountLookup> businessLookup) {
        this.server = server;
        this.treasury = treasury;
        this.backend = backend;
        this.businessLookup = businessLookup;
    }

    public sealed interface Resolution {
        record Resolved(@NotNull Party party) implements Resolution {}

        /**
         * @param type    the type the refusal is about, for the {@code <type>} placeholder; {@code null} if none
         * @param choices for an ambiguous bare name, the prefixed form of each party it matches
         */
        record Refused(@NotNull String messageKey, @NotNull String name, @Nullable PartyType type,
                       @NotNull List<String> choices) implements Resolution {

            public Refused(@NotNull String messageKey, @NotNull String name) {
                this(messageKey, name, null, List.of());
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
        String shown = name.shown();
        PartyType type = name.type();
        if (type != null && !accepted.contains(type)) {
            return notAccepted(accepted, shown);
        }
        if (treasury == null) {
            boolean playerName = name.name() != null && (type == PartyType.PLAYER || type == null);
            return playerName && accepted.contains(PartyType.PLAYER)
                    ? resolvePlayer(name.name())
                    : refused(MessageKeys.PARTY_REQUIRES_TREASURY, shown);
        }
        Integer accountId = name.accountId();
        if (accountId != null) {
            return type == null ? resolveUntypedId(accountId, accepted, shown) : resolveId(accountId, type, shown);
        }
        String text = name.name();
        if (text == null) {
            throw new IllegalArgumentException("A party name has neither a name nor an id");
        }
        if (type == null) {
            return resolveBare(text, accepted, sender);
        }
        return switch (type) {
            case PLAYER -> resolvePlayer(text);
            case GOVERNMENT -> resolveGovernment(text);
            case BUSINESS -> resolveBusiness(text, sender);
            case SYSTEM -> resolveOwnAccount(text, AccountKind.SYSTEM, sender);
            case GROUP -> resolveGroup(text);
        };
    }

    /**
     * The flag form commands used before prefixes: no flag is a player, and a flag names the type,
     * with {@code #<id>} for an account id. Kept until every caller passes a {@link PartyName}.
     */
    @Deprecated
    public @NotNull Resolution resolve(@NotNull String name, @Nullable PartyFlag flag, @Nullable UUID sender) {
        if (flag == null) {
            return resolve(new PartyName(PartyType.PLAYER, name, null), PartyType.ALL, sender);
        }
        PartyType type = PartyType.valueOf(flag.name());
        if (name.startsWith("#") && type != PartyType.GROUP) {
            Integer id = parseId(name.substring(1));
            if (id == null) {
                return refused(MessageKeys.PARTY_UNKNOWN_ACCOUNT, name, type);
            }
            return resolve(new PartyName(type, null, id), PartyType.ALL, sender);
        }
        return resolve(new PartyName(type, name, null), PartyType.ALL, sender);
    }

    private static @NotNull Resolution notAccepted(@NotNull Set<PartyType> accepted, @NotNull String shown) {
        if (accepted.equals(PartyType.ACCOUNTS)) {
            return refused(MessageKeys.GROUP_ACCOUNT_REQUIRED, shown);
        }
        PartyType wanted = accepted.size() == 1 ? accepted.iterator().next() : null;
        return refused(MessageKeys.PARTY_TYPE_MISMATCH, shown, wanted);
    }

    // --- A bare name ---

    private @NotNull Resolution resolveBare(@NotNull String name, @NotNull Set<PartyType> accepted,
                                            @Nullable UUID sender) {
        List<PartyType> matchedTypes = new ArrayList<>();
        Resolution only = null;
        // Every accepted type is tried, because a name is safe to use only when no other type has it.
        for (PartyType type : PartyType.values()) {
            if (!accepted.contains(type)) {
                continue;
            }
            Resolution match = match(type, name, sender);
            if (match != null) {
                matchedTypes.add(type);
                only = match;
            }
        }
        if (matchedTypes.isEmpty()) {
            return refused(MessageKeys.PARTY_NOT_FOUND, name);
        }
        if (matchedTypes.size() > 1) {
            List<String> choices = matchedTypes.stream().map(type -> type.typed(name)).toList();
            return new Resolution.Refused(MessageKeys.PARTY_AMBIGUOUS_NAME, name, null, choices);
        }
        return only;
    }

    /**
     * @return {@code null} when no party of {@code type} has the name, else the resolution for it.
     *         An archived account is no match, so it never makes a name ambiguous.
     */
    private @Nullable Resolution match(@NotNull PartyType type, @NotNull String name, @Nullable UUID sender) {
        return switch (type) {
            case PLAYER -> {
                UUID player = findPlayer(name);
                yield player != null ? new Resolution.Resolved(Party.personal(player)) : null;
            }
            case GOVERNMENT -> {
                Account account = treasury.getGovernmentAccountByName(name);
                yield account != null && !account.isArchived() ? checkAccount(account, AccountKind.GOVERNMENT, name) : null;
            }
            case BUSINESS -> {
                BusinessAccountLookup lookup = businessLookup.get();
                if (lookup == null) {
                    yield matchOwnAccount(name, AccountKind.BUSINESS, sender);
                }
                Account account = firmAccount(lookup, name);
                yield account != null && !account.isArchived() ? checkAccount(account, AccountKind.BUSINESS, name) : null;
            }
            case SYSTEM -> matchOwnAccount(name, AccountKind.SYSTEM, sender);
            case GROUP -> backend.findGroupParty(name) != null ? resolveGroup(name) : null;
        };
    }

    private @Nullable Resolution matchOwnAccount(@NotNull String name, @NotNull AccountKind kind,
                                                 @Nullable UUID sender) {
        List<Account> matches = ownAccounts(name, kind, sender).stream()
                .filter(account -> !account.isArchived())
                .toList();
        if (matches.isEmpty()) {
            return null;
        }
        if (matches.size() > 1) {
            return refused(MessageKeys.PARTY_ACCOUNT_AMBIGUOUS, name, PartyType.of(kind));
        }
        return checkAccount(matches.getFirst(), kind, name);
    }

    // --- One type ---

    private @NotNull Resolution resolvePlayer(@NotNull String name) {
        UUID player = findPlayer(name);
        return player != null
                ? new Resolution.Resolved(Party.personal(player))
                : refused(MessageKeys.COMMON_PLAYER_NOT_FOUND, name);
    }

    private @Nullable UUID findPlayer(@NotNull String name) {
        Player online = server.getPlayerExact(name);
        if (online != null) {
            return online.getUniqueId();
        }
        OfflinePlayer offline = server.getOfflinePlayerIfCached(name);
        return offline != null && offline.hasPlayedBefore() ? offline.getUniqueId() : null;
    }

    private @NotNull Resolution resolveGovernment(@NotNull String name) {
        Account account = treasury.getGovernmentAccountByName(name);
        if (account == null) {
            return refused(MessageKeys.PARTY_UNKNOWN_ACCOUNT, name, PartyType.GOVERNMENT);
        }
        return checkAccount(account, AccountKind.GOVERNMENT, name);
    }

    /**
     * Through the Business plugin's firm lookup when it is present. Without it, among the sender's
     * own accounts. When the lookup finds no live firm, the name is refused rather than searched
     * among the sender's accounts, as Treasury does, so that a released firm name cannot reach an
     * archived firm's accounts.
     */
    private @NotNull Resolution resolveBusiness(@NotNull String name, @Nullable UUID sender) {
        BusinessAccountLookup lookup = businessLookup.get();
        if (lookup == null) {
            return resolveOwnAccount(name, AccountKind.BUSINESS, sender);
        }
        Account account = firmAccount(lookup, name);
        if (account == null) {
            return refused(MessageKeys.PARTY_UNKNOWN_ACCOUNT, name, PartyType.BUSINESS);
        }
        return checkAccount(account, AccountKind.BUSINESS, name);
    }

    private @Nullable Account firmAccount(@NotNull BusinessAccountLookup lookup, @NotNull String name) {
        Integer id = lookup.findDefaultAccount(name);
        return id != null ? treasury.getAccountById(id) : null;
    }

    /** Treasury has no global name lookup for system accounts, so they are found among the sender's own. */
    private @NotNull Resolution resolveOwnAccount(@NotNull String name, @NotNull AccountKind kind,
                                                  @Nullable UUID sender) {
        List<Account> matches = ownAccounts(name, kind, sender);
        if (matches.isEmpty()) {
            return refused(MessageKeys.PARTY_UNKNOWN_ACCOUNT, name, PartyType.of(kind));
        }
        if (matches.size() > 1) {
            return refused(MessageKeys.PARTY_ACCOUNT_AMBIGUOUS, name, PartyType.of(kind));
        }
        return checkAccount(matches.getFirst(), kind, name);
    }

    private @NotNull List<Account> ownAccounts(@NotNull String name, @NotNull AccountKind kind,
                                               @Nullable UUID sender) {
        if (sender == null) {
            return List.of();
        }
        return treasury.getAccountsByMember(sender).stream()
                .filter(account -> account.getAccountType() == AccountType.valueOf(kind.name()))
                .filter(account -> name.equalsIgnoreCase(account.getDisplayName()))
                .toList();
    }

    private @NotNull Resolution resolveGroup(@NotNull String name) {
        Party.Group group = backend.findGroupParty(name);
        if (group == null) {
            return refused(MessageKeys.PARTY_GROUP_NOT_MAPPED, name);
        }
        Account account = treasury.getAccountById(group.accountId());
        if (account == null) {
            return refused(MessageKeys.PARTY_UNKNOWN_ACCOUNT, name, PartyType.GROUP);
        }
        // The mapping stores the account's type; an account whose type has changed since, or
        // that is PERSONAL, is no longer the account the group was mapped to.
        if (account.getAccountType() != AccountType.valueOf(group.accountKind().name())) {
            return refused(MessageKeys.PARTY_TYPE_MISMATCH, name, PartyType.of(group.accountKind()));
        }
        Resolution unavailable = checkAvailable(account, name);
        return unavailable != null ? unavailable : new Resolution.Resolved(group);
    }

    // --- An id ---

    private @NotNull Resolution resolveId(int accountId, @NotNull PartyType type, @NotNull String shown) {
        Account account = treasury.getAccountById(accountId);
        if (account == null) {
            return refused(MessageKeys.PARTY_UNKNOWN_ACCOUNT, shown, type);
        }
        AccountKind wanted = type.accountKind();
        if (wanted == null) {
            throw new IllegalArgumentException(type + " cannot be named by an account id");
        }
        return checkAccount(account, wanted, shown);
    }

    /** {@code #<id>} with no prefix: the account, of whatever type it is, if that type is accepted. */
    private @NotNull Resolution resolveUntypedId(int accountId, @NotNull Set<PartyType> accepted,
                                                 @NotNull String shown) {
        Account account = treasury.getAccountById(accountId);
        if (account == null) {
            return refused(MessageKeys.PARTY_UNKNOWN_ACCOUNT, shown);
        }
        if (account.getAccountType() == AccountType.PERSONAL) {
            return refused(MessageKeys.PARTY_PERSONAL_ACCOUNT_ID, shown);
        }
        AccountKind kind = AccountKind.valueOf(account.getAccountType().name());
        if (!accepted.contains(PartyType.of(kind))) {
            return notAccepted(accepted, shown);
        }
        return checkAccount(account, kind, shown);
    }

    // --- Checks common to every account found ---

    private @NotNull Resolution checkAccount(@NotNull Account account, @NotNull AccountKind wanted, @NotNull String name) {
        if (account.getAccountType() != AccountType.valueOf(wanted.name())) {
            return refused(MessageKeys.PARTY_TYPE_MISMATCH, name, PartyType.of(wanted));
        }
        Resolution unavailable = checkAvailable(account, name);
        return unavailable != null ? unavailable : new Resolution.Resolved(Party.account(account.getAccountId(), wanted));
    }

    /**
     * @return the refusal if the account cannot hold a role, else {@code null}
     */
    private @Nullable Resolution checkAvailable(@NotNull Account account, @NotNull String name) {
        if (account.isArchived()) {
            return refused(MessageKeys.PARTY_ARCHIVED_ACCOUNT, name);
        }
        if (account.isRequiresAuthorization()) {
            return refused(MessageKeys.PARTY_REQUIRES_AUTHORIZATION, name);
        }
        return null;
    }

    private static @Nullable Integer parseId(@NotNull String digits) {
        try {
            return Integer.parseInt(digits);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static @NotNull Resolution.Refused refused(@NotNull String messageKey, @NotNull String name) {
        return new Resolution.Refused(messageKey, name);
    }

    private static @NotNull Resolution.Refused refused(@NotNull String messageKey, @NotNull String name,
                                                       @Nullable PartyType type) {
        return new Resolution.Refused(messageKey, name, type, List.of());
    }
}
