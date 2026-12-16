package io.github.md5sha256.realty.command.util;

import io.github.md5sha256.realty.api.ExecutorState;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.localisation.MessageContainer;
import io.github.md5sha256.realty.localisation.MessageKeys;
import io.github.md5sha256.realty.settings.DefaultParties;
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
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * The party name a command takes for a landlord, an authority, a fee recipient, a listing or a
 * group's account: its flag, and its resolution to a {@link Party}. Its suggestions are
 * {@link PartySuggestions}. A name says its own type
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

    /** The message for a refused name, filled with the placeholders the refusal carries. */
    public static @NotNull Component refusal(@NotNull MessageContainer messages,
                                             @NotNull PartyResolver.Resolution.Refused refused) {
        return message(messages, refused.messageKey(), refused.name(), refused.placeholders());
    }

    /** The message for a name that could not be parsed, filled with the placeholders it carries. */
    public static @NotNull Component invalid(@NotNull MessageContainer messages,
                                             @NotNull PartyName.Parsed.Invalid invalid) {
        return message(messages, invalid.messageKey(), invalid.text(), invalid.placeholders());
    }

    private static @NotNull Component message(@NotNull MessageContainer messages, @NotNull String key,
                                              @NotNull String name, @NotNull Map<String, String> others) {
        List<TagResolver> placeholders = new ArrayList<>();
        placeholders.add(Placeholder.unparsed("name", name));
        others.forEach((placeholder, value) -> placeholders.add(Placeholder.unparsed(placeholder, value)));
        return messages.messageFor(key, placeholders.toArray(TagResolver[]::new));
    }

    private static @NotNull Component defaultUnresolved(@NotNull MessageContainer messages, @NotNull String role) {
        return messages.messageFor(MessageKeys.ERROR_DEFAULT_PARTY_UNRESOLVED, Placeholder.unparsed("role", role));
    }
}
