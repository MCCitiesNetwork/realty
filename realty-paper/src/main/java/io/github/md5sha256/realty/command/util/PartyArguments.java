package io.github.md5sha256.realty.command.util;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.ExecutorState;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.localisation.MessageContainer;
import io.github.md5sha256.realty.localisation.MessageKeys;
import io.github.md5sha256.realty.settings.DefaultParties;
import io.paradaux.treasury.api.TreasuryApi;
import io.paradaux.treasury.model.economy.Account;
import io.paradaux.treasury.model.economy.AccountType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.incendo.cloud.component.CommandComponent;
import org.incendo.cloud.paper.util.sender.Source;
import org.incendo.cloud.parser.flag.CommandFlag;
import org.incendo.cloud.suggestion.Suggestion;
import org.incendo.cloud.suggestion.SuggestionProvider;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * The party name a command takes for a landlord, an authority, a fee recipient, a listing or a
 * group's account: its suggestions, and its resolution to a {@link Party}. A name says its own type
 * with a prefix, such as {@code gov:Interior}; see {@link PartyName}.
 */
public final class PartyArguments {

    private PartyArguments() {}

    /**
     * A {@code --<role> <name>} flag, such as {@code --landlord}, whose name is resolved to a party
     * in the handler. Its value may be quoted: {@code --landlord bus:"Acme Inc."}.
     */
    public static @NotNull CommandFlag<String> nameFlag(@NotNull String role,
                                                        @NotNull SuggestionProvider<Source> suggestions) {
        return CommandFlag.<Source>builder(role)
                .withComponent(CommandComponent.<Source, String>builder(role, PartyNameParser.partyName())
                        .suggestionProvider(suggestions))
                .build();
    }

    /**
     * Online players first, then the sender's accounts, then mapped groups: each by its bare name
     * and, for accounts and groups, also prefixed with its type, such as {@code Steve},
     * {@code Interior}, {@code gov:Interior}, {@code "Acme Inc."}, {@code bus:"Acme Inc."},
     * {@code mayors}, {@code grp:mayors}.
     * The accounts and groups are looked up on {@code lookupExecutor}, because both lookups do
     * blocking I/O.
     */
    public static @NotNull SuggestionProvider<Source> suggestions(@Nullable TreasuryApi treasury,
                                                                  @NotNull RealtyBackend backend,
                                                                  @NotNull Executor lookupExecutor) {
        if (treasury == null) {
            // Without Treasury only players can be parties.
            return (ctx, input) -> CompletableFuture.completedFuture(onlinePlayers());
        }
        return treasurySuggestions(treasury, backend, lookupExecutor);
    }

    // A lambda capturing a TreasuryApi loads that class when it is created, even if the captured
    // value is null, so it must not be created on a server without Treasury. Keeping each such
    // lambda in a method that is only called once Treasury is known to be present guarantees that.
    private static @NotNull SuggestionProvider<Source> treasurySuggestions(@NotNull TreasuryApi treasury,
                                                                           @NotNull RealtyBackend backend,
                                                                           @NotNull Executor lookupExecutor) {
        return (ctx, input) -> {
            List<Suggestion> players = onlinePlayers();
            UUID senderId = ctx.sender().source() instanceof Player player ? player.getUniqueId() : null;
            return CompletableFuture.supplyAsync(
                    () -> combined(players, accountsOf(treasury, senderId), mappedGroups(backend)),
                    lookupExecutor).exceptionally(_ -> players);
        };
    }

    /**
     * The sender's accounts only, offered as {@link #suggestions} offers them, for an argument
     * that must name an account.
     */
    public static @NotNull SuggestionProvider<Source> accountSuggestions(@Nullable TreasuryApi treasury,
                                                                         @NotNull Executor lookupExecutor) {
        if (treasury == null) {
            return (ctx, input) -> CompletableFuture.completedFuture(List.of());
        }
        return treasuryAccountSuggestions(treasury, lookupExecutor);
    }

    private static @NotNull SuggestionProvider<Source> treasuryAccountSuggestions(@NotNull TreasuryApi treasury,
                                                                                  @NotNull Executor lookupExecutor) {
        return (ctx, input) -> {
            UUID senderId = ctx.sender().source() instanceof Player player ? player.getUniqueId() : null;
            return CompletableFuture.supplyAsync(() -> accountsOf(treasury, senderId), lookupExecutor)
                    .exceptionally(_ -> List.of());
        };
    }

    /** Mapped groups only, looked up on {@code lookupExecutor}. */
    public static @NotNull SuggestionProvider<Source> groupSuggestions(@NotNull RealtyBackend backend,
                                                                       @NotNull Executor lookupExecutor) {
        return (ctx, input) -> CompletableFuture.supplyAsync(() -> mappedGroups(backend), lookupExecutor)
                .exceptionally(_ -> List.of());
    }

    private static @NotNull List<Suggestion> onlinePlayers() {
        return Bukkit.getOnlinePlayers().stream()
                .map(Player::getName)
                .map(Suggestion::suggestion)
                .toList();
    }

    /**
     * The sender's non-personal, non-archived accounts, each by its bare name and prefixed with its
     * type: {@code Interior}, {@code gov:Interior}. A bare name resolves when nothing else has it, and
     * the prefixed form when something does. An account with no display name is offered by its id,
     * as {@code gov:#12}.
     */
    static @NotNull List<Suggestion> accountsOf(@NotNull TreasuryApi treasury, @Nullable UUID senderId) {
        if (senderId == null) {
            return List.of();
        }
        List<Suggestion> accounts = new ArrayList<>();
        for (Account account : treasury.getAccountsByMember(senderId)) {
            if (account.getAccountType() == AccountType.PERSONAL || account.isArchived()) {
                continue;
            }
            PartyType type = PartyType.of(AccountKind.valueOf(account.getAccountType().name()));
            String name = account.getDisplayName();
            if (name == null || name.isBlank()) {
                accounts.add(Suggestion.suggestion(type.prefix() + ":#" + account.getAccountId()));
            } else {
                accounts.add(Suggestion.suggestion(PartyName.quoteIfNeeded(name)));
                accounts.add(Suggestion.suggestion(type.typed(name)));
            }
        }
        return accounts;
    }

    /** Mapped groups, each by its bare name and as {@code grp:<name>}. */
    static @NotNull List<Suggestion> mappedGroups(@NotNull RealtyBackend backend) {
        List<Suggestion> groups = new ArrayList<>();
        for (var mapping : backend.listGroupMappings()) {
            String name = mapping.group().groupName();
            groups.add(Suggestion.suggestion(PartyName.quoteIfNeeded(name)));
            groups.add(Suggestion.suggestion(PartyType.GROUP.typed(name)));
        }
        return groups;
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

    /**
     * Decides which party gets a role that a command names with {@code --<role> <name>}, and passes it
     * to {@code onResolved}: the name given, resolved as {@link #resolveThen} does with every type
     * accepted; or with no name, {@code fallback} (the default from settings.yml), or a refusal when
     * that default could not be resolved.
     */
    public static void resolveOrDefault(@NotNull PartyResolver resolver, @NotNull ExecutorState executorState,
                                        @NotNull MessageContainer messages, @NotNull CommandSender sender,
                                        @NotNull String role, @Nullable String typed,
                                        @Nullable Party fallback, @NotNull Consumer<Party> onResolved) {
        if (typed != null) {
            resolveThen(resolver, executorState, messages, sender, typed, PartyType.ALL, onResolved);
        } else if (fallback == null) {
            sender.sendMessage(messages.messageFor(MessageKeys.ERROR_DEFAULT_PARTY_UNRESOLVED,
                    Placeholder.unparsed("role", role)));
        } else {
            onResolved.accept(fallback);
        }
    }

    /**
     * Whether a command that creates a freehold without {@code --titleholder} must refuse,
     * because a default titleholder is set but could not be resolved. Falling back to no
     * titleholder would put up for sale a plot that the setting meant to give to a player.
     * Tells {@code sender} why when it refuses.
     */
    public static boolean refuseUnresolvedTitleholder(@NotNull MessageContainer messages,
                                                      @NotNull CommandSender sender,
                                                      @NotNull DefaultParties defaults) {
        if (!defaults.freeholdTitleholderUnresolved()) {
            return false;
        }
        sender.sendMessage(messages.messageFor(MessageKeys.ERROR_DEFAULT_PARTY_UNRESOLVED,
                Placeholder.unparsed("role", "titleholder")));
        return true;
    }

    /**
     * Parses {@code typed} on the calling thread, refusing it at once if it is not a valid party
     * name. Otherwise resolves it with {@code resolver} on the database executor, as one of the
     * {@code accepted} types, then on the main thread either passes the party to
     * {@code onResolved} or tells {@code sender} why it was refused. An error while resolving
     * ends the command with an error message.
     */
    public static void resolveThen(@NotNull PartyResolver resolver, @NotNull ExecutorState executorState,
                                   @NotNull MessageContainer messages, @NotNull CommandSender sender,
                                   @NotNull String typed, @NotNull Set<PartyType> accepted,
                                   @NotNull Consumer<Party> onResolved) {
        PartyName name;
        switch (PartyName.parse(typed)) {
            case PartyName.Parsed.Valid valid -> name = valid.name();
            case PartyName.Parsed.Invalid invalid -> {
                sender.sendMessage(invalid(messages, invalid));
                return;
            }
        }
        UUID senderId = sender instanceof Player player ? player.getUniqueId() : null;
        CompletableFuture.supplyAsync(() -> resolver.resolve(name, accepted, senderId), executorState.dbExec())
                .thenAcceptAsync(resolution -> {
                    switch (resolution) {
                        case PartyResolver.Resolution.Resolved resolved -> onResolved.accept(resolved.party());
                        case PartyResolver.Resolution.Refused refused -> sender.sendMessage(refusal(messages, refused));
                    }
                }, executorState.mainThreadExec())
                .exceptionally(ex -> {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    sender.sendMessage(messages.messageFor(MessageKeys.COMMON_ERROR,
                            Placeholder.unparsed("error", String.valueOf(cause.getMessage()))));
                    return null;
                });
    }

    /** The message for a refused name, with its type and, for an ambiguous name, the forms to choose from. */
    public static @NotNull Component refusal(@NotNull MessageContainer messages,
                                             @NotNull PartyResolver.Resolution.Refused refused) {
        return messages.messageFor(refused.messageKey(),
                Placeholder.unparsed("name", refused.name()),
                // The player-not-found message names the player as <player>.
                Placeholder.unparsed("player", refused.name()),
                Placeholder.unparsed("type", refused.type() != null ? refused.type().typeName() : ""),
                Placeholder.unparsed("choices", String.join(", ", refused.choices())));
    }

    /** The message for a name that could not be parsed. */
    public static @NotNull Component invalid(@NotNull MessageContainer messages,
                                             @NotNull PartyName.Parsed.Invalid invalid) {
        return messages.messageFor(invalid.messageKey(),
                Placeholder.unparsed("name", invalid.text()),
                Placeholder.unparsed("type-prefix", invalid.text()));
    }
}
