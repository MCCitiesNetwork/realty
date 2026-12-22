package io.github.md5sha256.realty.command;

import io.github.md5sha256.realty.api.ExecutorState;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.RealtyPaperApi;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.github.md5sha256.realty.api.event.AgentInviteAcceptedEvent;
import io.github.md5sha256.realty.api.event.RealtyNotificationEvent;
import io.github.md5sha256.realty.auth.ActorContexts;
import io.github.md5sha256.realty.command.util.WorldGuardRegionResolver;
import io.github.md5sha256.realty.event.RealtyEventDispatch;
import io.github.md5sha256.realty.localisation.MessageContainer;
import io.github.md5sha256.realty.localisation.MessageKeys;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.incendo.cloud.Command;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.paper.util.sender.Source;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Handles {@code /realty agent invite accept <region>}.
 *
 * <p>Accepts a pending agent invite, adding the player as a sanctioned auctioneer.</p>
 *
 * <p>Permission: {@code realty.command.agent.invite.accept}.</p>
 */
public record AgentInviteAcceptCommand(@NotNull RealtyPaperApi api,
                                        @NotNull ActorContexts actors,
                                        @NotNull ExecutorState executorState,
                                        @NotNull MessageContainer messages,
                                        @NotNull RealtyEventDispatch events) implements CustomCommandBean.Single {

    @Override
    public @NotNull Command<? extends Source> command(@NotNull Command.Builder<Source> builder) {
        return builder
                .literal("agent")
                .literal("invite")
                .literal("accept")
                .permission("realty.command.agent.invite.accept")
                .optional("region", WorldGuardRegionResolver.worldGuardRegionResolver())
                .handler(this::execute)
                .build();
    }

    private void execute(@NotNull CommandContext<Source> ctx) {
        CommandSender sender = ctx.sender().source();
        if (!(sender instanceof Player player)) {
            sender.sendMessage(messages.messageFor(MessageKeys.COMMON_PLAYERS_ONLY));
            return;
        }
        WorldGuardRegion region = ctx.<WorldGuardRegion>optional("region")
                .orElseGet(() -> WorldGuardRegionResolver.resolveAtLocation(player.getLocation()));
        if (region == null) {
            player.sendMessage(messages.messageFor(MessageKeys.ERROR_NO_REGION));
            return;
        }
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        UUID inviteeId = player.getUniqueId();
        boolean bypassConflict = player.hasPermission("realty.bypass.conflict-of-interest");
        CompletableFuture.supplyAsync(() -> actors.forRegion(player, false, region), executorState.dbExec())
                .thenComposeAsync(invitee -> api.acceptAgentInvite(regionId, worldId, invitee, bypassConflict),
                        executorState.mainThreadExec())
                .thenAccept(result -> {
            switch (result) {
                case RealtyBackend.AcceptAgentInviteResult.Success(UUID inviterId) -> {
                    sender.sendMessage(messages.messageFor(MessageKeys.AGENT_INVITE_ACCEPT_SUCCESS,
                            Placeholder.unparsed("region", regionId)));
                    events.fireSync(new RealtyNotificationEvent(List.of(inviterId),
                            MessageKeys.NOTIFICATION_AGENT_INVITE_ACCEPTED,
                            messages.messageFor(MessageKeys.NOTIFICATION_AGENT_INVITE_ACCEPTED,
                                    Placeholder.unparsed("player", player.getName()),
                                    Placeholder.unparsed("region", regionId)), region));
                    events.fireSync(new AgentInviteAcceptedEvent(region, inviteeId));
                }
                case RealtyBackend.AcceptAgentInviteResult.NotFound() ->
                        sender.sendMessage(messages.messageFor(MessageKeys.AGENT_INVITE_ACCEPT_NOT_FOUND,
                                Placeholder.unparsed("region", regionId)));
                case RealtyBackend.AcceptAgentInviteResult.AlreadyAgent() ->
                        sender.sendMessage(messages.messageFor(MessageKeys.AGENT_INVITE_ACCEPT_ALREADY_AGENT,
                                Placeholder.unparsed("region", regionId)));
                case RealtyBackend.AcceptAgentInviteResult.IsTitleHolder() ->
                        sender.sendMessage(messages.messageFor(MessageKeys.AGENT_INVITE_ACCEPT_IS_TITLEHOLDER,
                                Placeholder.unparsed("region", regionId)));
                case RealtyBackend.AcceptAgentInviteResult.IsAuthority() ->
                        sender.sendMessage(messages.messageFor(MessageKeys.AGENT_INVITE_ACCEPT_IS_AUTHORITY,
                                Placeholder.unparsed("region", regionId)));
            }
        }).exceptionally(ex -> {
            sender.sendMessage(messages.messageFor(MessageKeys.AGENT_INVITE_ACCEPT_ERROR,
                    Placeholder.unparsed("error", ex.getMessage())));
            return null;
        });
    }
}
