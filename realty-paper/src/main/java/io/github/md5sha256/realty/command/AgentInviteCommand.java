package io.github.md5sha256.realty.command;

import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import io.github.md5sha256.realty.api.ActorContext;
import io.github.md5sha256.realty.api.ExecutorState;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.RealtyPaperApi;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.github.md5sha256.realty.api.event.AgentInviteEvent;
import io.github.md5sha256.realty.api.event.AgentInvitedEvent;
import io.github.md5sha256.realty.api.event.RealtyNotificationEvent;
import io.github.md5sha256.realty.auth.ActorContexts;
import io.github.md5sha256.realty.auth.RegionRights;
import io.github.md5sha256.realty.command.util.AuthorityParser;
import io.github.md5sha256.realty.command.util.WorldGuardRegionResolver;
import io.github.md5sha256.realty.event.RealtyEventDispatch;
import io.github.md5sha256.realty.localisation.MessageContainer;
import io.github.md5sha256.realty.localisation.MessageKeys;
import io.github.md5sha256.realty.util.PartyNames;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.OfflinePlayer;
import org.bukkit.Server;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.incendo.cloud.Command;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.paper.util.sender.Source;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Handles {@code /realty agent invite <player> <region>}.
 *
 * <p>Invites a player as a sanctioned auctioneer for a region.
 * Only the title holder can send invites.</p>
 *
 * <p>Permission: {@code realty.command.agent.invite}.</p>
 */
public record AgentInviteCommand(@NotNull Server server,
                                  @NotNull RealtyPaperApi api,
                                  @NotNull ActorContexts actors,
                                  @NotNull RegionRights rights,
                                  @NotNull ExecutorState executorState,
                                  @NotNull MessageContainer messages,
                                  @NotNull RealtyEventDispatch events,
                                  @NotNull PartyNames partyNames) implements CustomCommandBean.Single {

    @Override
    public @NotNull Command<? extends Source> command(@NotNull Command.Builder<Source> builder) {
        return builder
                .literal("agent")
                .literal("invite")
                .permission("realty.command.agent.invite")
                .required("player", AuthorityParser.authority(server))
                .optional("region", WorldGuardRegionResolver.worldGuardRegionResolver(WorldGuardRegionResolver.Operation.TITLE))
                .handler(this::execute)
                .build();
    }

    private void execute(@NotNull CommandContext<Source> ctx) {
        CommandSender sender = ctx.sender().source();
        if (!(sender instanceof Player player)) {
            sender.sendMessage(messages.messageFor(MessageKeys.COMMON_PLAYERS_ONLY));
            return;
        }
        UUID inviteeId = ctx.get("player");
        WorldGuardRegion region = ctx.<WorldGuardRegion>optional("region")
                .orElseGet(() -> WorldGuardRegionResolver.resolveAtLocation(player.getLocation()));
        if (region == null) {
            player.sendMessage(messages.messageFor(MessageKeys.ERROR_NO_REGION));
            return;
        }
        String regionId = region.region().getId();
        RegionRights.Owns owns = RegionRights.Owns.of(region, WorldGuardPlugin.inst().wrapPlayer(player));
        Player onlineInvitee = server.getPlayer(inviteeId);
        OfflinePlayer invitee = onlineInvitee != null ? onlineInvitee : server.getOfflinePlayer(inviteeId);
        CompletableFuture.supplyAsync(() -> {
            RegionRights.Decision inviter = rights.decide(player, false, region, owns, RegionRights.Tier.DISPOSE);
            return new Checked(inviter, inviter.may() ? actors.forRegion(invitee, false, region) : null);
        }, executorState.dbExec()).thenAcceptAsync(checked -> {
            if (!checked.inviter().may()) {
                sender.sendMessage(messages.messageFor(MessageKeys.AGENT_INVITE_NOT_TITLEHOLDER,
                        Placeholder.unparsed("region", regionId)));
                return;
            }
            invite(player, region, inviteeId, checked.inviter().actor(), checked.invitee());
        }, executorState.mainThreadExec()).exceptionally(ex -> {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            sender.sendMessage(messages.messageFor(MessageKeys.AGENT_INVITE_ERROR,
                    Placeholder.unparsed("error", String.valueOf(cause.getMessage()))));
            return null;
        });
    }

    /** @param invitee {@code null} when the inviter was refused */
    private record Checked(@NotNull RegionRights.Decision inviter, @Nullable ActorContext invitee) {}

    private void invite(@NotNull Player player, @NotNull WorldGuardRegion region, @NotNull UUID inviteeId,
                        @NotNull ActorContext inviter, @NotNull ActorContext invited) {
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        String inviteeName = partyNames.display(inviteeId);
        if (!events.fireSync(new AgentInviteEvent(region, player.getUniqueId(), inviteeId))) {
            player.sendMessage(messages.messageFor(MessageKeys.COMMON_ACTION_CANCELLED));
            return;
        }
        // An offline invitee's permissions, and possibly their groups, are unknown; accepting checks again.
        Player onlineInvitee = server.getPlayer(inviteeId);
        boolean bypassConflict = onlineInvitee != null
                && onlineInvitee.hasPermission("realty.bypass.conflict-of-interest");
        api.inviteAgent(regionId, worldId, inviter, invited, bypassConflict).thenAccept(result -> {
            switch (result) {
                case RealtyBackend.InviteAgentResult.Success() -> {
                    player.sendMessage(messages.messageFor(MessageKeys.AGENT_INVITE_SUCCESS,
                            Placeholder.unparsed("player", inviteeName),
                            Placeholder.unparsed("region", regionId)));
                    events.fireSync(new RealtyNotificationEvent(List.of(inviteeId),
                            MessageKeys.NOTIFICATION_AGENT_INVITED,
                            messages.messageFor(MessageKeys.NOTIFICATION_AGENT_INVITED,
                                    Placeholder.unparsed("player", player.getName()),
                                    Placeholder.unparsed("region", regionId)), region));
                    events.fireSync(new AgentInvitedEvent(region, player.getUniqueId(), inviteeId));
                }
                case RealtyBackend.InviteAgentResult.NoFreeholdContract() ->
                        player.sendMessage(messages.messageFor(MessageKeys.AGENT_INVITE_NO_FREEHOLD,
                                Placeholder.unparsed("region", regionId)));
                case RealtyBackend.InviteAgentResult.IsTitleHolder() ->
                        player.sendMessage(messages.messageFor(MessageKeys.AGENT_INVITE_IS_TITLEHOLDER,
                                Placeholder.unparsed("player", inviteeName),
                                Placeholder.unparsed("region", regionId)));
                case RealtyBackend.InviteAgentResult.IsAuthority() ->
                        player.sendMessage(messages.messageFor(MessageKeys.AGENT_INVITE_IS_AUTHORITY,
                                Placeholder.unparsed("player", inviteeName),
                                Placeholder.unparsed("region", regionId)));
                case RealtyBackend.InviteAgentResult.AlreadyAgent() ->
                        player.sendMessage(messages.messageFor(MessageKeys.AGENT_INVITE_ALREADY_AGENT,
                                Placeholder.unparsed("player", inviteeName),
                                Placeholder.unparsed("region", regionId)));
                case RealtyBackend.InviteAgentResult.AlreadyInvited() ->
                        player.sendMessage(messages.messageFor(MessageKeys.AGENT_INVITE_ALREADY_INVITED,
                                Placeholder.unparsed("player", inviteeName),
                                Placeholder.unparsed("region", regionId)));
                case RealtyBackend.InviteAgentResult.NotTitleHolder() ->
                        player.sendMessage(messages.messageFor(MessageKeys.AGENT_INVITE_NOT_TITLEHOLDER,
                                Placeholder.unparsed("region", regionId)));
            }
        }).exceptionally(ex -> {
            player.sendMessage(messages.messageFor(MessageKeys.AGENT_INVITE_ERROR,
                    Placeholder.unparsed("error", ex.getMessage())));
            return null;
        });
    }

}
