package io.github.md5sha256.realty.command;

import io.github.md5sha256.realty.api.CurrencyFormatter;
import io.github.md5sha256.realty.api.DateTimeFormatters;
import io.github.md5sha256.realty.api.ExecutorState;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.RealtyPaperApi;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.github.md5sha256.realty.auth.ActorContexts;
import io.github.md5sha256.realty.command.util.BuyingParty;
import io.github.md5sha256.realty.command.util.Deadlines;
import io.github.md5sha256.realty.command.util.FeePreview;
import io.github.md5sha256.realty.command.util.ParseBounds;
import io.github.md5sha256.realty.command.util.PartyArguments;
import io.github.md5sha256.realty.command.util.PartyNameParser;
import io.github.md5sha256.realty.command.util.RegionOrFlagParser;
import io.github.md5sha256.realty.command.util.WorldGuardRegionResolver;
import io.github.md5sha256.realty.database.entity.InboundOfferView;
import io.github.md5sha256.realty.database.entity.OutboundOfferView;
import io.github.md5sha256.realty.localisation.MessageContainer;
import io.github.md5sha256.realty.localisation.MessageKeys;
import io.github.md5sha256.realty.party.PartyResolver;
import io.github.md5sha256.realty.party.PartyType;
import io.github.md5sha256.realty.settings.Settings;
import io.github.md5sha256.realty.util.PartyNames;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.incendo.cloud.Command;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.context.CommandInput;
import org.incendo.cloud.paper.util.sender.Source;
import org.incendo.cloud.parser.standard.BooleanParser;
import org.incendo.cloud.parser.standard.DoubleParser;
import org.incendo.cloud.suggestion.Suggestion;
import org.incendo.cloud.suggestion.SuggestionProvider;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Groups all offer-related subcommands under {@code /realty offer}.
 *
 * <ul>
 *   <li>{@code /realty offer send <price> [region] [--as <party>]}</li>
 *   <li>{@code /realty offer inbox}</li>
 *   <li>{@code /realty offer outbox}</li>
 *   <li>{@code /realty offer accept <party> [region]}</li>
 *   <li>{@code /realty offer pay <amount> [region] [--as <party>]}</li>
 *   <li>{@code /realty offer withdraw [region] [--as <party>]}</li>
 * </ul>
 */
public record OfferCommandGroup(
        @NotNull Server server,
        @NotNull RealtyPaperApi api,
        @NotNull ActorContexts actors,
        @NotNull PartyResolver resolver,
        @NotNull BuyingParty buying,
        @NotNull ExecutorState executorState,
        @NotNull MessageContainer messages,
        @NotNull PartyNames partyNames,
        @NotNull AtomicReference<Settings> settings
) implements CustomCommandBean {

    @Override
    public @NotNull List<Command<? extends Source>> commands(@NotNull Command.Builder<Source> builder) {
        var base = builder.literal("offer");
        return List.of(
                base.literal("send")
                        .permission("realty.command.offer.send")
                        .required("price", DoubleParser.doubleParser(ParseBounds.MIN_STRICTLY_POSITIVE,
                                Double.MAX_VALUE))
                        .optional("region", RegionOrFlagParser.regionOrFlag())
                        .flag(buying.flag())
                        .handler(this::executeSend)
                        .build(),
                base.literal("inbox")
                        .permission("realty.command.offer.inbox")
                        .handler(this::executeInbox)
                        .build(),
                base.literal("outbox")
                        .permission("realty.command.offer.outbox")
                        .handler(this::executeOutbox)
                        .build(),
                base.literal("accept")
                        .permission("realty.command.offer.accept")
                        .required("offerer", PartyNameParser.partyName(), offererSuggestions())
                        .optional("region", WorldGuardRegionResolver.worldGuardRegionResolver())
                        .handler(this::executeAccept)
                        .build(),
                base.literal("pay")
                        .permission("realty.command.offer.pay")
                        .required("amount", DoubleParser.doubleParser(0, Double.MAX_VALUE))
                        .optional("region", RegionOrFlagParser.regionOrFlag())
                        .flag(buying.flag())
                        .handler(this::executePay)
                        .build(),
                base.literal("withdraw")
                        .permission("realty.command.offer.withdraw")
                        .optional("region", RegionOrFlagParser.regionOrFlag())
                        .flag(buying.flag())
                        .handler(this::executeWithdraw)
                        .build(),
                base.literal("reject")
                        .permission("realty.command.offer.reject")
                        .required("offerer", PartyNameParser.partyName(), offererSuggestions())
                        .optional("region", WorldGuardRegionResolver.worldGuardRegionResolver())
                        .handler(this::executeReject)
                        .build(),
                base.literal("rejectall")
                        .permission("realty.command.offer.reject")
                        .optional("region", WorldGuardRegionResolver.worldGuardRegionResolver())
                        .handler(this::executeRejectAll)
                        .build(),
                base.literal("toggle")
                        .permission("realty.command.offer.toggle")
                        .required("enabled", BooleanParser.booleanParser())
                        .optional("region", WorldGuardRegionResolver.worldGuardRegionResolver())
                        .handler(this::executeToggle)
                        .build()
        );
    }

    /**
     * The parties with an open offer on the plot the sender stands on; or the players online when
     * there are none, as the offer may be on a plot named after this argument.
     */
    private @NotNull SuggestionProvider<Source> offererSuggestions() {
        return (ctx, input) -> {
            WorldGuardRegion region = ctx.sender().source() instanceof Player player
                    ? WorldGuardRegionResolver.resolveAtLocation(player.getLocation()) : null;
            if (region == null) {
                return CompletableFuture.completedFuture(onlinePlayers(ctx, input));
            }
            return api.listOfferers(region.region().getId(), region.world().getUID())
                    .thenApplyAsync(offerers -> offerers.stream()
                            .map(offerer -> Suggestion.suggestion(buying.typedName(offerer.party())))
                            .toList(), executorState.dbExec())
                    .exceptionally(ex -> List.of())
                    .thenApply(offerers -> offerers.isEmpty() ? onlinePlayers(ctx, input) : offerers);
        };
    }

    private @NotNull List<Suggestion> onlinePlayers(@NotNull CommandContext<Source> ctx, @NotNull CommandInput input) {
        String typed = input.lastRemainingToken();
        return server.getOnlinePlayers().stream()
                .filter(p -> !(ctx.sender().source() instanceof Player viewer) || viewer.canSee(p))
                .map(Player::getName)
                .filter(name -> name.regionMatches(true, 0, typed, 0, typed.length()))
                .limit(20)
                .map(Suggestion::suggestion)
                .toList();
    }

    // ── /realty offer send <price> [region] [--as <party>] ──

    private void executeSend(@NotNull CommandContext<Source> ctx) {
        if (!(ctx.sender().source() instanceof Player sender)) {
            ctx.sender().source().sendMessage(messages.messageFor(MessageKeys.COMMON_PLAYERS_ONLY));
            return;
        }
        double price = ctx.get("price");
        WorldGuardRegion region = RegionOrFlagParser.regionOrHere(ctx, sender);
        if (region == null) {
            sender.sendMessage(messages.messageFor(MessageKeys.ERROR_NO_REGION));
            return;
        }
        buying.resolve(sender, BuyingParty.typed(ctx), region, offerer -> send(sender, region, offerer, price));
    }

    private void send(@NotNull Player sender, @NotNull WorldGuardRegion region, @NotNull BuyingParty.Chosen offerer,
                      double price) {
        String regionId = region.region().getId();
        boolean bypassConflict = sender.hasPermission("realty.bypass.conflict-of-interest");
        api.placeOffer(regionId, region.world().getUID(), offerer.actor(), offerer.party(), price, bypassConflict)
                .thenAccept(result -> {
                    switch (result) {
                        case RealtyBackend.OfferResult.Success ignored -> {
                            Component placed = messages.messageFor(MessageKeys.OFFER_SUCCESS,
                                    Placeholder.unparsed("price", CurrencyFormatter.format(price)),
                                    Placeholder.unparsed("region", regionId));
                            // The offer stands either way; a failed preview only leaves out the breakdown.
                            FeePreview.ofOffer(api, region, offerer.party(), price)
                                    .thenAccept(preview -> sender.sendMessage(preview.appendTo(placed,
                                            MessageKeys.FEES_BREAKDOWN_HEADER_OFFER, messages, partyNames)))
                                    .exceptionally(ex -> {
                                        sender.sendMessage(placed);
                                        return null;
                                    });
                        }
                        case RealtyBackend.OfferResult.NotAuthorizedToSpend ignored ->
                                sender.sendMessage(buying.notAllowed(offerer.party()));
                        case RealtyBackend.OfferResult.Cancelled ignored ->
                                sender.sendMessage(messages.messageFor(MessageKeys.COMMON_ACTION_CANCELLED));
                        case RealtyBackend.OfferResult.NoFreeholdContract ignored ->
                                sender.sendMessage(messages.messageFor(MessageKeys.OFFER_NO_FREEHOLD_CONTRACT,
                                        Placeholder.unparsed("region", regionId)));
                        case RealtyBackend.OfferResult.NotAcceptingOffers ignored ->
                                sender.sendMessage(messages.messageFor(MessageKeys.OFFER_NOT_ACCEPTING,
                                        Placeholder.unparsed("region", regionId)));
                        case RealtyBackend.OfferResult.IsOwner ignored ->
                                sender.sendMessage(messages.messageFor(MessageKeys.OFFER_IS_OWNER,
                                        Placeholder.unparsed("region", regionId)));
                        case RealtyBackend.OfferResult.AlreadyHasOffer ignored ->
                                sender.sendMessage(messages.messageFor(MessageKeys.OFFER_ALREADY_HAS_OFFER,
                                        Placeholder.unparsed("region", regionId)));
                        case RealtyBackend.OfferResult.AuctionExists ignored ->
                                sender.sendMessage(messages.messageFor(MessageKeys.OFFER_AUCTION_EXISTS,
                                        Placeholder.unparsed("region", regionId)));
                        case RealtyBackend.OfferResult.InsertFailed ignored ->
                                sender.sendMessage(messages.messageFor(MessageKeys.OFFER_INSERT_FAILED,
                                        Placeholder.unparsed("region", regionId)));
                    }
                }).exceptionally(ex -> {
                    sender.sendMessage(messages.messageFor(MessageKeys.OFFER_ERROR,
                            Placeholder.unparsed("error", ex.getMessage())));
                    return null;
                });
    }

    // ── /realty offer outbox ──

    private void executeOutbox(@NotNull CommandContext<Source> ctx) {
        if (!(ctx.sender().source() instanceof Player sender)) {
            ctx.sender().source().sendMessage(messages.messageFor(MessageKeys.COMMON_PLAYERS_ONLY));
            return;
        }
        Party self = Party.personal(sender.getUniqueId());
        CompletableFuture.supplyAsync(() -> actors.forEveryParty(sender), executorState.dbExec())
                .thenCompose(actor -> api.listOutboundOffers(Stream.concat(actor.manages().stream(),
                        actor.reassigns().stream()).collect(Collectors.toSet())))
                .thenAcceptAsync(offers -> {
            if (offers.isEmpty()) {
                sender.sendMessage(messages.messageFor(MessageKeys.OFFERS_LIST_NO_OFFERS));
                return;
            }

            Component output = messages.messageFor(MessageKeys.OFFERS_LIST_HEADER);

            for (OutboundOfferView offer : offers) {
                String status;
                if (offer.accepted()) {
                    double remaining = offer.offerPrice() - offer.currentPayment();
                    status = "Accepted — Paid " + String.format("%.2f", offer.currentPayment())
                            + " / " + String.format("%.2f", offer.offerPrice())
                            + " (remaining: " + String.format("%.2f", remaining) + ")";
                } else {
                    status = "Pending";
                }

                output = output.appendNewline().append(messages.messageFor(
                        offer.offerer().equals(self) ? MessageKeys.OFFERS_LIST_ENTRY : MessageKeys.OFFERS_LIST_ENTRY_AS,
                        Placeholder.unparsed("party", partyNames.display(offer.offerer())),
                        Placeholder.unparsed("region", offer.worldGuardRegionId()),
                        Placeholder.unparsed("price", String.format("%.2f", offer.offerPrice())),
                        Placeholder.unparsed("date", offer.offerTime().format(DateTimeFormatters.DATE_TIME)),
                        Placeholder.unparsed("status", status)));
            }

            sender.sendMessage(output);
        }, executorState.dbExec()).exceptionally(ex -> {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            sender.sendMessage(messages.messageFor(MessageKeys.OFFERS_LIST_ERROR,
                    Placeholder.unparsed("error", String.valueOf(cause.getMessage()))));
            return null;
        });
    }

    // ── /realty offer inbox ──

    private void executeInbox(@NotNull CommandContext<Source> ctx) {
        if (!(ctx.sender().source() instanceof Player sender)) {
            ctx.sender().source().sendMessage(messages.messageFor(MessageKeys.COMMON_PLAYERS_ONLY));
            return;
        }
        Party self = Party.personal(sender.getUniqueId());
        CompletableFuture.supplyAsync(() -> actors.forEveryParty(sender), executorState.dbExec())
                .thenCompose(actor -> api.listInboundOffers(actor.manages()))
                .thenAcceptAsync(offers -> {
            if (offers.isEmpty()) {
                sender.sendMessage(messages.messageFor(MessageKeys.OFFERS_INBOUND_NO_OFFERS));
                return;
            }

            Component output = messages.messageFor(MessageKeys.OFFERS_INBOUND_HEADER);

            for (InboundOfferView offer : offers) {
                String status;
                if (offer.accepted()) {
                    double remaining = offer.offerPrice() - offer.currentPayment();
                    status = "Accepted — Paid " + String.format("%.2f", offer.currentPayment())
                            + " / " + String.format("%.2f", offer.offerPrice())
                            + " (remaining: " + String.format("%.2f", remaining) + ")";
                } else {
                    status = "Pending";
                }

                output = output.appendNewline().append(messages.messageFor(
                        self.equals(offer.titleHolder()) ? MessageKeys.OFFERS_INBOUND_ENTRY : MessageKeys.OFFERS_INBOUND_ENTRY_HELD_BY,
                        Placeholder.unparsed("holder", offer.titleHolder() == null ? "" : partyNames.display(offer.titleHolder())),
                        Placeholder.unparsed("region", offer.worldGuardRegionId()),
                        Placeholder.unparsed("player", partyNames.display(offer.offerer())),
                        Placeholder.unparsed("price", String.format("%.2f", offer.offerPrice())),
                        Placeholder.unparsed("date", offer.offerTime().format(DateTimeFormatters.DATE_TIME)),
                        Placeholder.unparsed("status", status)));
            }

            sender.sendMessage(output);
        }, executorState.dbExec()).exceptionally(ex -> {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            sender.sendMessage(messages.messageFor(MessageKeys.OFFERS_INBOUND_ERROR,
                    Placeholder.unparsed("error", String.valueOf(cause.getMessage()))));
            return null;
        });
    }

    // ── /realty offer accept <party> [region] ──

    private void executeAccept(@NotNull CommandContext<Source> ctx) {
        if (!(ctx.sender().source() instanceof Player sender)) {
            ctx.sender().source().sendMessage(messages.messageFor(MessageKeys.COMMON_PLAYERS_ONLY));
            return;
        }
        String typed = ctx.get("offerer");
        WorldGuardRegion region = ctx.<WorldGuardRegion>optional("region")
                .orElseGet(() -> WorldGuardRegionResolver.resolveAtLocation(sender.getLocation()));
        if (region == null) {
            sender.sendMessage(messages.messageFor(MessageKeys.ERROR_NO_REGION));
            return;
        }
        PartyArguments.resolveThen(resolver, executorState, messages, sender, typed, PartyType.ALL,
                offerer -> accept(sender, region, offerer));
    }

    private void accept(@NotNull Player sender, @NotNull WorldGuardRegion region, @NotNull Party offerer) {
        String regionId = region.region().getId();
        CompletableFuture.supplyAsync(() -> actors.forRegion(sender, false, region), executorState.dbExec())
                .thenComposeAsync(actor -> api.acceptOffer(regionId, region.world().getUID(), actor,
                        offerer), executorState.mainThreadExec())
                .thenAccept(result -> {
                    switch (result) {
                        case RealtyBackend.AcceptOfferResult.Success ignored ->
                                sender.sendMessage(messages.messageFor(MessageKeys.ACCEPT_OFFER_SUCCESS,
                                        Placeholder.unparsed("player", partyNames.display(offerer)),
                                        Placeholder.unparsed("region", regionId)));
                        case RealtyBackend.AcceptOfferResult.Cancelled ignored ->
                                sender.sendMessage(messages.messageFor(MessageKeys.COMMON_ACTION_CANCELLED));
                        case RealtyBackend.AcceptOfferResult.NotSanctioned ignored ->
                                sender.sendMessage(messages.messageFor(MessageKeys.ACCEPT_OFFER_NOT_SANCTIONED,
                                        Placeholder.unparsed("region", regionId)));
                        case RealtyBackend.AcceptOfferResult.NoOffer ignored ->
                                sender.sendMessage(messages.messageFor(MessageKeys.ACCEPT_OFFER_NO_OFFER,
                                        Placeholder.unparsed("player", partyNames.display(offerer)),
                                        Placeholder.unparsed("region", regionId)));
                        case RealtyBackend.AcceptOfferResult.AuctionExists ignored ->
                                sender.sendMessage(messages.messageFor(MessageKeys.ACCEPT_OFFER_AUCTION_EXISTS,
                                        Placeholder.unparsed("region", regionId)));
                        case RealtyBackend.AcceptOfferResult.AlreadyAccepted ignored ->
                                sender.sendMessage(messages.messageFor(MessageKeys.ACCEPT_OFFER_ALREADY_ACCEPTED,
                                        Placeholder.unparsed("region", regionId)));
                        case RealtyBackend.AcceptOfferResult.InsertFailed _ ->
                                sender.sendMessage(messages.messageFor(MessageKeys.ACCEPT_OFFER_INSERT_FAILED,
                                        Placeholder.unparsed("region", regionId)));
                        case RealtyBackend.AcceptOfferResult.NoHoldingAccount _ ->
                                sender.sendMessage(messages.messageFor(MessageKeys.OFFER_NO_HOLDING_ACCOUNT));
                    }
                }).exceptionally(ex -> {
                    sender.sendMessage(messages.messageFor(MessageKeys.ACCEPT_OFFER_ERROR,
                            Placeholder.unparsed("error", ex.getMessage())));
                    return null;
                });
    }

    // ── /realty offer pay <amount> [region] [--as <party>] ──

    private void executePay(@NotNull CommandContext<Source> ctx) {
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
        buying.resolve(sender, BuyingParty.typed(ctx), region, payer -> pay(sender, region, payer, amount));
    }

    private void pay(@NotNull Player sender, @NotNull WorldGuardRegion region, @NotNull BuyingParty.Chosen payer,
                     double amount) {
        api.payOffer(region, payer.actor(), payer.party(), amount).thenAccept(result -> {
            switch (result) {
                case RealtyPaperApi.PayOfferResult.Success success ->
                        paymentDeadline(payer.party(), region).thenAccept(deadline ->
                                sender.sendMessage(messages.messageFor(MessageKeys.PAY_OFFER_SUCCESS,
                                        Placeholder.unparsed("amount", CurrencyFormatter.format(success.amount())),
                                        Placeholder.unparsed("region", success.regionId()),
                                        Placeholder.unparsed("total", CurrencyFormatter.format(success.newTotal())),
                                        // What is owed in all: the price plus the buyer's fees.
                                        Placeholder.unparsed("due", CurrencyFormatter.format(
                                                success.newTotal() + success.remaining())),
                                        Placeholder.unparsed("remaining", CurrencyFormatter.format(success.remaining())),
                                        deadline)));
                case RealtyPaperApi.PayOfferResult.FullyPaid fullyPaid ->
                        sender.sendMessage(messages.messageFor(MessageKeys.PAY_OFFER_TRANSFER_SUCCESS,
                                Placeholder.unparsed("region", fullyPaid.regionId())));
                case RealtyPaperApi.PayOfferResult.FinalizePending pending ->
                        sender.sendMessage(messages.messageFor(pending.paidToSeller()
                                        ? MessageKeys.PAY_FINALIZE_PENDING_PAID_TO_SELLER
                                        : MessageKeys.PAY_FINALIZE_PENDING,
                                Placeholder.unparsed("region", pending.regionId())));
                case RealtyPaperApi.PayOfferResult.NotAuthorizedToSpend refused ->
                        sender.sendMessage(buying.notAllowed(refused.party()));
                case RealtyPaperApi.PayOfferResult.InvalidAmount ignored ->
                        sender.sendMessage(messages.messageFor(MessageKeys.PAY_INVALID_AMOUNT));
                case RealtyPaperApi.PayOfferResult.NoPaymentRecord noPayment ->
                        buying.replyNoOffer(sender, payer, region, true, messages.messageFor(
                                MessageKeys.PAY_OFFER_NO_PAYMENT_RECORD,
                                Placeholder.unparsed("region", noPayment.regionId())));
                case RealtyPaperApi.PayOfferResult.PaymentExpired expired ->
                        sender.sendMessage(messages.messageFor(MessageKeys.PAY_OFFER_PAYMENT_EXPIRED,
                                Placeholder.unparsed("region", expired.regionId())));
                case RealtyPaperApi.PayOfferResult.ExceedsAmountOwed exceeds ->
                        sender.sendMessage(messages.messageFor(MessageKeys.PAY_OFFER_EXCEEDS_OWED,
                                Placeholder.unparsed("amount", CurrencyFormatter.format(exceeds.amount())),
                                Placeholder.unparsed("owed", CurrencyFormatter.format(exceeds.amountOwed())),
                                Placeholder.unparsed("region", exceeds.regionId())));
                case RealtyPaperApi.PayOfferResult.InsufficientFunds insufficient ->
                        sender.sendMessage(messages.messageFor(MessageKeys.PAY_OFFER_INSUFFICIENT_FUNDS,
                                Placeholder.unparsed("balance", CurrencyFormatter.format(insufficient.balance()))));
                case RealtyPaperApi.PayOfferResult.HoldingPaused paused ->
                        sender.sendMessage(messages.messageFor(MessageKeys.PAY_HOLDING_PAUSED,
                                Placeholder.unparsed("region", paused.regionId())));
                case RealtyPaperApi.PayOfferResult.PaymentFailed failed ->
                        sender.sendMessage(messages.messageFor(MessageKeys.PAY_OFFER_PAYMENT_FAILED,
                                Placeholder.unparsed("error", failed.error())));
                case RealtyPaperApi.PayOfferResult.TransferFailed ignored ->
                        sender.sendMessage(messages.messageFor(MessageKeys.PAY_OFFER_TRANSFER_FAILED));
                case RealtyPaperApi.PayOfferResult.Error error ->
                        sender.sendMessage(messages.messageFor(MessageKeys.PAY_OFFER_ERROR,
                                Placeholder.unparsed("error", error.message())));
            }
        });
    }

    /**
     * The {@code <deadline>} of {@code offerer}'s accepted offer on {@code region}, in the configured
     * date format, as an auction's is; {@code pay.deadline-unknown} when it cannot be found.
     */
    private @NotNull CompletableFuture<TagResolver> paymentDeadline(@NotNull Party offerer,
                                                                    @NotNull WorldGuardRegion region) {
        String regionId = region.region().getId();
        java.util.UUID worldId = region.world().getUID();
        return api.listOutboundOffers(Set.of(offerer)).thenApply(offers -> offers.stream()
                        .filter(o -> o.worldGuardRegionId().equalsIgnoreCase(regionId) && o.worldId().equals(worldId))
                        .map(OutboundOfferView::paymentDeadline)
                        .filter(java.util.Objects::nonNull)
                        .findFirst()
                        .orElse(null))
                .exceptionally(ex -> null)
                .thenApply(deadline -> Deadlines.placeholder(messages, settings.get().dateFormat(), deadline));
    }

    // ── /realty offer withdraw [region] [--as <party>] ──

    private void executeWithdraw(@NotNull CommandContext<Source> ctx) {
        if (!(ctx.sender().source() instanceof Player sender)) {
            ctx.sender().source().sendMessage(messages.messageFor(MessageKeys.COMMON_PLAYERS_ONLY));
            return;
        }
        WorldGuardRegion region = RegionOrFlagParser.regionOrHere(ctx, sender);
        if (region == null) {
            sender.sendMessage(messages.messageFor(MessageKeys.ERROR_NO_REGION));
            return;
        }
        buying.resolve(sender, BuyingParty.typed(ctx), region, offerer -> withdraw(sender, region, offerer));
    }

    private void withdraw(@NotNull Player sender, @NotNull WorldGuardRegion region,
                          @NotNull BuyingParty.Chosen offerer) {
        String regionId = region.region().getId();
        api.withdrawOffer(regionId, region.world().getUID(), offerer.actor(), offerer.party())
                .thenAccept(result -> {
                    switch (result) {
                        case RealtyBackend.WithdrawOfferResult.Success ignored ->
                                sender.sendMessage(messages.messageFor(MessageKeys.WITHDRAW_OFFER_SUCCESS,
                                        Placeholder.unparsed("region", regionId)));
                        case RealtyBackend.WithdrawOfferResult.NotAuthorizedToSpend ignored ->
                                sender.sendMessage(buying.notAllowed(offerer.party()));
                        case RealtyBackend.WithdrawOfferResult.NoOffer() ->
                                buying.replyNoOffer(sender, offerer, region, false, messages.messageFor(
                                        MessageKeys.WITHDRAW_OFFER_NO_OFFER,
                                        Placeholder.unparsed("region", regionId)));
                        case RealtyBackend.WithdrawOfferResult.OfferAccepted() ->
                                sender.sendMessage(messages.messageFor(MessageKeys.WITHDRAW_OFFER_ACCEPTED,
                                        Placeholder.unparsed("region", regionId)));
                    }
                }).exceptionally(ex -> {
                    sender.sendMessage(messages.messageFor(MessageKeys.WITHDRAW_OFFER_ERROR,
                            Placeholder.unparsed("error", ex.getMessage())));
                    return null;
                });
    }

    // ── /realty offer reject <party> [region] ──

    private void executeReject(@NotNull CommandContext<Source> ctx) {
        if (!(ctx.sender().source() instanceof Player sender)) {
            ctx.sender().source().sendMessage(messages.messageFor(MessageKeys.COMMON_PLAYERS_ONLY));
            return;
        }
        String typed = ctx.get("offerer");
        WorldGuardRegion region = ctx.<WorldGuardRegion>optional("region")
                .orElseGet(() -> WorldGuardRegionResolver.resolveAtLocation(sender.getLocation()));
        if (region == null) {
            sender.sendMessage(messages.messageFor(MessageKeys.ERROR_NO_REGION));
            return;
        }
        PartyArguments.resolveThen(resolver, executorState, messages, sender, typed, PartyType.ALL,
                offerer -> reject(sender, region, offerer));
    }

    private void reject(@NotNull Player sender, @NotNull WorldGuardRegion region, @NotNull Party offerer) {
        String regionId = region.region().getId();
        CompletableFuture.supplyAsync(() -> actors.forRegion(sender, false, region), executorState.dbExec())
                .thenComposeAsync(actor -> api.rejectOffer(regionId, region.world().getUID(), actor,
                        offerer), executorState.mainThreadExec())
                .thenAccept(result -> {
                    switch (result) {
                        case RealtyBackend.RejectOfferResult.Success ignored ->
                                sender.sendMessage(messages.messageFor(MessageKeys.REJECT_OFFER_SUCCESS,
                                        Placeholder.unparsed("player", partyNames.display(offerer)),
                                        Placeholder.unparsed("region", regionId)));
                        case RealtyBackend.RejectOfferResult.NotSanctioned ignored ->
                                sender.sendMessage(messages.messageFor(MessageKeys.REJECT_OFFER_NOT_SANCTIONED,
                                        Placeholder.unparsed("region", regionId)));
                        case RealtyBackend.RejectOfferResult.NoOffer ignored ->
                                sender.sendMessage(messages.messageFor(MessageKeys.REJECT_OFFER_NO_OFFER,
                                        Placeholder.unparsed("player", partyNames.display(offerer)),
                                        Placeholder.unparsed("region", regionId)));
                        case RealtyBackend.RejectOfferResult.OfferAccepted ignored ->
                                sender.sendMessage(messages.messageFor(MessageKeys.REJECT_OFFER_ACCEPTED,
                                        Placeholder.unparsed("region", regionId)));
                    }
                }).exceptionally(ex -> {
                    sender.sendMessage(messages.messageFor(MessageKeys.REJECT_OFFER_ERROR,
                            Placeholder.unparsed("error", ex.getMessage())));
                    return null;
                });
    }

    // ── /realty offer rejectall [region] ──

    private void executeRejectAll(@NotNull CommandContext<Source> ctx) {
        if (!(ctx.sender().source() instanceof Player sender)) {
            ctx.sender().source().sendMessage(messages.messageFor(MessageKeys.COMMON_PLAYERS_ONLY));
            return;
        }
        WorldGuardRegion region = ctx.<WorldGuardRegion>optional("region")
                .orElseGet(() -> WorldGuardRegionResolver.resolveAtLocation(sender.getLocation()));
        if (region == null) {
            sender.sendMessage(messages.messageFor(MessageKeys.ERROR_NO_REGION));
            return;
        }
        String regionId = region.region().getId();
        CompletableFuture.supplyAsync(() -> actors.forRegion(sender, false, region), executorState.dbExec())
                .thenComposeAsync(actor -> api.rejectAllOffers(regionId, region.world().getUID(), actor),
                        executorState.mainThreadExec())
                .thenAccept(result -> {
                    switch (result) {
                        case RealtyBackend.RejectAllOffersResult.Success success ->
                                sender.sendMessage(messages.messageFor(MessageKeys.REJECT_OFFER_ALL_SUCCESS,
                                        Placeholder.unparsed("count", String.valueOf(success.offerers().size())),
                                        Placeholder.unparsed("region", regionId)));
                        case RealtyBackend.RejectAllOffersResult.NotSanctioned ignored ->
                                sender.sendMessage(messages.messageFor(MessageKeys.REJECT_OFFER_NOT_SANCTIONED,
                                        Placeholder.unparsed("region", regionId)));
                        case RealtyBackend.RejectAllOffersResult.NoFreeholdContract ignored ->
                                sender.sendMessage(messages.messageFor(MessageKeys.REJECT_OFFER_NO_FREEHOLD_CONTRACT,
                                        Placeholder.unparsed("region", regionId)));
                        case RealtyBackend.RejectAllOffersResult.OfferAccepted ignored ->
                                sender.sendMessage(messages.messageFor(MessageKeys.REJECT_OFFER_ACCEPTED,
                                        Placeholder.unparsed("region", regionId)));
                    }
                }).exceptionally(ex -> {
                    sender.sendMessage(messages.messageFor(MessageKeys.REJECT_OFFER_ERROR,
                            Placeholder.unparsed("error", ex.getMessage())));
                    return null;
                });
    }

    // ── /realty offer toggle <yes/no> [region] ──

    private void executeToggle(@NotNull CommandContext<Source> ctx) {
        if (!(ctx.sender().source() instanceof Player sender)) {
            ctx.sender().source().sendMessage(messages.messageFor(MessageKeys.COMMON_PLAYERS_ONLY));
            return;
        }
        boolean accepting = ctx.get("enabled");
        WorldGuardRegion region = ctx.<WorldGuardRegion>optional("region")
                .orElseGet(() -> WorldGuardRegionResolver.resolveAtLocation(sender.getLocation()));
        if (region == null) {
            sender.sendMessage(messages.messageFor(MessageKeys.ERROR_NO_REGION));
            return;
        }
        String regionId = region.region().getId();
        boolean bypass = sender.hasPermission("realty.command.offer.toggle.bypass");
        CompletableFuture.supplyAsync(() -> actors.forRegion(sender, bypass, region), executorState.dbExec())
                .thenComposeAsync(actor -> api.toggleOffers(regionId, region.world().getUID(), actor, accepting),
                        executorState.mainThreadExec())
                .thenAccept(result -> {
                    switch (result) {
                        case RealtyBackend.ToggleOffersResult.Success success ->
                                sender.sendMessage(messages.messageFor(MessageKeys.TOGGLE_OFFERS_SUCCESS,
                                        Placeholder.unparsed("region", regionId),
                                        Placeholder.unparsed("state", success.acceptingOffers() ? "yes" : "no")));
                        case RealtyBackend.ToggleOffersResult.NoChange ignored ->
                                sender.sendMessage(messages.messageFor(MessageKeys.TOGGLE_OFFERS_NO_CHANGE,
                                        Placeholder.unparsed("region", regionId),
                                        Placeholder.unparsed("state", accepting ? "yes" : "no")));
                        case RealtyBackend.ToggleOffersResult.NotSanctioned ignored ->
                                sender.sendMessage(messages.messageFor(MessageKeys.TOGGLE_OFFERS_NOT_SANCTIONED,
                                        Placeholder.unparsed("region", regionId)));
                        case RealtyBackend.ToggleOffersResult.NoFreeholdContract ignored ->
                                sender.sendMessage(messages.messageFor(MessageKeys.TOGGLE_OFFERS_NO_FREEHOLD_CONTRACT,
                                        Placeholder.unparsed("region", regionId)));
                        case RealtyBackend.ToggleOffersResult.UpdateFailed ignored ->
                                sender.sendMessage(messages.messageFor(MessageKeys.TOGGLE_OFFERS_UPDATE_FAILED,
                                        Placeholder.unparsed("region", regionId)));
                    }
                }).exceptionally(ex -> {
                    sender.sendMessage(messages.messageFor(MessageKeys.TOGGLE_OFFERS_ERROR,
                            Placeholder.unparsed("error", ex.getMessage())));
                    return null;
                });
    }

}
