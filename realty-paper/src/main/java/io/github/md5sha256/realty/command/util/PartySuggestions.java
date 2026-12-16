package io.github.md5sha256.realty.command.util;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.economy.TreasuryAccountKinds;
import io.github.md5sha256.realty.util.ExpiringCache;
import io.paradaux.treasury.api.TreasuryApi;
import io.paradaux.treasury.model.economy.Account;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.paper.util.sender.Source;
import org.incendo.cloud.suggestion.Suggestion;
import org.incendo.cloud.suggestion.SuggestionProvider;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

/**
 * Tab suggestions for a party name: online players, the sender's accounts and mapped groups, each
 * by its bare name and, for accounts and groups, also prefixed with its type, such as
 * {@code Steve}, {@code Interior}, {@code gov:Interior}, {@code "Acme Inc."},
 * {@code bus:"Acme Inc."}, {@code mayors}, {@code grp:mayors}. A bare name resolves when nothing
 * else has it, and the prefixed form when something does.
 *
 * <p>Accounts and groups are kept for {@link #TTL}, because a client asks again at every key
 * typed. A fresh answer is given at once. Otherwise they are read in one task on
 * {@code lookupExecutor}, because both reads do blocking I/O, and that executor is shared with
 * every database task.</p>
 *
 * <p>Without Treasury, this class is still built, and offers players only. Its lambdas capture
 * {@code this} and never a Treasury type, which would load that type when the lambda is
 * created.</p>
 */
public final class PartySuggestions {

    static final Duration TTL = Duration.ofSeconds(5);

    /** The one key of {@link #groups}: every sender sees the same groups. */
    private static final String ALL_GROUPS = "";

    private final Server server;
    private final TreasuryApi treasury;
    private final RealtyBackend backend;
    private final Executor lookupExecutor;
    private final ExpiringCache<UUID, List<Suggestion>> accounts;
    private final ExpiringCache<String, List<Suggestion>> groups;

    /** @param treasury {@code null} without Treasury, when only players can be parties */
    public PartySuggestions(@NotNull Server server, @Nullable TreasuryApi treasury, @NotNull RealtyBackend backend,
                            @NotNull Executor lookupExecutor, @NotNull Clock clock) {
        this.server = server;
        this.treasury = treasury;
        this.backend = backend;
        this.lookupExecutor = lookupExecutor;
        this.accounts = new ExpiringCache<>(clock, TTL);
        this.groups = new ExpiringCache<>(clock, TTL);
    }

    /** Players first, then the sender's accounts, then mapped groups, for an argument of any type. */
    public @NotNull SuggestionProvider<Source> parties() {
        return (ctx, input) -> {
            List<Suggestion> players = onlinePlayers();
            if (treasury == null) {
                return CompletableFuture.completedFuture(players);
            }
            UUID sender = senderId(ctx);
            List<Suggestion> accounts = cachedAccounts(sender);
            List<Suggestion> groups = this.groups.getIfPresent(ALL_GROUPS);
            if (accounts != null && groups != null) {
                return CompletableFuture.completedFuture(combined(players, accounts, groups));
            }
            return CompletableFuture.supplyAsync(
                    () -> combined(players, readOrNone(() -> accountsOf(sender)), readOrNone(this::mappedGroups)),
                    lookupExecutor);
        };
    }

    /** The sender's accounts only, for an argument that must name an account. */
    public @NotNull SuggestionProvider<Source> accounts() {
        return (ctx, input) -> {
            if (treasury == null) {
                return CompletableFuture.completedFuture(List.of());
            }
            UUID sender = senderId(ctx);
            return cachedOrRead(cachedAccounts(sender), () -> accountsOf(sender));
        };
    }

    /** Mapped groups only. */
    public @NotNull SuggestionProvider<Source> groups() {
        return (ctx, input) -> cachedOrRead(this.groups.getIfPresent(ALL_GROUPS), this::mappedGroups);
    }

    private @NotNull CompletableFuture<List<Suggestion>> cachedOrRead(@Nullable List<Suggestion> cached,
                                                                      @NotNull Supplier<List<Suggestion>> read) {
        return cached != null
                ? CompletableFuture.completedFuture(cached)
                : CompletableFuture.supplyAsync(() -> readOrNone(read), lookupExecutor);
    }

    /** A failed read offers nothing rather than failing the suggestions it is combined with. */
    private static @NotNull List<Suggestion> readOrNone(@NotNull Supplier<List<Suggestion>> read) {
        try {
            return read.get();
        } catch (RuntimeException ex) {
            return List.of();
        }
    }

    /** @return the sender's fresh accounts, none for the console, or {@code null} if they must be read */
    private @Nullable List<Suggestion> cachedAccounts(@Nullable UUID sender) {
        return sender == null ? List.of() : accounts.getIfPresent(sender);
    }

    private static @Nullable UUID senderId(@NotNull CommandContext<Source> ctx) {
        return ctx.sender().source() instanceof Player player ? player.getUniqueId() : null;
    }

    private @NotNull List<Suggestion> onlinePlayers() {
        return server.getOnlinePlayers().stream()
                .map(Player::getName)
                .map(Suggestion::suggestion)
                .toList();
    }

    /**
     * The sender's non-personal, non-archived accounts. An account with no display name is offered
     * by its id, as {@code gov:#12}.
     */
    @NotNull List<Suggestion> accountsOf(@Nullable UUID sender) {
        return sender == null ? List.of() : accounts.get(sender, this::readAccounts);
    }

    private @NotNull List<Suggestion> readAccounts(@NotNull UUID sender) {
        List<Suggestion> suggestions = new ArrayList<>();
        for (Account account : treasury.getAccountsByMember(sender)) {
            AccountKind kind = TreasuryAccountKinds.of(account.getAccountType());
            if (kind == null || account.isArchived()) {
                continue;
            }
            PartyType type = PartyType.of(kind);
            String name = account.getDisplayName();
            if (name == null || name.isBlank()) {
                suggestions.add(Suggestion.suggestion(type.typedId(account.getAccountId())));
            } else {
                addBareAndTyped(suggestions, type, name);
            }
        }
        return List.copyOf(suggestions);
    }

    @NotNull List<Suggestion> mappedGroups() {
        return groups.get(ALL_GROUPS, _ -> readGroups());
    }

    private @NotNull List<Suggestion> readGroups() {
        List<Suggestion> suggestions = new ArrayList<>();
        for (var mapping : backend.listGroupMappings()) {
            addBareAndTyped(suggestions, PartyType.GROUP, mapping.group().groupName());
        }
        return List.copyOf(suggestions);
    }

    private static void addBareAndTyped(@NotNull List<Suggestion> suggestions, @NotNull PartyType type,
                                        @NotNull String name) {
        suggestions.add(Suggestion.suggestion(PartyName.quoteIfNeeded(name)));
        suggestions.add(Suggestion.suggestion(type.typed(name)));
    }

    /** The lists in order, each text once: a player and an account of the same name share one bare entry. */
    @SafeVarargs
    static @NotNull List<Suggestion> combined(@NotNull List<Suggestion>... lists) {
        Set<String> seen = new HashSet<>();
        List<Suggestion> all = new ArrayList<>();
        for (List<Suggestion> list : lists) {
            for (Suggestion suggestion : list) {
                if (seen.add(suggestion.suggestion())) {
                    all.add(suggestion);
                }
            }
        }
        return all;
    }
}
