package io.github.md5sha256.realty.command;

import com.minecraftcitiesnetwork.pluginInfrastructure.util.DateFormatter;
import io.github.md5sha256.realty.api.ActorContext;
import io.github.md5sha256.realty.api.CurrencyFormatter;
import io.github.md5sha256.realty.api.DurationFormatter;
import io.github.md5sha256.realty.api.ExecutorState;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.RealtyPaperApi;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.github.md5sha256.realty.auth.ActorContexts;
import io.github.md5sha256.realty.command.util.BuyingParty;
import io.github.md5sha256.realty.command.util.Deadlines;
import io.github.md5sha256.realty.command.util.DurationParser;
import io.github.md5sha256.realty.command.util.FeePreview;
import io.github.md5sha256.realty.command.util.ParseBounds;
import io.github.md5sha256.realty.command.util.RegionOrFlagParser;
import io.github.md5sha256.realty.command.util.WorldGuardRegionResolver;
import io.github.md5sha256.realty.database.entity.FreeholdContractAuctionEntity;
import io.github.md5sha256.realty.database.entity.FreeholdContractBid;
import io.github.md5sha256.realty.localisation.MessageContainer;
import io.github.md5sha256.realty.localisation.MessageKeys;
import io.github.md5sha256.realty.settings.Settings;
import io.github.md5sha256.realty.util.PartyNames;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.incendo.cloud.Command;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.paper.util.sender.Source;
import org.incendo.cloud.parser.standard.DoubleParser;
import org.jetbrains.annotations.NotNull;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Groups all auction-related subcommands under {@code /realty auction}.
 *
 * <ul>
 *   <li>{@code /realty auction <bidDuration> <paymentDuration> <minBid> <minBidStep> <region>} — create</li>
 *   <li>{@code /realty auction cancel [region]}</li>
 *   <li>{@code /realty auction bid <amount> [region] [--as <party>]}</li>
 *   <li>{@code /realty auction paybid <amount> [region] [--as <party>]}</li>
 * </ul>
 */
public record AuctionCommandGroup(
        @NotNull RealtyPaperApi api,
        @NotNull ActorContexts actors,
        @NotNull BuyingParty buying,
        @NotNull ExecutorState executorState,
        @NotNull AtomicReference<Settings> settings,
        @NotNull MessageContainer messages,
        @NotNull PartyNames partyNames
) implements CustomCommandBean {

    @Override
    public @NotNull List<Command<? extends Source>> commands(@NotNull Command.Builder<Source> builder) {
        var base = builder.literal("auction");
        return List.of(
                base.literal("info")
                        .permission("realty.command.auction.info")
                        .optional("region", WorldGuardRegionResolver.worldGuardRegionResolver())
                        .handler(this::executeInfo)
                        .build(),
                base.permission("realty.command.auction")
                        .required("bidDuration", DurationParser.duration())
                        .required("paymentDuration", DurationParser.duration())
                        .required("minBid", DoubleParser.doubleParser(ParseBounds.MIN_STRICTLY_POSITIVE,
                                Double.MAX_VALUE))
                        .required("minBidStep", DoubleParser.doubleParser(ParseBounds.MIN_STRICTLY_POSITIVE,
                                Double.MAX_VALUE))
                        .optional("region", WorldGuardRegionResolver.worldGuardRegionResolver())
                        .handler(this::executeCreate)
                        .build(),
                base.literal("cancel")
                        .permission("realty.command.auction.cancel")
                        .optional("region", WorldGuardRegionResolver.worldGuardRegionResolver())
                        .handler(this::executeCancel)
                        .build(),
                base.literal("bid")
                        .permission("realty.command.auction.bid")
                        .required("bid", DoubleParser.doubleParser(ParseBounds.MIN_STRICTLY_POSITIVE,
                                Double.MAX_VALUE))
                        .optional("region", RegionOrFlagParser.regionOrFlag())
                        .flag(buying.flag())
                        .handler(this::executeBid)
                        .build(),
                base.literal("paybid")
                        .permission("realty.command.auction.paybid")
                        .required("amount", DoubleParser.doubleParser(0, Double.MAX_VALUE))
                        .optional("region", RegionOrFlagParser.regionOrFlag())
                        .flag(buying.flag())
                        .handler(this::executePayBid)
                        .build()
        );
    }

    // ── /realty auction info [region] ──

    private void executeInfo(@NotNull CommandContext<Source> ctx) {
        CommandSender sender = ctx.sender().source();
        WorldGuardRegion region = ctx.<WorldGuardRegion>optional("region")
                .orElseGet(() -> sender instanceof Player player
                        ? WorldGuardRegionResolver.resolveAtLocation(player.getLocation()) : null);
        if (region == null) {
            sender.sendMessage(messages.messageFor(MessageKeys.ERROR_NO_REGION));
            return;
        }
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();

        api.getRegionInfo(regionId, worldId).thenAccept(regionInfo -> {
            try {
                FreeholdContractAuctionEntity auction = regionInfo.auction();
                if (auction == null) {
                    sender.sendMessage(messages.messageFor(MessageKeys.AUCTION_INFO_NO_AUCTION,
                            Placeholder.unparsed("region", regionId)));
                    return;
                }
                TextComponent.Builder textBuilder = Component.text();
                textBuilder.append(messages.messageFor(MessageKeys.AUCTION_INFO_HEADER,
                        Placeholder.unparsed("region", regionId)));
                FreeholdContractBid highestBid = regionInfo.highestBid();
                String highestBidAmount = highestBid != null ? CurrencyFormatter.format(highestBid.bidAmount()) : "N/A";
                String highestBidPlayer = highestBid != null ? partyNames.display(highestBid.bidder()) : "N/A";
                LocalDateTime lastActivity = highestBid != null ? highestBid.bidTime() : auction.startDate();
                LocalDateTime biddingEndDate = lastActivity.plusSeconds(auction.biddingDurationSeconds());

                textBuilder.appendNewline()
                        .append(messages.messageFor(MessageKeys.AUCTION_INFO_DETAILS,
                                Placeholder.unparsed("auctioneer", partyNames.display(auction.auctioneerId())),
                                Placeholder.unparsed("start_date", DateFormatter.format(settings.get().dateFormat(), auction.startDate())),
                                Placeholder.unparsed("duration",
                                        DurationFormatter.format(Duration.ofSeconds(auction.biddingDurationSeconds()))),
                                Placeholder.unparsed("bidding_end_date", DateFormatter.format(settings.get().dateFormat(), biddingEndDate)),
                                Placeholder.unparsed("deadline", DateFormatter.format(settings.get().dateFormat(), auction.paymentDeadline())),
                                Placeholder.unparsed("min_bid", CurrencyFormatter.format(auction.minBid())),
                                Placeholder.unparsed("min_step", CurrencyFormatter.format(auction.minStep())),
                                Placeholder.unparsed("highest_bid_amount", highestBidAmount),
                                Placeholder.unparsed("highest_bid_player", highestBidPlayer)));
                sender.sendMessage(textBuilder.build());
            } catch (Exception ex) {
                sender.sendMessage(messages.messageFor(MessageKeys.AUCTION_INFO_ERROR,
                        Placeholder.unparsed("error", ex.getMessage())));
            }
        });
    }

    // ── /realty auction <bidDuration> <paymentDuration> <minBid> <minBidStep> <region> ──

    private void executeCreate(@NotNull CommandContext<Source> ctx) {
        CommandSender sender = ctx.sender().source();
        if (!(sender instanceof Player player)) {
            sender.sendMessage(messages.messageFor(MessageKeys.COMMON_PLAYERS_ONLY));
            return;
        }
        Duration bidDuration = ctx.get("bidDuration");
        Duration paymentDuration = ctx.get("paymentDuration");
        double minBid = ctx.get("minBid");
        double minBidStep = ctx.get("minBidStep");
        WorldGuardRegion region = ctx.<WorldGuardRegion>optional("region")
                .orElseGet(() -> WorldGuardRegionResolver.resolveAtLocation(player.getLocation()));
        if (region == null) {
            sender.sendMessage(messages.messageFor(MessageKeys.ERROR_NO_REGION));
            return;
        }
        String regionId = region.region().getId();
        CompletableFuture.supplyAsync(() -> actors.forRegion(player, false, region), executorState.dbExec())
                .thenComposeAsync(actor -> api.createAuction(
                        regionId,
                        region.world().getUID(),
                        actor,
                        bidDuration.toSeconds(),
                        paymentDuration.toSeconds(),
                        minBid,
                        minBidStep
                ), executorState.mainThreadExec())
                .thenAccept(result -> {
            switch (result) {
                case RealtyBackend.CreateAuctionResult.Success ignored ->
                        sender.sendMessage(messages.messageFor(MessageKeys.AUCTION_SUCCESS,
                                Placeholder.unparsed("region", regionId)));
                case RealtyBackend.CreateAuctionResult.Cancelled ignored ->
                        sender.sendMessage(messages.messageFor(MessageKeys.COMMON_ACTION_CANCELLED));
                case RealtyBackend.CreateAuctionResult.NotSanctioned ignored ->
                        sender.sendMessage(messages.messageFor(MessageKeys.AUCTION_NOT_SANCTIONED,
                                Placeholder.unparsed("region", regionId)));
                case RealtyBackend.CreateAuctionResult.NoFreeholdContract ignored ->
                        sender.sendMessage(messages.messageFor(MessageKeys.AUCTION_NO_FREEHOLD_CONTRACT,
                                Placeholder.unparsed("region", regionId)));
                case RealtyBackend.CreateAuctionResult.OffersExist ignored ->
                        sender.sendMessage(messages.messageFor(MessageKeys.AUCTION_OFFERS_EXIST,
                                Placeholder.unparsed("region", regionId)));
            }
        }).exceptionally(ex -> {
            sender.sendMessage(messages.messageFor(MessageKeys.AUCTION_ERROR,
                    Placeholder.unparsed("error", ex.getMessage())));
            return null;
        });
    }

    // ── /realty auction cancel [region] ──

    private void executeCancel(@NotNull CommandContext<Source> ctx) {
        CommandSender sender = ctx.sender().source();
        WorldGuardRegion region = ctx.<WorldGuardRegion>optional("region")
                .orElseGet(() -> sender instanceof Player player
                        ? WorldGuardRegionResolver.resolveAtLocation(player.getLocation()) : null);
        if (region == null) {
            sender.sendMessage(messages.messageFor(MessageKeys.ERROR_NO_REGION));
            return;
        }
        String regionId = region.region().getId();
        CompletableFuture<ActorContext> canceller;
        if (sender instanceof Player player) {
            boolean bypass = player.hasPermission("realty.command.auction.cancel.others");
            canceller = CompletableFuture.supplyAsync(() -> actors.forRegion(player, bypass, region),
                    executorState.dbExec());
        } else {
            canceller = CompletableFuture.completedFuture(ActorContext.console());
        }
        canceller.thenComposeAsync(actor -> api.cancelAuction(regionId, region.world().getUID(), actor),
                executorState.mainThreadExec()).thenAccept(result -> {
            if (result.notAuthorized()) {
                sender.sendMessage(messages.messageFor(MessageKeys.CANCEL_AUCTION_NO_PERMISSION,
                        Placeholder.unparsed("region", regionId)));
                return;
            }
            if (result.deleted() == 0) {
                sender.sendMessage(messages.messageFor(MessageKeys.CANCEL_AUCTION_NO_AUCTION));
                return;
            }
            sender.sendMessage(messages.messageFor(MessageKeys.CANCEL_AUCTION_SUCCESS,
                    Placeholder.unparsed("region", regionId)));
        }).exceptionally(ex -> {
            sender.sendMessage(messages.messageFor(MessageKeys.CANCEL_AUCTION_ERROR,
                    Placeholder.unparsed("error", ex.getMessage())));
            return null;
        });
    }

    // ── /realty auction bid <amount> [region] [--as <party>] ──

    private void executeBid(@NotNull CommandContext<Source> ctx) {
        if (!(ctx.sender().source() instanceof Player sender)) {
            ctx.sender().source().sendMessage(messages.messageFor(MessageKeys.COMMON_PLAYERS_ONLY));
            return;
        }
        double bidAmount = ctx.<Double>get("bid");
        WorldGuardRegion region = RegionOrFlagParser.regionOrHere(ctx, sender);
        if (region == null) {
            sender.sendMessage(messages.messageFor(MessageKeys.ERROR_NO_REGION));
            return;
        }
        buying.resolve(sender, BuyingParty.typed(ctx), region, bidder -> bid(sender, region, bidder, bidAmount));
    }

    private void bid(@NotNull Player sender, @NotNull WorldGuardRegion region, @NotNull BuyingParty.Chosen bidder,
                     double bidAmount) {
        String regionId = region.region().getId();
        boolean bypassConflict = sender.hasPermission("realty.bypass.conflict-of-interest");
        api.performBid(regionId, region.world().getUID(), bidder.actor(), bidder.party(), bidAmount, bypassConflict)
                .thenAccept(result -> {
                    switch (result) {
                        case RealtyBackend.BidResult.Success ignored -> {
                            Component placed = messages.messageFor(MessageKeys.BID_SUCCESS,
                                    Placeholder.unparsed("amount", CurrencyFormatter.format(bidAmount)),
                                    Placeholder.unparsed("region", regionId));
                            // The bid stands either way; a failed preview only leaves out the breakdown.
                            FeePreview.of(api, region, bidder.party(), bidAmount)
                                    .thenAccept(preview -> sender.sendMessage(preview.appendTo(placed,
                                            MessageKeys.FEES_BREAKDOWN_HEADER_BID, messages, partyNames)))
                                    .exceptionally(ex -> {
                                        sender.sendMessage(placed);
                                        return null;
                                    });
                        }
                        case RealtyBackend.BidResult.NotAuthorizedToSpend ignored ->
                                sender.sendMessage(buying.notAllowed(bidder.party()));
                        case RealtyBackend.BidResult.Cancelled ignored ->
                                sender.sendMessage(messages.messageFor(MessageKeys.COMMON_ACTION_CANCELLED));
                        case RealtyBackend.BidResult.NoAuction ignored ->
                                sender.sendMessage(messages.messageFor(MessageKeys.BID_NO_AUCTION));
                        case RealtyBackend.BidResult.IsOwner ignored ->
                                sender.sendMessage(messages.messageFor(MessageKeys.BID_IS_OWNER,
                                        Placeholder.unparsed("region", region.region().getId())));
                        case RealtyBackend.BidResult.BidTooLowMinimum r ->
                                sender.sendMessage(messages.messageFor(MessageKeys.BID_TOO_LOW_MINIMUM,
                                        Placeholder.unparsed("amount", CurrencyFormatter.format(r.minBid()))));
                        case RealtyBackend.BidResult.BidTooLowCurrent r ->
                                sender.sendMessage(messages.messageFor(MessageKeys.BID_TOO_LOW_CURRENT,
                                        Placeholder.unparsed("amount", CurrencyFormatter.format(r.currentHighest()))));
                        case RealtyBackend.BidResult.AlreadyHighestBidder ignored ->
                                sender.sendMessage(messages.messageFor(MessageKeys.BID_ALREADY_HIGHEST));
                        case RealtyBackend.BidResult.BiddingClosed ignored ->
                                sender.sendMessage(messages.messageFor(MessageKeys.BID_BIDDING_CLOSED));
                    }
                }).exceptionally(ex -> {
                    sender.sendMessage(messages.messageFor(MessageKeys.BID_ERROR,
                            Placeholder.unparsed("error", ex.getMessage())));
                    return null;
                });
    }

    // ── /realty auction paybid <amount> [region] [--as <party>] ──

    private void executePayBid(@NotNull CommandContext<Source> ctx) {
        if (!(ctx.sender().source() instanceof Player sender)) {
            ctx.sender().source().sendMessage(messages.messageFor(MessageKeys.COMMON_PLAYERS_ONLY));
            return;
        }
        double amount = ctx.get("amount");
        WorldGuardRegion region = RegionOrFlagParser.regionOrHere(ctx, sender);
        if (region == null) {
            sender.sendMessage(messages.messageFor(MessageKeys.ERROR_NO_REGION));
            return;
        }
        buying.resolve(sender, BuyingParty.typed(ctx), region, payer -> payBid(sender, region, payer, amount));
    }

    private void payBid(@NotNull Player sender, @NotNull WorldGuardRegion region, @NotNull BuyingParty.Chosen payer,
                        double amount) {
        api.payBid(region, payer.actor(), payer.party(), amount).thenAccept(result -> {
            switch (result) {
                case RealtyPaperApi.PayBidResult.Success success ->
                        paymentDeadline(region).thenAccept(deadline ->
                                sender.sendMessage(messages.messageFor(MessageKeys.PAY_BID_SUCCESS,
                                        Placeholder.unparsed("amount", CurrencyFormatter.format(success.amount())),
                                        Placeholder.unparsed("region", success.regionId()),
                                        Placeholder.unparsed("total", CurrencyFormatter.format(success.newTotal())),
                                        // What is owed in all: the price plus the buyer's fees.
                                        Placeholder.unparsed("due", CurrencyFormatter.format(
                                                success.newTotal() + success.remaining())),
                                        Placeholder.unparsed("remaining", CurrencyFormatter.format(success.remaining())),
                                        deadline)));
                case RealtyPaperApi.PayBidResult.FullyPaid fullyPaid ->
                        sender.sendMessage(messages.messageFor(MessageKeys.PAY_BID_TRANSFER_SUCCESS,
                                Placeholder.unparsed("region", fullyPaid.regionId())));
                case RealtyPaperApi.PayBidResult.FinalizePending pending ->
                        sender.sendMessage(messages.messageFor(pending.paidToSeller()
                                        ? MessageKeys.PAY_FINALIZE_PENDING_PAID_TO_SELLER
                                        : MessageKeys.PAY_FINALIZE_PENDING,
                                Placeholder.unparsed("region", pending.regionId())));
                case RealtyPaperApi.PayBidResult.NotAuthorizedToSpend refused ->
                        sender.sendMessage(buying.notAllowed(refused.party()));
                case RealtyPaperApi.PayBidResult.InvalidAmount ignored ->
                        sender.sendMessage(messages.messageFor(MessageKeys.PAY_INVALID_AMOUNT));
                case RealtyPaperApi.PayBidResult.NoPaymentRecord noPayment ->
                        buying.replyNoBidToPay(sender, payer, region, messages.messageFor(
                                MessageKeys.PAY_BID_NO_PAYMENT_RECORD,
                                Placeholder.unparsed("region", noPayment.regionId())));
                case RealtyPaperApi.PayBidResult.PaymentExpired expired ->
                        sender.sendMessage(messages.messageFor(MessageKeys.PAY_BID_PAYMENT_EXPIRED,
                                Placeholder.unparsed("region", expired.regionId())));
                case RealtyPaperApi.PayBidResult.ExceedsAmountOwed exceeds ->
                        sender.sendMessage(messages.messageFor(MessageKeys.PAY_BID_EXCEEDS_OWED,
                                Placeholder.unparsed("amount", CurrencyFormatter.format(exceeds.amount())),
                                Placeholder.unparsed("owed", CurrencyFormatter.format(exceeds.amountOwed())),
                                Placeholder.unparsed("region", exceeds.regionId())));
                case RealtyPaperApi.PayBidResult.InsufficientFunds insufficient ->
                        sender.sendMessage(messages.messageFor(MessageKeys.PAY_BID_INSUFFICIENT_FUNDS,
                                Placeholder.unparsed("balance", CurrencyFormatter.format(insufficient.balance()))));
                case RealtyPaperApi.PayBidResult.HoldingPaused paused ->
                        sender.sendMessage(messages.messageFor(MessageKeys.PAY_HOLDING_PAUSED,
                                Placeholder.unparsed("region", paused.regionId())));
                case RealtyPaperApi.PayBidResult.PaymentFailed failed ->
                        sender.sendMessage(messages.messageFor(MessageKeys.PAY_BID_PAYMENT_FAILED,
                                Placeholder.unparsed("error", failed.error())));
                case RealtyPaperApi.PayBidResult.TransferFailed ignored ->
                        sender.sendMessage(messages.messageFor(MessageKeys.PAY_BID_TRANSFER_FAILED));
                case RealtyPaperApi.PayBidResult.Error error ->
                        sender.sendMessage(messages.messageFor(MessageKeys.PAY_BID_ERROR,
                                Placeholder.unparsed("error", error.message())));
            }
        });
    }

    /**
     * The {@code <deadline>} of the winner's payment on {@code region}, in the configured date
     * format, as an offer's is; {@code pay.deadline-unknown} when it cannot be found. It is the
     * payment's deadline, which a handover to a runner-up moves.
     */
    private @NotNull CompletableFuture<TagResolver> paymentDeadline(@NotNull WorldGuardRegion region) {
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        return api.listActiveAuctions().thenApply(auctions -> auctions.stream()
                        .filter(a -> a.regionId().equalsIgnoreCase(regionId) && a.worldId().equals(worldId))
                        .map(RealtyBackend.ActiveAuction::paymentDeadline)
                        .filter(Objects::nonNull)
                        .findFirst()
                        .orElse(null))
                .exceptionally(ex -> null)
                .thenApply(deadline -> Deadlines.placeholder(messages, settings.get().dateFormat(), deadline));
    }

}
