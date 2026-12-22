package io.github.md5sha256.realty.command;

import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import io.github.md5sha256.realty.access.AccessNames;
import io.github.md5sha256.realty.access.AccessTarget;
import io.github.md5sha256.realty.access.PlotAccessEditor;
import io.github.md5sha256.realty.access.PlotAccessName;
import io.github.md5sha256.realty.access.PlotAccessResolver;
import io.github.md5sha256.realty.api.ExecutorState;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.github.md5sha256.realty.auth.RegionRights;
import io.github.md5sha256.realty.command.util.PartyArguments;
import io.github.md5sha256.realty.command.util.PartyNameParser;
import io.github.md5sha256.realty.command.util.WorldGuardRegionResolver;
import io.github.md5sha256.realty.localisation.MessageContainer;
import io.github.md5sha256.realty.localisation.MessageKeys;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.incendo.cloud.Command;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.paper.util.sender.Source;
import org.incendo.cloud.suggestion.SuggestionProvider;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * Handles {@code /realty add <name> [region]} and {@code /realty remove <name> [region]}: who may build
 * on a region. A name is a player, a permission group ({@code grp:builders}, which needs no account), a
 * firm ({@code bus:Acme}, everyone it employs), a firm's role ({@code bus:Acme/Architect}), or a
 * government account. None of them gets a say over the plot.
 *
 * <p>Base permissions: {@code realty.command.add} and {@code realty.command.remove}. Acting on another
 * player's region also needs {@code realty.command.add.others} or {@code realty.command.remove.others}.</p>
 */
public record PlotAccessCommandGroup(@NotNull RegionRights rights,
                                     @NotNull PlotAccessResolver resolver,
                                     @NotNull PlotAccessEditor editor,
                                     @NotNull AccessNames names,
                                     @NotNull SuggestionProvider<Source> partySuggestions,
                                     @NotNull ExecutorState executorState,
                                     @NotNull MessageContainer messages) implements CustomCommandBean {

    private enum Action {
        ADD("add", MessageKeys.ADD_NO_PERMISSION),
        REMOVE("remove", MessageKeys.REMOVE_NO_PERMISSION);

        private final String literal;
        private final String noPermission;

        Action(@NotNull String literal, @NotNull String noPermission) {
            this.literal = literal;
            this.noPermission = noPermission;
        }

        private @NotNull String permission() {
            return "realty.command." + literal;
        }
    }

    @Override
    public @NotNull List<Command<? extends Source>> commands(@NotNull Command.Builder<Source> builder) {
        return List.of(command(builder, Action.ADD), command(builder, Action.REMOVE));
    }

    private @NotNull Command<? extends Source> command(@NotNull Command.Builder<Source> builder,
                                                       @NotNull Action action) {
        return builder
                .literal(action.literal)
                .permission(action.permission())
                .required("name", PartyNameParser.partyName(), partySuggestions)
                .optional("region", WorldGuardRegionResolver.worldGuardRegionResolver())
                .handler(ctx -> execute(ctx, action))
                .build();
    }

    private void execute(@NotNull CommandContext<Source> ctx, @NotNull Action action) {
        CommandSender sender = ctx.sender().source();
        String typed = ctx.get("name");
        WorldGuardRegion region = ctx.<WorldGuardRegion>optional("region")
                .orElseGet(() -> sender instanceof Player player
                        ? WorldGuardRegionResolver.resolveAtLocation(player.getLocation()) : null);
        if (region == null) {
            sender.sendMessage(messages.messageFor(MessageKeys.ERROR_NO_REGION));
            return;
        }
        Set<UUID> members = Set.copyOf(region.region().getMembers().getUniqueIds());
        mayAct(sender, region, action)
                .thenComposeAsync(may -> may ? change(typed, region, members, action, sender)
                        : CompletableFuture.completedFuture(messages.messageFor(action.noPermission)),
                        executorState.dbExec())
                .exceptionally(ex -> {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    return messages.messageFor(MessageKeys.COMMON_ERROR,
                            Placeholder.unparsed("error", String.valueOf(cause.getMessage())));
                })
                .thenAccept(sender::sendMessage);
    }

    /** Reads WorldGuard, so call it on the main thread. */
    private @NotNull CompletableFuture<Boolean> mayAct(@NotNull CommandSender sender, @NotNull WorldGuardRegion region,
                                                       @NotNull Action action) {
        if (!(sender instanceof Player player) || sender.hasPermission(action.permission() + ".others")) {
            return CompletableFuture.completedFuture(true);
        }
        RegionRights.Owns owns = RegionRights.Owns.of(region, WorldGuardPlugin.inst().wrapPlayer(player));
        return rights.may(player, region, owns, RegionRights.Tier.MANAGE);
    }

    private static @Nullable UUID playerId(@NotNull CommandSender sender) {
        return sender instanceof Player player ? player.getUniqueId() : null;
    }

    /** Finds who is named, makes the change and gives the reply. Runs on the database executor. */
    private @NotNull CompletableFuture<Component> change(@NotNull String typed, @NotNull WorldGuardRegion region,
                                                         @NotNull Set<UUID> members, @NotNull Action action,
                                                         @NotNull CommandSender sender) {
        UUID senderId = playerId(sender);
        // Asked again when the region's turn comes, as the plot may be sold before it.
        Function<WorldGuardRegion, CompletableFuture<Boolean>> mayStill = current -> CompletableFuture
                .supplyAsync(() -> mayAct(sender, current, action), executorState.mainThreadExec())
                .thenCompose(Function.identity());
        AccessTarget target = switch (PlotAccessName.parse(typed)) {
            case PlotAccessName.Parsed.Refused(var refusal) -> new AccessTarget.Refused(refusal);
            case PlotAccessName.Parsed.Ok(PlotAccessName name) -> action == Action.ADD
                    ? resolver.toAdd(name, senderId) : resolver.toRemove(name, region, members, senderId);
        };
        if (target instanceof AccessTarget.Refused(var refusal)) {
            return CompletableFuture.completedFuture(PartyArguments.message(messages, refusal));
        }
        String regionId = region.region().getId();
        PlotAccessReplies replies = new PlotAccessReplies(messages, names);
        return switch (action) {
            case ADD -> editor.add(region, target, senderId, mayStill)
                    .thenApplyAsync(result -> replies.added(result, target, regionId), executorState.dbExec());
            case REMOVE -> editor.remove(region, target, mayStill)
                    .thenApplyAsync(result -> replies.removed(result, target, regionId), executorState.dbExec());
        };
    }
}
