package io.github.md5sha256.realty.command;

import io.github.md5sha256.realty.localisation.MessageContainer;
import io.github.md5sha256.realty.localisation.MessageKeys;
import org.bukkit.command.CommandSender;
import org.incendo.cloud.paper.util.sender.Source;
import org.incendo.cloud.Command;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.parser.standard.StringParser;
import org.incendo.cloud.suggestion.Suggestion;
import org.incendo.cloud.suggestion.SuggestionProvider;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/**
 * Handles {@code /realty help [category]}.
 *
 * <p>Categories: discovery, tenancy, ownership, negotiation and administration.
 * Permission: {@code realty.command.help}.</p>
 */
public record HelpCommand(
        @NotNull MessageContainer messages
) implements CustomCommandBean {

    private static final List<String> CATEGORIES = List.of("discovery", "tenancy", "ownership", "negotiation");

    private static boolean admin(CommandSender sender) {
        return sender.hasPermission("realty.command.reload") || sender.hasPermission("realty.command.create.freehold")
                || sender.hasPermission("realty.command.create.leasehold") || sender.hasPermission("realty.command.delete");
    }

    @Override
    public @NotNull List<Command<? extends Source>> commands(@NotNull Command.Builder<Source> builder) {
        var base = builder
                .literal("help")
                .permission("realty.command.help");
        return List.of(
                base.handler(this::executeMain).build(),
                base.required("category", StringParser.stringParser(), categorySuggestions())
                        .handler(this::executeCategory)
                        .build()
        );
    }

    private static @NotNull SuggestionProvider<Source> categorySuggestions() {
        return (ctx, input) -> CompletableFuture.completedFuture(
                java.util.stream.Stream.concat(CATEGORIES.stream(), admin(ctx.sender().source())
                        ? java.util.stream.Stream.of("administration") : java.util.stream.Stream.empty())
                        .filter(name -> name.startsWith(input.lastRemainingToken().toLowerCase(Locale.ROOT)))
                        .sorted()
                        .map(Suggestion::suggestion)
                        .toList()
        );
    }

    private void executeMain(@NotNull CommandContext<Source> ctx) {
        CommandSender sender = ctx.sender().source();
        sender.sendMessage(messages.messageFor(MessageKeys.HELP_MAIN));
        if (admin(sender)) sender.sendMessage(messages.messageFor("help.admin-link"));
    }

    private void executeCategory(@NotNull CommandContext<Source> ctx) {
        CommandSender sender = ctx.sender().source();
        String category = ctx.<String>get("category").toLowerCase(Locale.ROOT);
        switch (category) {
            case "discovery" -> sender.sendMessage(messages.messageFor("help.discovery"));
            case "tenancy" -> sender.sendMessage(messages.messageFor("help.tenancy"));
            case "ownership" -> {
                sender.sendMessage(messages.messageFor("help.ownership"));
                sender.sendMessage(messages.messageFor(MessageKeys.HELP_MANAGEMENT));
            }
            case "negotiation" -> {
                sender.sendMessage(messages.messageFor(MessageKeys.HELP_OFFERS));
                sender.sendMessage(messages.messageFor(MessageKeys.HELP_AUCTIONS));
            }
            case "basics" -> sender.sendMessage(messages.messageFor(MessageKeys.HELP_BASICS));
            case "management" -> sender.sendMessage(messages.messageFor(MessageKeys.HELP_MANAGEMENT));
            case "offers" -> sender.sendMessage(messages.messageFor(MessageKeys.HELP_OFFERS));
            case "auctions" -> sender.sendMessage(messages.messageFor(MessageKeys.HELP_AUCTIONS));
            case "admin", "administration" -> sender.sendMessage(messages.messageFor(
                    admin(sender) ? MessageKeys.HELP_ADMIN : MessageKeys.HELP_UNKNOWN_CATEGORY));
            default -> sender.sendMessage(messages.messageFor(MessageKeys.HELP_UNKNOWN_CATEGORY));
        }
    }
}
