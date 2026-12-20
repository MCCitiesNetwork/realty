package io.github.md5sha256.realty.command.util;

import com.mojang.brigadier.LiteralMessage;
import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.database.entity.GroupMapping;
import io.github.md5sha256.realty.party.AccountProblem;
import io.github.md5sha256.realty.party.FirmLookup;
import io.github.md5sha256.realty.party.PartyName;
import io.github.md5sha256.realty.party.PartyType;
import io.github.md5sha256.realty.party.TreasuryAccountKinds;
import io.github.md5sha256.realty.util.ExpiringReads;
import io.paradaux.treasury.api.TreasuryApi;
import io.paradaux.treasury.model.economy.Account;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.incendo.cloud.brigadier.suggestion.TooltipSuggestion;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.context.CommandInput;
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
import java.util.function.Supplier;

/**
 * Tab suggestions for a party name: online players, the sender's accounts and mapped groups, each
 * by its bare name and, for accounts and groups, also prefixed with its type, such as
 * {@code Steve}, {@code Interior}, {@code gov:Interior}, {@code "Acme Inc."},
 * {@code bus:"Acme Inc."}, {@code mayors}, {@code grp:mayors}. A bare name resolves when nothing
 * else has it, and the prefixed form when something does.
 *
 * <p>With the Business plugin, a business account is offered by its id only, as {@code bus:#12},
 * with its name as the tooltip. A business name then names a firm, and Business names a firm's
 * account after the firm ({@code "Acme Corporate Account"}) rather than as it, so the account's name
 * would resolve to nothing, or to another firm's account.</p>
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

    /** The most suggestions one request gives, as for every other name Realty suggests. */
    static final int LIMIT = 20;

    /** The one key of {@link #groupNames}: every sender sees the same groups. */
    private static final String ALL_GROUPS = "";

    private final Server server;
    private final TreasuryApi treasury;
    private final FirmLookup firms;
    private final RealtyBackend backend;
    private final Executor lookupExecutor;
    private final ExpiringReads<UUID, List<Suggestion>> accounts;
    private final ExpiringReads<UUID, List<Suggestion>> spendable;
    private final ExpiringReads<String, List<String>> groupNames;

    /** @param treasury {@code null} without Treasury, when only players can be parties */
    public PartySuggestions(@NotNull Server server, @Nullable TreasuryApi treasury, @NotNull FirmLookup firms,
                            @NotNull RealtyBackend backend, @NotNull Executor lookupExecutor, @NotNull Clock clock) {
        this.server = server;
        this.treasury = treasury;
        this.firms = firms;
        this.backend = backend;
        this.lookupExecutor = lookupExecutor;
        this.accounts = new ExpiringReads<>(clock, TTL);
        this.spendable = new ExpiringReads<>(clock, TTL);
        this.groupNames = new ExpiringReads<>(clock, TTL);
    }

    /** Players first, then the sender's accounts, then mapped groups, for an argument of any type. */
    public @NotNull SuggestionProvider<Source> parties() {
        return (ctx, input) -> {
            List<Suggestion> players = onlinePlayers(ctx);
            if (treasury == null) {
                return CompletableFuture.completedFuture(matching(players, input));
            }
            return accountsOf(senderId(ctx))
                    .thenCombine(mappedGroups(), (accounts, groups) ->
                            matching(combined(players, accounts, groups), input));
        };
    }

    /** The sender's accounts only, for an argument that must name an account. */
    public @NotNull SuggestionProvider<Source> accounts() {
        return (ctx, input) -> treasury == null
                ? CompletableFuture.completedFuture(List.of())
                : accountsOf(senderId(ctx)).thenApply(accounts -> matching(accounts, input));
    }

    /**
     * The accounts and groups the sender may spend for, for {@code --as}: those of whose account they
     * are an authorizer.
     */
    public @NotNull SuggestionProvider<Source> spendable() {
        return (ctx, input) -> {
            UUID sender = senderId(ctx);
            return treasury == null || sender == null
                    ? CompletableFuture.completedFuture(List.of())
                    : spendable.get(sender, _ -> read(() -> readSpendable(sender)), List.of())
                            .thenApply(parties -> matching(parties, input));
        };
    }

    private @NotNull List<Suggestion> readSpendable(@NotNull UUID sender) {
        List<Suggestion> suggestions = new ArrayList<>(readAccounts(sender, true));
        for (GroupMapping mapping : backend.listGroupMappings()) {
            if (isAuthorizer(mapping.group().accountId(), sender)) {
                addBareAndTyped(suggestions, PartyType.GROUP, mapping.group().groupName());
            }
        }
        return List.copyOf(suggestions);
    }

    private boolean isAuthorizer(int accountId, @NotNull UUID player) {
        return treasury.getAuthorizers(accountId).stream().anyMatch(row -> player.equals(row.getMemberUuid()));
    }

    /**
     * Mapped groups by their names alone, for an argument that takes a group's name rather than a
     * party, such as {@code /realty group map <group>}.
     */
    public @NotNull SuggestionProvider<Source> groups() {
        return (ctx, input) -> groupNames().thenApply(names ->
                matching(names.stream().map(Suggestion::suggestion).toList(), input));
    }

    private <T> @NotNull CompletableFuture<T> read(@NotNull Supplier<T> read) {
        return CompletableFuture.supplyAsync(read, lookupExecutor);
    }

    private static @Nullable UUID senderId(@NotNull CommandContext<Source> ctx) {
        return ctx.sender().source() instanceof Player player ? player.getUniqueId() : null;
    }

    /** Those the sender can see, so that a vanished player is not given away. */
    private @NotNull List<Suggestion> onlinePlayers(@NotNull CommandContext<Source> ctx) {
        return server.getOnlinePlayers().stream()
                .filter(player -> !(ctx.sender().source() instanceof Player viewer) || viewer.canSee(player))
                .map(Player::getName)
                .map(Suggestion::suggestion)
                .toList();
    }

    /**
     * The sender's accounts that can be named as a party, which are not personal and have no
     * {@link AccountProblem}. An account with no display name is offered by its id, as {@code gov:#12},
     * and so is a business account while Business finds firms by name.
     */
    @NotNull CompletableFuture<List<Suggestion>> accountsOf(@Nullable UUID sender) {
        return sender == null
                ? CompletableFuture.completedFuture(List.of())
                : accounts.get(sender, _ -> read(() -> readAccounts(sender, false)), List.of());
    }

    private @NotNull List<Suggestion> readAccounts(@NotNull UUID sender, boolean spendableOnly) {
        List<Suggestion> suggestions = new ArrayList<>();
        boolean firmsByName = firms.current().isPresent();
        for (Account account : treasury.getAccountsByMember(sender)) {
            Optional<AccountKind> kind = TreasuryAccountKinds.of(account.getAccountType());
            if (kind.isEmpty() || AccountProblem.of(account, kind.get()).isPresent()) {
                continue;
            }
            if (spendableOnly && !isAuthorizer(account.getAccountId(), sender)) {
                continue;
            }
            PartyType type = PartyType.of(kind.get());
            String name = account.getDisplayName();
            if (name == null || name.isBlank()) {
                suggestions.add(Suggestion.suggestion(type.typedId(account.getAccountId())));
            } else if (type == PartyType.BUSINESS && firmsByName) {
                suggestions.add(TooltipSuggestion.suggestion(type.typedId(account.getAccountId()), new LiteralMessage(name)));
            } else {
                addBareAndTyped(suggestions, type, name);
            }
        }
        return List.copyOf(suggestions);
    }

    /** Mapped groups as parties, each by its bare name and as {@code grp:}. */
    @NotNull CompletableFuture<List<Suggestion>> mappedGroups() {
        return groupNames().thenApply(names -> {
            List<Suggestion> suggestions = new ArrayList<>();
            for (String name : names) {
                addBareAndTyped(suggestions, PartyType.GROUP, name);
            }
            return suggestions;
        });
    }

    private @NotNull CompletableFuture<List<String>> groupNames() {
        return groupNames.get(ALL_GROUPS, _ -> read(this::readGroupNames), List.of());
    }

    private @NotNull List<String> readGroupNames() {
        return backend.listGroupMappings().stream()
                .map(mapping -> mapping.group().groupName())
                .toList();
    }

    private static void addBareAndTyped(@NotNull List<Suggestion> suggestions, @NotNull PartyType type,
                                        @NotNull String name) {
        suggestions.add(Suggestion.suggestion(PartyName.quoteIfNeeded(name)));
        suggestions.add(Suggestion.suggestion(type.typed(name)));
    }

    /**
     * The first {@link #LIMIT} suggestions that start with the argument being typed. Cloud filters
     * them too, but only after the limit would have cut off a match.
     */
    private static @NotNull List<Suggestion> matching(@NotNull List<Suggestion> suggestions,
                                                      @NotNull CommandInput input) {
        String typed = PartyName.lastArgument(input.remainingInput());
        return suggestions.stream()
                .filter(suggestion -> suggestion.suggestion().regionMatches(true, 0, typed, 0, typed.length()))
                .limit(LIMIT)
                .toList();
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
