package io.github.md5sha256.realty.command;

import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import io.github.md5sha256.realty.api.ExecutorState;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.RealtyPaperApi;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.github.md5sha256.realty.api.event.AgentInviteWithdrawnEvent;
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
 * Handles {@code /realty agent invite withdraw <player> <region>}.
 *
 * <p>Withdraws a pending agent invite that was previously sent to a player.</p>
 *
 * <p>Permission: {@code realty.command.agent.invite.withdraw}.</p>
 */
public record AgentInviteWithdrawCommand(@NotNull Server server,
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
                .literal("invite")
                .literal("withdraw")
                .permission("realty.command.agent.invite.withdraw")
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
        UUID inviteeId = ctx.get("player");
        WorldGuardRegion region = ctx.<WorldGuardRegion>optional("region")
                .orElseGet(() -> WorldGuardRegionResolver.resolveAtLocation(player.getLocation()));
        if (region == null) {
            player.sendMessage(messages.messageFor(MessageKeys.ERROR_NO_REGION));
            return;
        }
        String regionId = region.region().getId();
        String inviteeName = partyNames.display(inviteeId);
        RegionRights.Owns owns = RegionRights.Owns.of(region, WorldGuardPlugin.inst().wrapPlayer(player));
        rights.may(player, region, owns, RegionRights.Tier.DISPOSE).thenAcceptAsync(may -> {
            if (!may) {
                sender.sendMessage(messages.messageFor(MessageKeys.AGENT_INVITE_WITHDRAW_NOT_FOUND,
                        Placeholder.unparsed("player", inviteeName),
                        Placeholder.unparsed("region", regionId)));
                return;
            }
            withdraw(player, region, inviteeId);
        }, executorState.mainThreadExec()).exceptionally(ex -> {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            sender.sendMessage(messages.messageFor(MessageKeys.AGENT_INVITE_WITHDRAW_ERROR,
                    Placeholder.unparsed("error", String.valueOf(cause.getMessage()))));
            return null;
        });
    }

    private void withdraw(@NotNull Player player, @NotNull WorldGuardRegion region, @NotNull UUID inviteeId) {
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        String inviteeName = partyNames.display(inviteeId);
        api.withdrawAgentInvite(regionId, worldId, inviteeId).thenAccept(result -> {
            switch (result) {
                case RealtyBackend.WithdrawAgentInviteResult.Success() -> {
                    player.sendMessage(messages.messageFor(MessageKeys.AGENT_INVITE_WITHDRAW_SUCCESS,
                            Placeholder.unparsed("player", inviteeName),
                            Placeholder.unparsed("region", regionId)));
                    events.fireSync(new RealtyNotificationEvent(List.of(inviteeId),
                            MessageKeys.NOTIFICATION_AGENT_INVITE_WITHDRAWN,
                            messages.messageFor(MessageKeys.NOTIFICATION_AGENT_INVITE_WITHDRAWN,
                                    Placeholder.unparsed("player", partyNames.display(player.getUniqueId())),
                                    Placeholder.unparsed("region", regionId)), region));
                    events.fireSync(new AgentInviteWithdrawnEvent(region, player.getUniqueId(), inviteeId));
                }
                case RealtyBackend.WithdrawAgentInviteResult.NotFound() ->
                        player.sendMessage(messages.messageFor(MessageKeys.AGENT_INVITE_WITHDRAW_NOT_FOUND,
                                Placeholder.unparsed("player", inviteeName),
                                Placeholder.unparsed("region", regionId)));
            }
        }).exceptionally(ex -> {
            player.sendMessage(messages.messageFor(MessageKeys.AGENT_INVITE_WITHDRAW_ERROR,
                    Placeholder.unparsed("error", ex.getMessage())));
            return null;
        });
    }

}
