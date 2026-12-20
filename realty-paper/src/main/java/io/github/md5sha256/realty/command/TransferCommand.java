package io.github.md5sha256.realty.command;

import io.github.md5sha256.realty.api.ExecutorState;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyPaperApi;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.github.md5sha256.realty.api.event.TitleTransferEvent;
import io.github.md5sha256.realty.api.event.TitleTransferredEvent;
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

import java.util.UUID;

/**
 * Handles {@code /realty transfer <titleholder> [region]}.
 *
 * <p>Transfers freehold ownership to the given player and clears the listed price.
 * Equivalent to {@code /realty set titleholder} followed by clearing the price atomically.</p>
 *
 * <p>Permission: {@code realty.command.transfer} (or {@code realty.command.transfer.others}
 * to transfer regions you don't own).</p>
 */
public record TransferCommand(
        @NotNull Server server,
        @NotNull RealtyPaperApi api,
        @NotNull RegionRights rights,
        @NotNull ExecutorState executorState,
        @NotNull MessageContainer messages,
        @NotNull RealtyEventDispatch events,
        @NotNull PartyNames partyNames
) implements CustomCommandBean.Single {

    @Override
    public @NotNull Command<? extends Source> command(@NotNull Command.Builder<Source> builder) {
        return builder
                .literal("transfer")
                .permission("realty.command.transfer")
                .required("titleholder", AuthorityParser.authority(server))
                .optional("region", WorldGuardRegionResolver.worldGuardRegionResolver(WorldGuardRegionResolver.Operation.TRANSFER))
                .handler(this::execute)
                .build();
    }

    private void execute(@NotNull CommandContext<Source> ctx) {
        CommandSender sender = ctx.sender().source();
        UUID titleHolderId = ctx.get("titleholder");
        WorldGuardRegion region = ctx.<WorldGuardRegion>optional("region")
                .orElseGet(() -> sender instanceof Player player
                        ? WorldGuardRegionResolver.resolveAtLocation(player.getLocation()) : null);
        if (region == null) {
            sender.sendMessage(messages.messageFor(MessageKeys.ERROR_NO_REGION));
            return;
        }
        if (!(sender instanceof Player player) || sender.hasPermission("realty.command.transfer.others")) {
            transfer(sender, region, titleHolderId);
            return;
        }
        boolean ownsInWorldGuard = region.region().getOwners().contains(player.getUniqueId());
        rights.may(player, region, ownsInWorldGuard, RegionRights.Tier.DISPOSE).thenAcceptAsync(may -> {
            if (!may) {
                sender.sendMessage(messages.messageFor(MessageKeys.TRANSFER_NO_PERMISSION));
                return;
            }
            transfer(sender, region, titleHolderId);
        }, executorState.mainThreadExec()).exceptionally(ex -> {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            sender.sendMessage(messages.messageFor(MessageKeys.TRANSFER_ERROR,
                    Placeholder.unparsed("error", String.valueOf(cause.getMessage()))));
            return null;
        });
    }

    private void transfer(@NotNull CommandSender sender, @NotNull WorldGuardRegion region,
                          @NotNull UUID titleHolderId) {
        if (!events.fireSync(new TitleTransferEvent(region, titleHolderId))) {
            sender.sendMessage(messages.messageFor(MessageKeys.COMMON_ACTION_CANCELLED));
            return;
        }
        api.transferTitleHolder(region, Party.personal(titleHolderId)).thenAccept(result -> {
            switch (result) {
                case RealtyPaperApi.SetTitleHolderResult.Success success -> {
                        sender.sendMessage(messages.messageFor(MessageKeys.TRANSFER_SUCCESS,
                                Placeholder.unparsed("titleholder", partyNames.display(titleHolderId)),
                                Placeholder.unparsed("region", success.regionId())));
                        events.fireSync(new TitleTransferredEvent(region, Party.personal(titleHolderId),
                                success.previousTitleHolder()));
                }
                case RealtyPaperApi.SetTitleHolderResult.NoFreeholdContract noContract ->
                        sender.sendMessage(messages.messageFor(MessageKeys.TRANSFER_NO_FREEHOLD_CONTRACT,
                                Placeholder.unparsed("region", noContract.regionId())));
                case RealtyPaperApi.SetTitleHolderResult.NotAuthorized ignored ->
                        sender.sendMessage(messages.messageFor(MessageKeys.TRANSFER_NO_PERMISSION));
                case RealtyPaperApi.SetTitleHolderResult.SaleInPayment inPayment ->
                        sender.sendMessage(messages.messageFor(MessageKeys.TRANSFER_SALE_IN_PAYMENT,
                                Placeholder.unparsed("region", inPayment.regionId())));
                case RealtyPaperApi.SetTitleHolderResult.NoChange unchanged ->
                        sender.sendMessage(messages.messageFor(MessageKeys.TRANSFER_ALREADY_TITLEHOLDER,
                                Placeholder.unparsed("titleholder", partyNames.display(titleHolderId)),
                                Placeholder.unparsed("region", unchanged.regionId())));
                case RealtyPaperApi.SetTitleHolderResult.UpdateFailed updateFailed ->
                        sender.sendMessage(messages.messageFor(MessageKeys.TRANSFER_UPDATE_FAILED,
                                Placeholder.unparsed("region", updateFailed.regionId())));
                case RealtyPaperApi.SetTitleHolderResult.Error error ->
                        sender.sendMessage(messages.messageFor(MessageKeys.TRANSFER_ERROR,
                                Placeholder.unparsed("error", error.message())));
            }
        });
    }
}
