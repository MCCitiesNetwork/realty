package io.github.md5sha256.realty.command.util;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.database.entity.GroupMapping;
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
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/**
 * Tab suggestions for a party name: online players, the sender's accounts and mapped groups, each
 * by its bare name and, for accounts and groups, also prefixed with its type, such as
 * {@code Steve}, {@code Interior}, {@code gov:Interior}, {@code "Acme Inc."},
 * {@code bus:"Acme Inc."}, {@code mayors}, {@code grp:mayors}. A bare name resolves when nothing
 * else has it, and the prefixed form when something does.
 *
 * <p>Accounts and groups are kept for {@link #TTL}, because a client asks again at every key
 * typed. A fresh answer is given at once. Otherwise each is read on {@code lookupExecutor},
 * because the reads do blocking I/O, and a request made while a read is in progress waits for that
 * read rather than starting another, so that typing fast does not queue reads on an executor
 * shared with every database task. A failed read offers nothing, and is not kept.</p>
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
    private final ExpiringCache<UUID, CompletableFuture<List<Suggestion>>> accounts;
    private final ExpiringCache<String, CompletableFuture<List<Suggestion>>> groups;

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
            return accountsOf(senderId(ctx))
                    .thenCombine(mappedGroups(), (accounts, groups) -> combined(players, accounts, groups));
        };
    }

    /** The sender's accounts only, for an argument that must name an account. */
    public @NotNull SuggestionProvider<Source> accounts() {
        return (ctx, input) -> treasury == null
                ? CompletableFuture.completedFuture(List.of())
                : accountsOf(senderId(ctx));
    }

    /** Mapped groups only. */
    public @NotNull SuggestionProvider<Source> groups() {
        return (ctx, input) -> mappedGroups();
    }

    /**
     * The value kept for {@code key}, or a read started on the lookup executor and kept while it is
     * in progress and after. A read that fails is dropped, and gives no suggestions.
     */
    private <K> @NotNull CompletableFuture<List<Suggestion>> cached(
            @NotNull ExpiringCache<K, CompletableFuture<List<Suggestion>>> cache, @NotNull K key,
            @NotNull Supplier<List<Suggestion>> read) {
        AtomicReference<CompletableFuture<List<Suggestion>>> started = new AtomicReference<>();
        CompletableFuture<List<Suggestion>> kept = cache.getOrStart(key, _ -> {
            CompletableFuture<List<Suggestion>> reading = CompletableFuture.supplyAsync(read, lookupExecutor);
            started.set(reading);
            return reading.exceptionally(_ -> List.of());
        });
        // Only the request that started the read drops it if it fails. This runs after getOrStart
        // returns, as a read that has already failed would otherwise be dropped before it is kept.
        CompletableFuture<List<Suggestion>> reading = started.get();
        if (reading != null) {
            reading.whenComplete((_, failure) -> {
                if (failure != null) {
                    cache.remove(key, kept);
                }
            });
        }
        return kept;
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
    @NotNull CompletableFuture<List<Suggestion>> accountsOf(@Nullable UUID sender) {
        return sender == null
                ? CompletableFuture.completedFuture(List.of())
                : cached(accounts, sender, () -> readAccounts(sender));
    }

    private @NotNull List<Suggestion> readAccounts(@NotNull UUID sender) {
        List<Suggestion> suggestions = new ArrayList<>();
        for (Account account : treasury.getAccountsByMember(sender)) {
            Optional<AccountKind> kind = TreasuryAccountKinds.of(account.getAccountType());
            if (kind.isEmpty() || account.isArchived()) {
                continue;
            }
            PartyType type = PartyType.of(kind.get());
            String name = account.getDisplayName();
            if (name == null || name.isBlank()) {
                suggestions.add(Suggestion.suggestion(type.typedId(account.getAccountId())));
            } else {
                addBareAndTyped(suggestions, type, name);
            }
        }
        return List.copyOf(suggestions);
    }

    @NotNull CompletableFuture<List<Suggestion>> mappedGroups() {
        return cached(groups, ALL_GROUPS, this::readGroups);
    }

    private @NotNull List<Suggestion> readGroups() {
        List<Suggestion> suggestions = new ArrayList<>();
        for (GroupMapping mapping : backend.listGroupMappings()) {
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
