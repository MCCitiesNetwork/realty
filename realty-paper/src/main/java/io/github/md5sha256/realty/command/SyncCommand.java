package io.github.md5sha256.realty.command;

import io.github.md5sha256.realty.access.PlotAccessSync;
import io.github.md5sha256.realty.localisation.MessageContainer;
import io.github.md5sha256.realty.localisation.MessageKeys;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.command.CommandSender;
import org.incendo.cloud.Command;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.paper.util.sender.Source;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Handles {@code /realty sync}: brings every plot's building access into step with Treasury and
 * Business now, rather than at the next timed run.
 *
 * <p>Permission: {@code realty.command.sync}.</p>
 */
public record SyncCommand(@NotNull PlotAccessSync sync, @NotNull MessageContainer messages)
        implements CustomCommandBean.Single {

    @Override
    public @NotNull Command<? extends Source> command(@NotNull Command.Builder<Source> builder) {
        return builder
                .literal("sync")
                .permission("realty.command.sync")
                .handler(this::execute)
                .build();
    }

    private void execute(@NotNull CommandContext<Source> ctx) {
        CommandSender sender = ctx.sender().source();
        sender.sendMessage(messages.messageFor(MessageKeys.SYNC_STARTED));
        sync.run().thenAccept(report -> replies(messages, report).forEach(sender::sendMessage))
                .exceptionally(ex -> {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    sender.sendMessage(messages.messageFor(MessageKeys.COMMON_ERROR,
                            Placeholder.unparsed("error", String.valueOf(cause.getMessage()))));
                    return null;
                });
    }

    /** The line that says the run ended, then one line per problem. */
    static @NotNull List<Component> replies(@NotNull MessageContainer messages,
                                            @NotNull PlotAccessSync.SyncReport report) {
        List<Component> lines = new ArrayList<>();
        lines.add(messages.messageFor(MessageKeys.SYNC_FINISHED,
                Placeholder.unparsed("checked", String.valueOf(report.checked())),
                Placeholder.unparsed("changed", String.valueOf(report.changed()))));
        report.problems().stream().sorted().forEach(problem ->
                lines.add(messages.messageFor(MessageKeys.SYNC_PROBLEM, Placeholder.unparsed("problem", problem))));
        return lines;
    }
}
