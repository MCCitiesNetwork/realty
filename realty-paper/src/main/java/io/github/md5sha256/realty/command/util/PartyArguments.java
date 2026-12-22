package io.github.md5sha256.realty.command.util;

import io.github.md5sha256.realty.api.ExecutorState;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.localisation.MessageContainer;
import io.github.md5sha256.realty.localisation.MessageKeys;
import io.github.md5sha256.realty.party.PartyName;
import io.github.md5sha256.realty.party.PartyRefusal;
import io.github.md5sha256.realty.party.PartyResolver;
import io.github.md5sha256.realty.party.PartyResolver.Resolution;
import io.github.md5sha256.realty.party.PartyType;
import io.github.md5sha256.realty.settings.DefaultParties;
import io.github.md5sha256.realty.util.PartyNames;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.incendo.cloud.component.CommandComponent;
import org.incendo.cloud.paper.util.sender.Source;
import org.incendo.cloud.parser.flag.CommandFlag;
import org.incendo.cloud.suggestion.SuggestionProvider;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * The party name a command takes for a landlord, an authority, a fee recipient, a listing or a
 * group's account: its flag, and its resolution to a {@link Party}. Its suggestions are
 * {@link PartySuggestions}. A name says its own type with a prefix, such as {@code gov:Interior};
 * see {@link PartyName}.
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
            sender.sendMessage(defaultUnresolved(messages, role));
        } else {
            onResolved.accept(fallback);
        }
    }

    /**
     * Decides who holds a freehold that a command creates, and passes it to {@code onResolved}: the
     * {@code --titleholder} given, the default from settings.yml, or {@code null} for nobody. Refuses
     * as {@link #refuseUnresolvedTitleholder} does.
     */
    public static void resolveTitleholder(@NotNull PartyResolver resolver, @NotNull ExecutorState executorState,
                                          @NotNull MessageContainer messages, @NotNull CommandSender sender,
                                          @Nullable String typed, @NotNull DefaultParties defaults,
                                          @NotNull Consumer<@Nullable Party> onResolved) {
        if (typed != null) {
            resolveThen(resolver, executorState, messages, sender, typed, PartyType.ALL, onResolved);
        } else if (!refuseUnresolvedTitleholder(messages, sender, defaults)) {
            onResolved.accept(defaults.freeholdTitleholder());
        }
    }

    /**
     * Whether a command that creates a freehold without {@code --titleholder} must refuse,
     * because a default titleholder is set but could not be resolved. Falling back to no
     * titleholder would put up for sale a plot that the setting meant to give away.
     * Tells {@code sender} why when it refuses.
     */
    public static boolean refuseUnresolvedTitleholder(@NotNull MessageContainer messages,
                                                      @NotNull CommandSender sender,
                                                      @NotNull DefaultParties defaults) {
        if (!defaults.freeholdTitleholderUnresolved()) {
            return false;
        }
        sender.sendMessage(defaultUnresolved(messages, "titleholder"));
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
        resolve(resolver, executorState, messages, sender, typed, accepted, true,
                resolved -> onResolved.accept(resolved.party()));
    }

    /**
     * As {@link #resolveThen}, but passes on the {@link Resolution.Resolved resolution}, whose name
     * finds the party again with one lookup, and stays on the database executor, for a caller whose
     * next step reads the database: going through the main thread would only delay it.
     */
    public static void resolveNamedThen(@NotNull PartyResolver resolver, @NotNull ExecutorState executorState,
                                        @NotNull MessageContainer messages, @NotNull CommandSender sender,
                                        @NotNull String typed, @NotNull Set<PartyType> accepted,
                                        @NotNull Consumer<Resolution.Resolved> onResolved) {
        resolve(resolver, executorState, messages, sender, typed, accepted, false, onResolved);
    }

    /**
     * As {@link #resolveThen}, but also passes on the party's display name, read on the database
     * executor because an account's name may come from Treasury.
     */
    public static void resolveDisplayedThen(@NotNull PartyResolver resolver, @NotNull PartyNames partyNames,
                                            @NotNull ExecutorState executorState,
                                            @NotNull MessageContainer messages, @NotNull CommandSender sender,
                                            @NotNull String typed, @NotNull Set<PartyType> accepted,
                                            @NotNull BiConsumer<Party, String> onResolved) {
        resolve(resolver, executorState, messages, sender, typed, accepted, false, resolved -> {
            Party party = resolved.party();
            String displayName = partyNames.display(party);
            executorState.mainThreadExec().execute(() -> onResolved.accept(party, displayName));
        });
    }

    /**
     * @param onMainThread whether {@code onResolved} and a refusal run on the main thread, or stay on
     *                     the database executor
     */
    private static void resolve(@NotNull PartyResolver resolver, @NotNull ExecutorState executorState,
                                @NotNull MessageContainer messages, @NotNull CommandSender sender,
                                @NotNull String typed, @NotNull Set<PartyType> accepted, boolean onMainThread,
                                @NotNull Consumer<Resolution.Resolved> onResolved) {
        PartyName name;
        switch (PartyName.parse(typed)) {
            case PartyName parsed -> name = parsed;
            case PartyRefusal refusal -> {
                sender.sendMessage(message(messages, refusal));
                return;
            }
        }
        UUID senderId = sender instanceof Player player ? player.getUniqueId() : null;
        Consumer<Resolution> handle = resolution -> {
            switch (resolution) {
                case Resolution.Resolved resolved -> onResolved.accept(resolved);
                case PartyRefusal refusal -> sender.sendMessage(message(messages, refusal));
            }
        };
        CompletableFuture<Resolution> resolving =
                CompletableFuture.supplyAsync(() -> resolver.resolve(name, accepted, senderId), executorState.dbExec());
        (onMainThread ? resolving.thenAcceptAsync(handle, executorState.mainThreadExec()) : resolving.thenAccept(handle))
                .exceptionally(ex -> {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    sender.sendMessage(messages.messageFor(MessageKeys.COMMON_ERROR,
                            Placeholder.unparsed("error", String.valueOf(cause.getMessage()))));
                    return null;
                });
    }

    /** The message for a name that was refused, filled with the placeholders the refusal carries. */
    public static @NotNull Component message(@NotNull MessageContainer messages, @NotNull PartyRefusal refusal) {
        List<TagResolver> placeholders = new ArrayList<>();
        placeholders.add(Placeholder.unparsed("name", refusal.name()));
        refusal.placeholders().forEach((placeholder, value) -> placeholders.add(Placeholder.unparsed(placeholder, value)));
        return messages.messageFor(refusal.messageKey(), placeholders.toArray(TagResolver[]::new));
    }

    private static @NotNull Component defaultUnresolved(@NotNull MessageContainer messages, @NotNull String role) {
        return messages.messageFor(MessageKeys.ERROR_DEFAULT_PARTY_UNRESOLVED, Placeholder.unparsed("role", role));
    }
}
