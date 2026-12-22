package io.github.md5sha256.realty.database;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.ActorContext;
import io.github.md5sha256.realty.api.FeeSide;
import io.github.md5sha256.realty.api.LevyCatalog;
import io.github.md5sha256.realty.api.LevyDefinition;
import io.github.md5sha256.realty.api.LevyRule;
import io.github.md5sha256.realty.api.LevyTier;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.database.entity.FreeholdContractBidPaymentEntity;
import io.github.md5sha256.realty.database.entity.FreeholdContractEntity;
import io.github.md5sha256.realty.database.entity.InboundOfferView;
import io.github.md5sha256.realty.database.entity.OutboundOfferView;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** A player who may spend an account's or a group's money buys, bids and makes offers as it. */
class PartyPurchaseTest extends AbstractDatabaseTest {

    private static final UUID WORLD_ID = UUID.randomUUID();
    private static final String REGION = "plot";
    private static final UUID SELLER = UUID.randomUUID();
    private static final UUID AUTHORIZER = UUID.randomUUID();
    private static final UUID COLLEAGUE = UUID.randomUUID();
    private static final UUID RIVAL = UUID.randomUUID();
    private static final Party AUTHORITY = Party.account(1, AccountKind.GOVERNMENT);
    private static final Party.Account FIRM = Party.account(77, AccountKind.BUSINESS);
    private static final Party.Account GOV = Party.account(42, AccountKind.GOVERNMENT);
    private static final Party.Group POLICE = Party.group("police", 42, AccountKind.GOVERNMENT);

    static List<Party> buyers() {
        return List.of(FIRM, POLICE);
    }

    @BeforeEach
    void plotForSale() {
        Assertions.assertInstanceOf(RealtyBackend.MapGroupResult.Created.class, logic.mapGroup("police", GOV));
        Assertions.assertTrue(logic.createFreehold(REGION, WORLD_ID, 1000.0, AUTHORITY, SELLER));
        openToOffers(REGION, WORLD_ID);
    }

    private static ActorContext spendsFor(UUID player, Party... parties) {
        return new ActorContext(player, Set.of(parties), Set.of(parties), false);
    }

    private static ActorContext player(UUID player) {
        return ActorContext.player(player, false);
    }

    private static Party titleHolder() {
        try (SqlSessionWrapper wrapper = database.openSession(true)) {
            FreeholdContractEntity freehold = wrapper.freeholdContractMapper().selectByRegion(REGION, WORLD_ID);
            return freehold.titleHolderParty();
        }
    }

    private static FreeholdContractBidPaymentEntity bidPayment() {
        try (SqlSessionWrapper wrapper = database.openSession(true)) {
            return wrapper.freeholdContractBidPaymentMapper().selectByRegion(REGION, WORLD_ID);
        }
    }

    private static void update(String sql) {
        try (Connection connection = DriverManager.getConnection(CONTAINER.getJdbcUrl(), "root", "rootpass");
             Statement statement = connection.createStatement()) {
            statement.executeUpdate(sql);
        } catch (SQLException ex) {
            throw new AssertionError(ex);
        }
    }

    private static void auction() {
        Assertions.assertInstanceOf(RealtyBackend.CreateAuctionResult.Success.class,
                logic.createAuction(REGION, WORLD_ID, player(SELLER), 3600, 3600, 100.0, 10.0));
    }

    private static void bid(UUID player, Party bidder, double amount) {
        Assertions.assertInstanceOf(RealtyBackend.BidResult.Success.class,
                logic.performBid(REGION, WORLD_ID, spendsFor(player, bidder), bidder, amount, false));
    }

    private static RealtyBackend.ExpiredBiddingAuction endBidding() {
        update("UPDATE FreeholdContractBid SET bidTime = bidTime - INTERVAL 2 HOUR");
        update("UPDATE FreeholdContractAuction SET startDate = startDate - INTERVAL 2 HOUR");
        return logic.clearExpiredBiddingAuctions().getFirst();
    }

    private static void offer(UUID player, Party offerer) {
        Assertions.assertInstanceOf(RealtyBackend.OfferResult.Success.class,
                logic.placeOffer(REGION, WORLD_ID, spendsFor(player, offerer), offerer, 500, false));
    }

    private static void accept(Party offerer) {
        Assertions.assertInstanceOf(RealtyBackend.AcceptOfferResult.Success.class,
                logic.acceptOffer(REGION, WORLD_ID, player(SELLER), offerer));
    }

    @ParameterizedTest
    @MethodSource("buyers")
    void buy_givesThePartyTheTitle_andRollbackReturnsIt(Party buyer) {
        offer(AUTHORIZER, buyer);

        RealtyBackend.BuyResult.Success bought = Assertions.assertInstanceOf(RealtyBackend.BuyResult.Success.class,
                logic.executeBuy(REGION, WORLD_ID, spendsFor(AUTHORIZER, buyer), buyer, false));
        Assertions.assertEquals(buyer, titleHolder());

        logic.rollbackBuy(REGION, WORLD_ID, buyer, bought);
        Assertions.assertEquals(Party.personal(SELLER), titleHolder());
        Assertions.assertInstanceOf(RealtyBackend.WithdrawOfferResult.Success.class,
                logic.withdrawOffer(REGION, WORLD_ID, spendsFor(AUTHORIZER, buyer), buyer), "its offer is back");
    }

    @ParameterizedTest
    @MethodSource("buyers")
    void wonAuction_isPaidByAnyAuthorizer_andGivesThePartyTheTitle(Party buyer) {
        auction();
        bid(AUTHORIZER, buyer, 100);
        Assertions.assertEquals(new RealtyBackend.Placed(buyer, AUTHORIZER), endBidding().winner());

        Assertions.assertInstanceOf(RealtyBackend.PayBidResult.NoPaymentRecord.class,
                logic.payBid(REGION, WORLD_ID, AUTHORIZER, 100), "the player themself won nothing");
        Assertions.assertInstanceOf(RealtyBackend.PayBidResult.FullyPaid.class,
                logic.payBid(REGION, WORLD_ID, spendsFor(COLLEAGUE, buyer), buyer, 100));
        Assertions.assertTrue(logic.confirmPayBid(REGION, WORLD_ID, buyer, COLLEAGUE, 100, false));
        Assertions.assertTrue(logic.finalizeBidPurchase(REGION, WORLD_ID, buyer));

        Assertions.assertEquals(buyer, titleHolder());
    }

    @ParameterizedTest
    @MethodSource("buyers")
    void missedAuctionPayment_isOwedBackToTheParty_andTheRunnerUpKeepsItsOwn(Party buyer) {
        Party runnerUp = buyer.equals(FIRM) ? POLICE : FIRM;
        auction();
        bid(COLLEAGUE, runnerUp, 100);
        bid(AUTHORIZER, buyer, 200);
        endBidding();
        Assertions.assertInstanceOf(RealtyBackend.PayBidResult.Success.class,
                logic.payBid(REGION, WORLD_ID, spendsFor(AUTHORIZER, buyer), buyer, 30));
        Assertions.assertTrue(logic.confirmPayBid(REGION, WORLD_ID, buyer, AUTHORIZER, 30, false));
        update("UPDATE FreeholdContractBidPayment SET paymentDeadline = NOW() - INTERVAL 1 DAY");

        RealtyBackend.ExpiredBidPayment expired = logic.clearExpiredBidPayments().getFirst();

        Assertions.assertEquals(new RealtyBackend.Placed(buyer, AUTHORIZER), expired.bidder());
        RealtyBackend.DueRefund refund = logic.dueRefunds().getFirst();
        Assertions.assertEquals(buyer, refund.buyer());
        Assertions.assertEquals(30, refund.amount(), 0.001);
        Assertions.assertEquals(runnerUp, bidPayment().bidder());
        Assertions.assertEquals(COLLEAGUE, bidPayment().placedBy());
    }

    @ParameterizedTest
    @MethodSource("buyers")
    void acceptedOffer_isPaidByAnyAuthorizer_andGivesThePartyTheTitle(Party buyer) {
        offer(AUTHORIZER, buyer);
        accept(buyer);

        Assertions.assertInstanceOf(RealtyBackend.PayOfferResult.NoPaymentRecord.class,
                logic.payOffer(REGION, WORLD_ID, AUTHORIZER, 500));
        Assertions.assertInstanceOf(RealtyBackend.PayOfferResult.FullyPaid.class,
                logic.payOffer(REGION, WORLD_ID, spendsFor(COLLEAGUE, buyer), buyer, 500));
        Assertions.assertTrue(logic.confirmPayOffer(REGION, WORLD_ID, buyer, COLLEAGUE, 500, false));
        Assertions.assertTrue(logic.finalizeOfferPurchase(REGION, WORLD_ID, buyer));

        Assertions.assertEquals(buyer, titleHolder());
    }

    @ParameterizedTest
    @MethodSource("buyers")
    void missedOfferPayment_isOwedBackToTheParty(Party buyer) {
        offer(AUTHORIZER, buyer);
        accept(buyer);
        Assertions.assertInstanceOf(RealtyBackend.PayOfferResult.Success.class,
                logic.payOffer(REGION, WORLD_ID, spendsFor(AUTHORIZER, buyer), buyer, 30));
        Assertions.assertTrue(logic.confirmPayOffer(REGION, WORLD_ID, buyer, AUTHORIZER, 30, false));
        update("UPDATE FreeholdContractOfferPayment SET paymentDeadline = NOW() - INTERVAL 1 DAY");

        Assertions.assertEquals(new RealtyBackend.Placed(buyer, AUTHORIZER),
                logic.clearExpiredOfferPayments().getFirst().offerer());
        Assertions.assertEquals(buyer, logic.dueRefunds().getFirst().buyer());
    }

    @Test
    void withdrawOffer_takesBackOnlyTheNamedPartysOffer() {
        offer(AUTHORIZER, FIRM);

        Assertions.assertInstanceOf(RealtyBackend.WithdrawOfferResult.NoOffer.class,
                logic.withdrawOffer(REGION, WORLD_ID, AUTHORIZER));
        Assertions.assertInstanceOf(RealtyBackend.WithdrawOfferResult.Success.class,
                logic.withdrawOffer(REGION, WORLD_ID, spendsFor(COLLEAGUE, FIRM), FIRM));
        Assertions.assertInstanceOf(RealtyBackend.WithdrawOfferResult.NoOffer.class,
                logic.withdrawOffer(REGION, WORLD_ID, spendsFor(COLLEAGUE, FIRM), FIRM));
    }

    @Test
    void offerLists_coverEveryPartyAsked_newestFirst_andNameIt() {
        Assertions.assertTrue(logic.createFreehold("station", WORLD_ID, 100.0, AUTHORITY, POLICE));
        openToOffers("station", WORLD_ID);
        offer(AUTHORIZER, FIRM);
        offer(RIVAL, Party.personal(RIVAL));
        Assertions.assertInstanceOf(RealtyBackend.OfferResult.Success.class,
                logic.placeOffer("station", WORLD_ID, player(AUTHORIZER), 50, false));
        update("UPDATE FreeholdContractOffer SET offerTime = offerTime - INTERVAL 1 HOUR WHERE offerPrice = 500");

        Assertions.assertEquals(List.of(Party.personal(AUTHORIZER), FIRM),
                logic.listOutboundOffers(Set.of(FIRM, Party.personal(AUTHORIZER), GOV)).stream()
                        .map(OutboundOfferView::offerer).toList());
        Assertions.assertEquals(List.of(POLICE, Party.personal(SELLER), Party.personal(SELLER)),
                logic.listInboundOffers(Set.of(Party.personal(SELLER), POLICE)).stream()
                        .map(InboundOfferView::titleHolder).toList());
        Assertions.assertEquals(List.of(), logic.listInboundOffers(Set.of(FIRM)));
        Assertions.assertEquals(Set.of(new RealtyBackend.Placed(FIRM, AUTHORIZER),
                        new RealtyBackend.Placed(Party.personal(RIVAL), RIVAL)),
                Set.copyOf(logic.listOfferers(REGION, WORLD_ID, player(SELLER))));
    }

    /** Offers are private: rejecting is open to every player, and so is asking for its suggestions. */
    @Test
    void offerers_areListedOnlyForWhoeverMayAnswerThem() {
        offer(RIVAL, Party.personal(RIVAL));
        List<RealtyBackend.Placed> all = List.of(new RealtyBackend.Placed(Party.personal(RIVAL), RIVAL));

        Assertions.assertEquals(all, logic.listOfferers(REGION, WORLD_ID, player(SELLER)));
        Assertions.assertEquals(all, logic.listOfferers(REGION, WORLD_ID, spendsFor(COLLEAGUE, AUTHORITY)));
        Assertions.assertEquals(List.of(), logic.listOfferers(REGION, WORLD_ID, spendsFor(COLLEAGUE, FIRM)));
        Assertions.assertEquals(List.of(), logic.listOfferers(REGION, WORLD_ID, player(RIVAL)));
        Assertions.assertEquals(List.of(), logic.listOfferers("nowhere", WORLD_ID, player(SELLER)));
    }

    @Test
    void buyers_areThosePayingAndThoseWaiting() {
        Assertions.assertEquals(new RealtyBackend.Buyers(null, null, List.of()), logic.findBuyers(REGION, WORLD_ID));
        offer(AUTHORIZER, FIRM);
        Assertions.assertEquals(new RealtyBackend.Buyers(null, null, List.of(FIRM)), logic.findBuyers(REGION, WORLD_ID));
        accept(FIRM);
        Assertions.assertEquals(new RealtyBackend.Buyers(null, FIRM, List.of()), logic.findBuyers(REGION, WORLD_ID));
    }

    @Test
    void buyers_nameTheWinnerOnlyOnceBiddingHasEnded() {
        auction();
        bid(AUTHORIZER, FIRM, 100);
        Assertions.assertNull(logic.findBuyers(REGION, WORLD_ID).bidPayer());
        endBidding();
        Assertions.assertEquals(FIRM, logic.findBuyers(REGION, WORLD_ID).bidPayer());
    }

    // --- Mapping a group to another account ---

    /** What the group paid or is owed belongs to the account it paid from. */
    private static void assertRemapRefused(String why) {
        RealtyBackend.MapGroupResult.MoneyMoving moving = Assertions.assertInstanceOf(
                RealtyBackend.MapGroupResult.MoneyMoving.class, logic.mapGroup("police", FIRM), why);
        Assertions.assertEquals(POLICE, moving.group());
        Assertions.assertTrue(moving.count() > 0);
        Assertions.assertEquals(POLICE, logic.findGroupParty("police"));
    }

    @Test
    void remap_isRefusedWhileTheGroupPaysForAnOffer_andWhileItIsOwedTheRefund() {
        offer(AUTHORIZER, POLICE);
        accept(POLICE);
        assertRemapRefused("being paid");
        Assertions.assertInstanceOf(RealtyBackend.PayOfferResult.Success.class,
                logic.payOffer(REGION, WORLD_ID, spendsFor(AUTHORIZER, POLICE), POLICE, 30));
        Assertions.assertTrue(logic.confirmPayOffer(REGION, WORLD_ID, POLICE, AUTHORIZER, 30, false));
        update("UPDATE FreeholdContractOfferPayment SET paymentDeadline = NOW() - INTERVAL 1 DAY");
        logic.clearExpiredOfferPayments();
        assertRemapRefused("owed a refund");

        update("DELETE FROM PendingRefund");
        Assertions.assertInstanceOf(RealtyBackend.MapGroupResult.Changed.class, logic.mapGroup("police", FIRM));
    }

    @Test
    void remap_isRefusedWhileTheGroupPaysForABid() {
        auction();
        bid(AUTHORIZER, POLICE, 100);
        endBidding();
        assertRemapRefused("being paid");
    }

    @Test
    void remap_isRefusedUntilTheGroupHasItsProceeds() {
        Assertions.assertTrue(logic.createFreehold("station", WORLD_ID, 100.0, AUTHORITY, POLICE));
        openToOffers("station", WORLD_ID);
        Assertions.assertInstanceOf(RealtyBackend.OfferResult.Success.class,
                logic.placeOffer("station", WORLD_ID, player(RIVAL), 50, false));
        Assertions.assertInstanceOf(RealtyBackend.AcceptOfferResult.Success.class, logic.acceptOffer("station",
                WORLD_ID, spendsFor(AUTHORIZER, POLICE), Party.personal(RIVAL)));
        assertRemapRefused("proceeds");

        update("UPDATE SaleFee SET status = 'paid'");
        Assertions.assertInstanceOf(RealtyBackend.MapGroupResult.Changed.class, logic.mapGroup("police", FIRM));
    }

    /** Money cannot reach a closed account, so another account is the only way to free it. */
    @Test
    void remap_isAllowedWhenTheGroupsAccountIsClosed() {
        offer(AUTHORIZER, POLICE);
        accept(POLICE);

        Assertions.assertInstanceOf(RealtyBackend.MapGroupResult.Changed.class, logic.mapGroup("police", FIRM, true));
    }

    @Test
    void anOfferOnAPlotNobodyHolds_isListedWithoutATitleHolder() {
        Assertions.assertTrue(logic.createFreehold("vacant", WORLD_ID, 100.0, AUTHORITY, (Party) null));
        openToOffers("vacant", WORLD_ID);
        Assertions.assertInstanceOf(RealtyBackend.OfferResult.Success.class,
                logic.placeOffer("vacant", WORLD_ID, player(RIVAL), 50, false));

        RealtyBackend.OfferListing listing = logic.listOfferListings().stream()
                .filter(found -> found.regionId().equals("vacant")).findFirst().orElseThrow();
        Assertions.assertNull(listing.offers().getFirst().titleHolder());
    }

    static List<ActorContext> withoutTheRight() {
        return List.of(new ActorContext(COLLEAGUE, Set.of(FIRM), Set.of(), false),
                ActorContext.player(COLLEAGUE, false),
                ActorContext.player(COLLEAGUE, true),
                ActorContext.console());
    }

    @ParameterizedTest
    @MethodSource("withoutTheRight")
    void onlyAnAuthorizer_spendsThePartysMoney(ActorContext ctx) {
        Assertions.assertInstanceOf(RealtyBackend.BuyResult.NotAuthorizedToSpend.class,
                logic.executeBuy(REGION, WORLD_ID, ctx, FIRM, true));
        Assertions.assertInstanceOf(RealtyBackend.OfferResult.NotAuthorizedToSpend.class,
                logic.placeOffer(REGION, WORLD_ID, ctx, FIRM, 500, true));
        Assertions.assertInstanceOf(RealtyBackend.BidResult.NotAuthorizedToSpend.class,
                logic.performBid(REGION, WORLD_ID, ctx, FIRM, 500, true));
        try (SqlSessionWrapper wrapper = database.openSession(true)) {
            Assertions.assertNull(wrapper.partyMapper().findId(FIRM), "nothing is written");
        }

        offer(AUTHORIZER, FIRM);
        Assertions.assertInstanceOf(RealtyBackend.WithdrawOfferResult.NotAuthorizedToSpend.class,
                logic.withdrawOffer(REGION, WORLD_ID, ctx, FIRM));
        accept(FIRM);
        Assertions.assertInstanceOf(RealtyBackend.PayOfferResult.NotAuthorizedToSpend.class,
                logic.payOffer(REGION, WORLD_ID, ctx, FIRM, 10));
        Assertions.assertInstanceOf(RealtyBackend.PayBidResult.NotAuthorizedToSpend.class,
                logic.payBid(REGION, WORLD_ID, ctx, FIRM, 10));
    }

    @Test
    void aGroupAndItsAccount_doNotBidOrOfferAgainstEachOther() {
        offer(AUTHORIZER, POLICE);
        Assertions.assertInstanceOf(RealtyBackend.OfferResult.AlreadyHasOffer.class,
                logic.placeOffer(REGION, WORLD_ID, spendsFor(AUTHORIZER, GOV), GOV, 600, false));
        Assertions.assertInstanceOf(RealtyBackend.OfferResult.Success.class,
                logic.placeOffer(REGION, WORLD_ID, player(AUTHORIZER), 600, false), "the player's own money is separate");

        Assertions.assertTrue(logic.createFreehold("auctioned", WORLD_ID, null, AUTHORITY, SELLER));
        Assertions.assertInstanceOf(RealtyBackend.CreateAuctionResult.Success.class,
                logic.createAuction("auctioned", WORLD_ID, player(SELLER), 3600, 3600, 100.0, 10.0));
        Assertions.assertInstanceOf(RealtyBackend.BidResult.Success.class,
                logic.performBid("auctioned", WORLD_ID, spendsFor(AUTHORIZER, GOV), GOV, 100, false));
        Assertions.assertInstanceOf(RealtyBackend.BidResult.AlreadyHighestBidder.class,
                logic.performBid("auctioned", WORLD_ID, spendsFor(AUTHORIZER, POLICE), POLICE, 200, false));
        RealtyBackend.BidResult.Success outbid = Assertions.assertInstanceOf(RealtyBackend.BidResult.Success.class,
                logic.performBid("auctioned", WORLD_ID, player(RIVAL), 200, false));
        Assertions.assertEquals(new RealtyBackend.Placed(GOV, AUTHORIZER), outbid.previousBidder());
    }

    @Test
    void theSellersOwnMoney_cannotBuyThePlot_evenWithTheBypass() {
        Assertions.assertTrue(logic.createFreehold("station", WORLD_ID, 100.0, AUTHORITY, POLICE));
        openToOffers("station", WORLD_ID);
        ActorContext ctx = spendsFor(AUTHORIZER, GOV);

        Assertions.assertInstanceOf(RealtyBackend.BuyResult.IsTitleHolder.class,
                logic.executeBuy("station", WORLD_ID, ctx, GOV, true));
        Assertions.assertInstanceOf(RealtyBackend.OfferResult.IsOwner.class,
                logic.placeOffer("station", WORLD_ID, ctx, GOV, 100, true));
    }

    @Test
    void levyBracket_countsTheFirmsPlots_notThePlayers() {
        levies = only(new LevyDefinition("stamp-duty", true, true, FeeSide.BUYER, null, null,
                List.of(new LevyRule(Set.of(), Set.of(), List.of(new LevyTier(0, 5), new LevyTier(2, 15))))));
        for (int i = 0; i < 2; i++) {
            Assertions.assertTrue(logic.createFreehold("firms_" + i, WORLD_ID, null, AUTHORITY, FIRM));
        }

        RealtyBackend.BuyResult.Success asFirm = Assertions.assertInstanceOf(RealtyBackend.BuyResult.Success.class,
                logic.executeBuy(REGION, WORLD_ID, spendsFor(AUTHORIZER, FIRM), FIRM, false));
        Assertions.assertEquals(1150, asFirm.fees().buyerTotal(), 0.001);
        logic.rollbackBuy(REGION, WORLD_ID, FIRM, asFirm);

        RealtyBackend.BuyResult.Success asThemself = Assertions.assertInstanceOf(
                RealtyBackend.BuyResult.Success.class,
                logic.executeBuy(REGION, WORLD_ID, spendsFor(AUTHORIZER, FIRM), false));
        Assertions.assertEquals(1050, asThemself.fees().buyerTotal(), 0.001);
        Assertions.assertEquals(Party.personal(AUTHORIZER), titleHolder());
    }

    /** Otherwise a firm would buy at the lowest tier each time through a new group. */
    @Test
    void levyBracket_countsAnAccountAndItsGroupsAsOneWallet() {
        levies = only(new LevyDefinition("stamp-duty", true, true, FeeSide.BUYER, null, null,
                List.of(new LevyRule(Set.of(), Set.of(), List.of(new LevyTier(0, 5), new LevyTier(2, 15))))));
        Assertions.assertTrue(logic.createFreehold("accounts", WORLD_ID, null, AUTHORITY, GOV));
        Assertions.assertTrue(logic.createFreehold("groups", WORLD_ID, null, AUTHORITY, POLICE));
        Assertions.assertTrue(logic.createFreehold("another_wallets", WORLD_ID, null, AUTHORITY, FIRM));

        for (Party buyer : List.of(GOV, POLICE, FIRM)) {
            RealtyBackend.BuyResult.Success bought = Assertions.assertInstanceOf(RealtyBackend.BuyResult.Success.class,
                    logic.executeBuy(REGION, WORLD_ID, spendsFor(AUTHORIZER, buyer), buyer, false));
            Assertions.assertEquals(buyer.equals(FIRM) ? 1050 : 1150, bought.fees().buyerTotal(), 0.001);
            logic.rollbackBuy(REGION, WORLD_ID, buyer, bought);
        }
    }

    private static LevyCatalog only(LevyDefinition levy) {
        return new LevyCatalog() {
            @Override
            public @NotNull Optional<LevyDefinition> find(@NotNull String name) {
                return levy.name().equalsIgnoreCase(name) ? Optional.of(levy) : Optional.empty();
            }

            @Override
            public @NotNull Optional<LevyDefinition> defaultLevy() {
                return Optional.of(levy);
            }

            @Override
            public @NotNull List<LevyDefinition> all() {
                return List.of(levy);
            }
        };
    }
}
