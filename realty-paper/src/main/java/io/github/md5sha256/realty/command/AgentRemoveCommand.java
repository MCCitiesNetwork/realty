package io.github.md5sha256.realty.command;

import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import io.github.md5sha256.realty.api.ExecutorState;
import io.github.md5sha256.realty.api.RealtyPaperApi;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.github.md5sha256.realty.api.event.AgentRemovedEvent;
import io.github.md5sha256.realty.api.event.RealtyNotificationEvent;
import io.github.md5sha256.realty.auth.RegionRights;
import io.github.md5sha256.realty.command.util.AuthorityParser;
import io.github.md5sha256.realty.command.util.WorldGuardRegionResolver;
import io.github.md5sha256.realty.event.RealtyEventDispatch;
import io.github.md5sha256.realty.localisation.MessageContainer;
import io.github.md5sha256.realty.localisation.MessageKeys;
import io.github.md5sha256.realty.util.PartyNames;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Server;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.incendo.cloud.Command;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.paper.util.sender.Source;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.UUID;

/**
 * Handles {@code /realty agent remove <player> <region>}.
 *
 * <p>Removes a player from the sanctioned auctioneers list for a region.</p>
 *
 * <p>Permission: {@code realty.command.agent.remove}.</p>
 */
public record AgentRemoveCommand(@NotNull Server server,
                                  @NotNull RealtyPaperApi api,
                                  @NotNull RegionRights rights,
                                  @NotNull ExecutorState executorState,
                                  @NotNull MessageContainer messages,
                                  @NotNull RealtyEventDispatch events,
                                  @NotNull PartyNames partyNames) implements CustomCommandBean.Single {

    @Override
    public @NotNull Command<? extends Source> command(@NotNull Command.Builder<Source> builder) {
        return builder
                .literal("agent")
                .literal("remove")
                .permission("realty.command.agent.remove")
                .required("player", AuthorityParser.authority(server))
                .optional("region", WorldGuardRegionResolver.worldGuardRegionResolver(WorldGuardRegionResolver.Operation.OWNED))
                .handler(this::execute)
                .build();
    }

    private void execute(@NotNull CommandContext<Source> ctx) {
        CommandSender sender = ctx.sender().source();
        if (!(sender instanceof Player player)) {
            sender.sendMessage(messages.messageFor(MessageKeys.COMMON_PLAYERS_ONLY));
            return;
        }
        UUID targetId = ctx.get("player");
        WorldGuardRegion region = ctx.<WorldGuardRegion>optional("region")
                .orElseGet(() -> WorldGuardRegionResolver.resolveAtLocation(player.getLocation()));
        if (region == null) {
            player.sendMessage(messages.messageFor(MessageKeys.ERROR_NO_REGION));
            return;
        }
        String regionId = region.region().getId();
        String targetName = partyNames.display(targetId);
        RegionRights.Owns owns = RegionRights.Owns.of(region, WorldGuardPlugin.inst().wrapPlayer(player));
        rights.may(player, region, owns, RegionRights.Tier.DISPOSE).thenAcceptAsync(may -> {
            if (!may) {
                sender.sendMessage(messages.messageFor(MessageKeys.AGENT_REMOVE_NOT_FOUND,
                        Placeholder.unparsed("player", targetName),
                        Placeholder.unparsed("region", regionId)));
                return;
            }
            remove(player, region, targetId);
        }, executorState.mainThreadExec()).exceptionally(ex -> {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            sender.sendMessage(messages.messageFor(MessageKeys.AGENT_REMOVE_ERROR,
                    Placeholder.unparsed("error", String.valueOf(cause.getMessage()))));
            return null;
        });
    }

    private void remove(@NotNull Player player, @NotNull WorldGuardRegion region, @NotNull UUID targetId) {
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        String targetName = partyNames.display(targetId);
        UUID actorId = player.getUniqueId();
        api.removeSanctionedAuctioneer(regionId, worldId, targetId, actorId).thenAccept(rows -> {
            if (rows > 0) {
                player.sendMessage(messages.messageFor(MessageKeys.AGENT_REMOVE_SUCCESS,
                        Placeholder.unparsed("player", targetName),
                        Placeholder.unparsed("region", regionId)));
                events.fireSync(new RealtyNotificationEvent(List.of(targetId),
                        MessageKeys.NOTIFICATION_AGENT_REMOVED,
                        messages.messageFor(MessageKeys.NOTIFICATION_AGENT_REMOVED,
                                Placeholder.unparsed("player", player.getName()),
                                Placeholder.unparsed("region", regionId)), region));
                events.fireSync(new AgentRemovedEvent(region, actorId, targetId));
            } else {
                player.sendMessage(messages.messageFor(MessageKeys.AGENT_REMOVE_NOT_FOUND,
                        Placeholder.unparsed("player", targetName),
                        Placeholder.unparsed("region", regionId)));
            }
        }).exceptionally(ex -> {
            player.sendMessage(messages.messageFor(MessageKeys.AGENT_REMOVE_ERROR,
                    Placeholder.unparsed("error", ex.getMessage())));
            return null;
        });
    }

}
