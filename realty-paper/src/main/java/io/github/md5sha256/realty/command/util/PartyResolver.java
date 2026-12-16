package io.github.md5sha256.realty.command.util;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.economy.TreasuryAccountKinds;
import io.github.md5sha256.realty.localisation.MessageKeys;
import io.paradaux.treasury.api.TreasuryApi;
import io.paradaux.treasury.model.economy.Account;
import org.bukkit.OfflinePlayer;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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

    /** The placeholders a {@link Resolution.Refused} can carry besides {@code <name>}. */
    public static final String PLAYER = "player";
    public static final String TYPE = "type";
    public static final String TYPES = "types";
    public static final String CHOICES = "choices";

    private final Server server;
    private final TreasuryApi treasury;
    private final RealtyBackend backend;
    private final FirmLookup firms;

    /**
     * @param treasury {@code null} without Treasury, when only players can be named
     * @param firms    finds a firm by its name, or {@link FirmLookup#NONE}
     */
    public PartyResolver(@NotNull Server server, @Nullable TreasuryApi treasury, @NotNull RealtyBackend backend,
                         @NotNull FirmLookup firms) {
        this.server = server;
        this.treasury = treasury;
        this.backend = backend;
        this.firms = firms;
    }

    public sealed interface Resolution {
        record Resolved(@NotNull Party party) implements Resolution {}

        /**
         * @param name         what the message shows as {@code <name>}
         * @param placeholders the message's other placeholders, by the names above: only those it uses
         */
        record Refused(@NotNull String messageKey, @NotNull String name,
                       @NotNull Map<String, String> placeholders) implements Resolution {

            public Refused {
                placeholders = Map.copyOf(placeholders);
            }

            public Refused(@NotNull String messageKey, @NotNull String name) {
                this(messageKey, name, Map.of());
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
        Integer accountId = name.accountId();
        if (treasury == null) {
            boolean player = accountId == null && (type == null || type == PartyType.PLAYER)
                    && accepted.contains(PartyType.PLAYER);
            return player ? resolveOne(PartyType.PLAYER, shown, new Lookups(sender))
                    : refused(MessageKeys.PARTY_REQUIRES_TREASURY, shown);
        }
        if (accountId != null) {
            return resolveId(accountId, type, accepted, shown);
        }
        String text = Objects.requireNonNull(name.name(), "a party name has a name or an account id");
        Lookups lookups = new Lookups(sender);
        return type == null ? resolveBare(text, accepted, lookups) : resolveOne(type, text, lookups);
    }

    // --- By name ---

    private @NotNull Resolution resolveOne(@NotNull PartyType type, @NotNull String name, @NotNull Lookups lookups) {
        Resolution found = find(type, name, lookups, true);
        return found != null ? found : notFound(type, name, lookups);
    }

    private @NotNull Resolution resolveBare(@NotNull String name, @NotNull Set<PartyType> accepted,
                                            @NotNull Lookups lookups) {
        List<PartyType> matchedTypes = new ArrayList<>();
        Resolution only = null;
        // Every accepted type is tried, because a name is safe to use only when no other type has it.
        for (PartyType type : PartyType.values()) {
            if (!accepted.contains(type)) {
                continue;
            }
            Resolution match = find(type, name, lookups, false);
            if (match != null) {
                matchedTypes.add(type);
                only = match;
            }
        }
        if (only == null) {
            return refused(MessageKeys.PARTY_NOT_FOUND, name);
        }
        if (matchedTypes.size() > 1) {
            String choices = matchedTypes.stream().map(type -> type.typed(name)).collect(Collectors.joining(", "));
            return new Resolution.Refused(MessageKeys.PARTY_AMBIGUOUS_NAME, name, Map.of(CHOICES, choices));
        }
        return only;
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
                yield player != null ? new Resolution.Resolved(Party.personal(player)) : null;
            }
            case GOVERNMENT -> found(treasury.getGovernmentAccountByName(name), AccountKind.GOVERNMENT, name,
                    includeArchived);
            // A firm name with no live firm is not searched among the sender's accounts, as Treasury
            // does not, so that a released firm name cannot reach an archived firm's accounts.
            case BUSINESS -> lookups.firmsAvailable()
                    ? found(firmAccount(name), AccountKind.BUSINESS, name, includeArchived)
                    : findOwn(name, AccountKind.BUSINESS, lookups, includeArchived);
            // Treasury has no global name lookup for system accounts.
            case SYSTEM -> findOwn(name, AccountKind.SYSTEM, lookups, includeArchived);
            case GROUP -> {
                Party.Group group = backend.findGroupParty(name);
                yield group != null ? checkGroup(group, name) : null;
            }
        };
    }

    private @Nullable UUID findPlayer(@NotNull String name) {
        Player online = server.getPlayerExact(name);
        if (online != null) {
            return online.getUniqueId();
        }
        OfflinePlayer offline = server.getOfflinePlayerIfCached(name);
        return offline != null && offline.hasPlayedBefore() ? offline.getUniqueId() : null;
    }

    private @Nullable Account firmAccount(@NotNull String name) {
        Integer id = firms.defaultAccountId(name);
        return id != null ? treasury.getAccountById(id) : null;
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
                .filter(account -> TreasuryAccountKinds.of(account.getAccountType()) == kind)
                .filter(account -> name.equalsIgnoreCase(account.getDisplayName()))
                .filter(account -> includeArchived || !account.isArchived())
                .toList();
        if (matches.isEmpty()) {
            return null;
        }
        if (matches.size() > 1) {
            return refused(MessageKeys.PARTY_ACCOUNT_AMBIGUOUS, name, PartyType.of(kind));
        }
        return checkAccount(matches.getFirst(), kind, name);
    }

    private @NotNull Resolution notFound(@NotNull PartyType type, @NotNull String name, @NotNull Lookups lookups) {
        return switch (type) {
            case PLAYER -> new Resolution.Refused(MessageKeys.COMMON_PLAYER_NOT_FOUND, name, Map.of(PLAYER, name));
            case GROUP -> refused(MessageKeys.PARTY_GROUP_NOT_MAPPED, name);
            case GOVERNMENT -> refused(MessageKeys.PARTY_UNKNOWN_ACCOUNT, name, type);
            case BUSINESS, SYSTEM -> {
                // Searched among the sender's own accounts, and the console has none.
                boolean amongOwn = type == PartyType.SYSTEM || !lookups.firmsAvailable();
                yield amongOwn && lookups.sender() == null
                        ? refused(MessageKeys.PARTY_CONSOLE_NEEDS_ID, name, type)
                        : refused(MessageKeys.PARTY_UNKNOWN_ACCOUNT, name, type);
            }
        };
    }

    // --- By id ---

    /** {@code #<id>}, or {@code gov:#<id>} and the like, which must then be of that type. */
    private @NotNull Resolution resolveId(int accountId, @Nullable PartyType type, @NotNull Set<PartyType> accepted,
                                          @NotNull String shown) {
        Account account = treasury.getAccountById(accountId);
        if (account == null) {
            return refused(MessageKeys.PARTY_UNKNOWN_ID, shown);
        }
        AccountKind kind = TreasuryAccountKinds.of(account.getAccountType());
        if (kind == null) {
            return refused(MessageKeys.PARTY_PERSONAL_ACCOUNT_ID, shown);
        }
        PartyType actual = PartyType.of(kind);
        if (type != null && type != actual) {
            return refused(MessageKeys.PARTY_TYPE_MISMATCH, shown, type);
        }
        if (!accepted.contains(actual)) {
            return notAccepted(accepted, shown);
        }
        return checkAvailable(account, shown, Party.account(accountId, kind));
    }

    // --- Checks common to every account found ---

    /** A group's mapping stores its account's type, which the account must still have. */
    private @NotNull Resolution checkGroup(@NotNull Party.Group group, @NotNull String name) {
        Account account = treasury.getAccountById(group.accountId());
        if (account == null) {
            return refused(MessageKeys.PARTY_UNKNOWN_ACCOUNT, name, PartyType.GROUP);
        }
        if (TreasuryAccountKinds.of(account.getAccountType()) != group.accountKind()) {
            return refused(MessageKeys.PARTY_TYPE_MISMATCH, name, PartyType.of(group.accountKind()));
        }
        return checkAvailable(account, name, group);
    }

    private @NotNull Resolution checkAccount(@NotNull Account account, @NotNull AccountKind wanted,
                                             @NotNull String name) {
        if (TreasuryAccountKinds.of(account.getAccountType()) != wanted) {
            return refused(MessageKeys.PARTY_TYPE_MISMATCH, name, PartyType.of(wanted));
        }
        return checkAvailable(account, name, Party.account(account.getAccountId(), wanted));
    }

    /** @return {@code party}, unless the account cannot hold a role */
    private static @NotNull Resolution checkAvailable(@NotNull Account account, @NotNull String name,
                                                      @NotNull Party party) {
        if (account.isArchived()) {
            return refused(MessageKeys.PARTY_ARCHIVED_ACCOUNT, name);
        }
        if (account.isRequiresAuthorization()) {
            return refused(MessageKeys.PARTY_REQUIRES_AUTHORIZATION, name);
        }
        return new Resolution.Resolved(party);
    }

    /** Lists the prefixes the argument takes, which name a party of each type. */
    private static @NotNull Resolution notAccepted(@NotNull Set<PartyType> accepted, @NotNull String shown) {
        String types = Arrays.stream(PartyType.values())
                .filter(accepted::contains)
                .map(type -> type.prefix() + ":")
                .collect(Collectors.joining(", "));
        return new Resolution.Refused(MessageKeys.PARTY_NOT_ACCEPTED, shown, Map.of(TYPES, types));
    }

    private static @NotNull Resolution.Refused refused(@NotNull String messageKey, @NotNull String name) {
        return new Resolution.Refused(messageKey, name);
    }

    private static @NotNull Resolution.Refused refused(@NotNull String messageKey, @NotNull String name,
                                                       @NotNull PartyType type) {
        return new Resolution.Refused(messageKey, name, Map.of(TYPE, type.typeName()));
    }

    /** What one resolution would otherwise read more than once, read once. */
    private final class Lookups {

        private final @Nullable UUID sender;
        private @Nullable List<Account> ownAccounts;
        private @Nullable Boolean firmsAvailable;

        Lookups(@Nullable UUID sender) {
            this.sender = sender;
        }

        @Nullable UUID sender() {
            return sender;
        }

        @NotNull List<Account> ownAccounts() {
            if (ownAccounts == null) {
                ownAccounts = sender == null ? List.of() : treasury.getAccountsByMember(sender);
            }
            return ownAccounts;
        }

        boolean firmsAvailable() {
            if (firmsAvailable == null) {
                firmsAvailable = firms.isAvailable();
            }
            return firmsAvailable;
        }
    }
}
