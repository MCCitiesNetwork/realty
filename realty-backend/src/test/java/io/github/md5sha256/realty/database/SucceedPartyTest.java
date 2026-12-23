package io.github.md5sha256.realty.database;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.ActorContext;
import io.github.md5sha256.realty.api.FeeSide;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.RealtyBackend.RegionRef;
import io.github.md5sha256.realty.api.RealtyBackend.Succession;
import io.github.md5sha256.realty.database.entity.FreeholdContractBid;
import io.github.md5sha256.realty.database.entity.FreeholdContractBidPaymentEntity;
import io.github.md5sha256.realty.database.entity.FreeholdContractEntity;
import io.github.md5sha256.realty.database.entity.FreeholdContractOfferEntity;
import io.github.md5sha256.realty.database.entity.PlotAccessEntity;
import io.github.md5sha256.realty.database.entity.RegionFeeEntity;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/** Passing a closed firm's place to its proprietor, row by row as the spec's "When a firm closes" lists it. */
class SucceedPartyTest extends AbstractDatabaseTest {

    private static final UUID WORLD_ID = UUID.randomUUID();
    private static final String REGION = "plot";
    private static final UUID BOSS = UUID.randomUUID();
    private static final UUID EMPLOYEE = UUID.randomUUID();
    private static final Party.Personal PROPRIETOR = new Party.Personal(BOSS);
    private static final Party STEVE = Party.personal(UUID.randomUUID());
    private static final Party ANNA = Party.personal(UUID.randomUUID());
    private static final Party.Account FIRM = new Party.Account(77, AccountKind.BUSINESS);
    private static final Party.Account COUNCIL = new Party.Account(42, AccountKind.GOVERNMENT);

    private static void freehold(String region, Party authority, Party titleHolder) {
        Assertions.assertTrue(logic.createFreehold(region, WORLD_ID, 100.0, authority, titleHolder));
    }

    private static void inDatabase(Consumer<SqlSessionWrapper> work) {
        try (SqlSessionWrapper wrapper = database.openSession()) {
            work.accept(wrapper);
            wrapper.session().commit(true);
        }
    }

    private static int idOf(SqlSessionWrapper wrapper, Party party) {
        return wrapper.partyMapper().findOrInsert(party);
    }

    private static int regionId(SqlSessionWrapper wrapper) {
        return wrapper.realtyRegionMapper().selectByWorldGuardRegion(REGION, WORLD_ID).realtyRegionId();
    }

    private static Succession succeed() {
        return logic.succeedParty(REGION, WORLD_ID, FIRM, PROPRIETOR);
    }

    private static FreeholdContractEntity contract() {
        try (SqlSessionWrapper wrapper = database.openSession()) {
            return wrapper.freeholdContractMapper().selectByRegion(REGION, WORLD_ID);
        }
    }

    /** The firm's authorizer may have appointed them, and the proprietor may not know of them. */
    @Test
    void theFirmsAgentsAndInvites_end() {
        freehold(REGION, COUNCIL, FIRM);
        ActorContext boss = new ActorContext(BOSS, Set.of(FIRM), Set.of(FIRM), false);
        ActorContext agent = ActorContext.player(EMPLOYEE, false);
        ActorContext invited = ActorContext.player(UUID.randomUUID(), false);
        logic.inviteAgent(REGION, WORLD_ID, boss, agent, false);
        logic.acceptAgentInvite(REGION, WORLD_ID, agent, false);
        logic.inviteAgent(REGION, WORLD_ID, boss, invited, false);

        Assertions.assertTrue(succeed().title());

        Assertions.assertInstanceOf(RealtyBackend.AcceptAgentInviteResult.NotFound.class,
                logic.acceptAgentInvite(REGION, WORLD_ID, invited, false));
        Assertions.assertEquals(0, logic.removeSanctionedAuctioneer(REGION, WORLD_ID, EMPLOYEE, BOSS));
    }

    /** The first column of every row, as text. */
    private static List<String> query(@NotNull String sql) {
        try (Connection connection = DriverManager.getConnection(CONTAINER.getJdbcUrl(), "root", "rootpass");
             Statement statement = connection.createStatement(); ResultSet rows = statement.executeQuery(sql)) {
            List<String> found = new ArrayList<>();
            while (rows.next()) {
                found.add(rows.getString(1));
            }
            return found;
        } catch (SQLException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static void update(@NotNull String sql) {
        try (Connection connection = DriverManager.getConnection(CONTAINER.getJdbcUrl(), "root", "rootpass");
             Statement statement = connection.createStatement()) {
            statement.executeUpdate(sql);
        } catch (SQLException ex) {
            throw new IllegalStateException(ex);
        }
    }

    // --- Purchases, inserted through the mappers because no command makes them for an account yet ---

    private static void auction(UUID auctioneer) {
        Assertions.assertInstanceOf(RealtyBackend.CreateAuctionResult.Success.class, logic.createAuction(REGION,
                WORLD_ID, new ActorContext(auctioneer, Set.of(contract().titleHolder().orElse(contract().authority())),
                        Set.of(contract().titleHolder().orElse(contract().authority())), false), 3600, 3600, 1.0, 1.0));
    }

    private static void bid(Party bidder, double amount) {
        inDatabase(wrapper -> {
            int auctionId = wrapper.freeholdContractAuctionMapper().selectActiveByRegion(REGION, WORLD_ID)
                    .freeholdContractAuctionId();
            Assertions.assertEquals(1, wrapper.freeholdContractBidMapper().performContractBid(
                    new FreeholdContractBid(auctionId, bidder, EMPLOYEE, amount, LocalDateTime.now()),
                    idOf(wrapper, bidder)));
        });
    }

    /** The bidder won with their highest bid and has paid {@code paid} of {@code due}. */
    private static void bidPayment(Party bidder, double due, double paid) {
        inDatabase(wrapper -> {
            int bidderId = idOf(wrapper, bidder);
            Assertions.assertEquals(1, wrapper.freeholdContractBidPaymentMapper().insertPayment(REGION, WORLD_ID,
                    bidderId, 0, LocalDateTime.now().plusDays(1), due));
            wrapper.freeholdContractBidPaymentMapper().updatePayment(REGION, WORLD_ID, bidderId, paid);
        });
    }

    private static FreeholdContractBidPaymentEntity currentBidPayment() {
        try (SqlSessionWrapper wrapper = database.openSession()) {
            return wrapper.freeholdContractBidPaymentMapper().selectByRegion(REGION, WORLD_ID);
        }
    }

    private static void offer(Party offerer, double amount) {
        inDatabase(wrapper -> wrapper.freeholdContractOfferMapper()
                .insertOffer(REGION, WORLD_ID, idOf(wrapper, offerer), EMPLOYEE, amount));
    }

    private static void offerPayment(Party offerer, double due, double paid) {
        inDatabase(wrapper -> {
            int offererId = idOf(wrapper, offerer);
            Assertions.assertEquals(1, wrapper.freeholdContractOfferPaymentMapper().insertPayment(REGION, WORLD_ID,
                    offererId, 0, LocalDateTime.now().plusDays(1), due, null));
            wrapper.freeholdContractOfferPaymentMapper().updatePayment(REGION, WORLD_ID, offererId, paid);
        });
    }

    private static List<Party> offerers() {
        try (SqlSessionWrapper wrapper = database.openSession()) {
            return wrapper.freeholdContractOfferMapper().selectByRegion(REGION, WORLD_ID).stream()
                    .map(FreeholdContractOfferEntity::offerer).toList();
        }
    }

    private static List<String> refunds() {
        return query("""
                SELECT CONCAT(p.playerUuid, ' ', r.placedBy, ' ', r.amount)
                FROM PendingRefund r
                JOIN PersonalParty p ON p.partyId = r.buyerPartyId
                """);
    }

    private static List<String> refundTo(UUID player, int amount) {
        return List.of(player + " " + player + " " + amount);
    }

    // --- Titles, leases and authority ---

    @Test
    void title_passes_withoutAChangeOfTerms() {
        freehold(REGION, COUNCIL, FIRM);

        Assertions.assertEquals(new Succession(true, false, false, false), succeed());

        Assertions.assertEquals(PROPRIETOR, contract().titleHolderParty());
        Assertions.assertEquals(COUNCIL, contract().authority());
        Assertions.assertEquals(100.0, contract().price());
        Assertions.assertEquals(List.of(BOSS.toString()), query("""
                SELECT p.playerUuid FROM FreeholdHistory h JOIN PersonalParty p ON p.partyId = h.buyerPartyId
                WHERE h.eventType = 'SET_TITLEHOLDER' ORDER BY h.historyId DESC LIMIT 1
                """));
    }

    @Test
    void anotherPartysTitle_isLeftAlone() {
        freehold(REGION, COUNCIL, STEVE);

        Assertions.assertEquals(Succession.NOTHING, succeed());

        Assertions.assertEquals(STEVE, contract().titleHolderParty());
    }

    @Test
    void lease_passes_andTheTenantKeepsTheirTerms() {
        Assertions.assertTrue(logic.createLeasehold(REGION, WORLD_ID, 25.0, 3600, 3, FIRM));
        UUID tenant = UUID.randomUUID();
        Assertions.assertInstanceOf(RealtyBackend.RentResult.Success.class, logic.rentRegion(REGION, WORLD_ID, tenant));

        Assertions.assertEquals(new Succession(false, true, false, false), succeed());

        try (SqlSessionWrapper wrapper = database.openSession()) {
            var lease = wrapper.leaseholdContractMapper().selectByRegion(REGION, WORLD_ID);
            Assertions.assertEquals(PROPRIETOR, lease.landlord());
            Assertions.assertEquals(tenant, lease.tenantId());
            Assertions.assertEquals(25.0, lease.price());
        }
        Assertions.assertEquals(List.of(BOSS.toString()), query("""
                SELECT p.playerUuid FROM LeaseholdHistory h JOIN PersonalParty p ON p.partyId = h.landlordPartyId
                WHERE h.eventType = 'SET_LANDLORD'
                """));
    }

    @Test
    void authority_passes() {
        freehold(REGION, FIRM, STEVE);

        Assertions.assertEquals(new Succession(false, false, true, false), succeed());

        Assertions.assertEquals(PROPRIETOR, contract().authority());
        Assertions.assertEquals(STEVE, contract().titleHolderParty());
    }

    @Test
    void authorityLevy_passes_unlessTheProprietorHasOne() {
        inDatabase(wrapper -> wrapper.levyChoiceMapper().upsertAuthorityLevy(idOf(wrapper, FIRM), "firms", null));
        logic.succeedPartyElsewhere(FIRM, PROPRIETOR);
        Assertions.assertEquals("firms", levyOf(PROPRIETOR));

        inDatabase(wrapper -> wrapper.levyChoiceMapper().upsertAuthorityLevy(idOf(wrapper, FIRM), "later", null));
        logic.succeedPartyElsewhere(FIRM, PROPRIETOR);

        Assertions.assertEquals("firms", levyOf(PROPRIETOR));
        Assertions.assertNull(levyOf(FIRM));
    }

    private static String levyOf(Party authority) {
        try (SqlSessionWrapper wrapper = database.openSession()) {
            return wrapper.levyChoiceMapper().selectAuthorityLevy(idOf(wrapper, authority));
        }
    }

    // --- Fees and refunds ---

    private static void standingFee(Party recipient, double percent) {
        inDatabase(wrapper -> wrapper.regionFeeMapper().upsert(regionId(wrapper), idOf(wrapper, recipient),
                FeeSide.SELLER, percent, "titleholder", EMPLOYEE, true));
    }

    private static List<RegionFeeEntity> standingFees() {
        try (SqlSessionWrapper wrapper = database.openSession()) {
            return wrapper.regionFeeMapper().selectByRegion(regionId(wrapper));
        }
    }

    @Test
    void standingFee_passes_stillApproved() {
        freehold(REGION, COUNCIL, FIRM);
        standingFee(FIRM, 5);

        succeed();

        RegionFeeEntity fee = standingFees().getFirst();
        Assertions.assertEquals(partyId(BOSS), fee.recipientPartyId());
        Assertions.assertEquals(5, fee.percent());
        Assertions.assertTrue(fee.approved());
    }

    @Test
    void standingFee_isRemoved_whereTheProprietorHasTheirOwn() {
        freehold(REGION, COUNCIL, STEVE);
        standingFee(FIRM, 5);
        standingFee(PROPRIETOR, 2);

        succeed();

        Assertions.assertEquals(List.of(2.0), standingFees().stream().map(RegionFeeEntity::percent).toList());
    }

    private static void feeLine(String status, int amount) {
        inDatabase(wrapper -> idOf(wrapper, FIRM));
        update("""
                INSERT INTO SaleFee (saleKind, regionName, worldId, buyerPartyId, placedBy, lineKind, source,
                                     recipientPartyId, side, percent, amount, status, completedAt, attempts,
                                     lastAttemptAt)
                SELECT 'buy', 'plot', '%s', partyId, '%s', 'proceeds', 'proceeds', partyId, 'SELLER', 100, %d, '%s',
                       NOW() - INTERVAL 1 DAY, 5, NOW() - INTERVAL 1 DAY
                FROM AccountParty WHERE accountId = 77
                """.formatted(WORLD_ID, EMPLOYEE, amount, status));
    }

    private static List<String> feeLinesOf(int partyId) {
        return query("SELECT CONCAT(status, ' ', attempts) FROM SaleFee WHERE recipientPartyId = " + partyId
                + " ORDER BY saleFeeId");
    }

    @Test
    void unpaidFeeLines_pass_andAreTriedAfresh() {
        feeLine("locked", 10);
        feeLine("failed", 20);

        logic.succeedPartyElsewhere(FIRM, PROPRIETOR);

        // The attempts were spent on an account that could not be paid.
        Assertions.assertEquals(List.of("locked 0", "failed 0"), feeLinesOf(partyId(BOSS)));
    }

    @Test
    void payingLine_isLeftAlone() {
        feeLine("paying", 10);
        feeLine("paid", 20);

        logic.succeedPartyElsewhere(FIRM, PROPRIETOR);

        Assertions.assertEquals(List.of(), feeLinesOf(partyId(BOSS)));
        Assertions.assertEquals(List.of(FIRM), logic.listBusinessAccountsInUse(), "so the next run finds it");
    }

    @Test
    void pendingRefund_passes_andOneBeingPaidIsLeftAlone() {
        inDatabase(wrapper -> {
            int firm = idOf(wrapper, FIRM);
            wrapper.pendingRefundMapper().insert(firm, EMPLOYEE, 30, REGION, WORLD_ID, "bid-expired");
            wrapper.pendingRefundMapper().insert(firm, EMPLOYEE, 40, REGION, WORLD_ID, "bid-expired");
        });
        update("UPDATE PendingRefund SET status = 'paying' WHERE amount = 40");
        update("UPDATE PendingRefund SET attempts = 5 WHERE amount = 30");

        logic.succeedPartyElsewhere(FIRM, PROPRIETOR);

        Assertions.assertEquals(refundTo(BOSS, 30), refunds());
        Assertions.assertEquals(List.of("0"), query("SELECT attempts FROM PendingRefund WHERE amount = 30"));
        Assertions.assertEquals(List.of(FIRM), logic.listBusinessAccountsInUse());
    }

    // --- Purchases ---

    @Test
    void openBids_areWithdrawn() {
        freehold(REGION, COUNCIL, STEVE);
        auction(UUID.randomUUID());
        bid(ANNA, 10);
        bid(FIRM, 20);

        succeed();

        Assertions.assertEquals(List.of(ANNA), logic.listActiveAuctions().stream()
                .map(active -> active.highestBid().bidder()).toList());
    }

    @Test
    void firmsOwnLowerBid_isNotTheRunnerUp() {
        freehold(REGION, COUNCIL, STEVE);
        auction(UUID.randomUUID());
        bid(ANNA, 10);
        bid(FIRM, 20);
        bid(STEVE, 30);
        bid(FIRM, 40);
        update("DELETE FROM FreeholdContractBid WHERE bidPrice = 30");
        bidPayment(FIRM, 44, 15);

        succeed();

        Assertions.assertEquals(ANNA, currentBidPayment().bidder());
        Assertions.assertEquals(0, currentBidPayment().currentPayment());
        Assertions.assertEquals(refundTo(BOSS, 15), refunds());
        Assertions.assertEquals(List.of("10"), query("SELECT bidPrice FROM FreeholdContractBid"));
    }

    @Test
    void wonAuction_withNobodyElse_ends() {
        freehold(REGION, COUNCIL, STEVE);
        auction(UUID.randomUUID());
        bid(FIRM, 20);
        bidPayment(FIRM, 20, 0);

        succeed();

        Assertions.assertEquals(List.of(), logic.listActiveAuctions());
        Assertions.assertEquals(List.of(), refunds());
        Assertions.assertEquals(List.of(), logic.regionsNaming(FIRM));
    }

    @Test
    void offers_areWithdrawn_andOtherPeoplesStay() {
        freehold(REGION, COUNCIL, STEVE);
        offer(FIRM, 20);
        offer(ANNA, 10);

        succeed();

        Assertions.assertEquals(List.of(ANNA), offerers());
    }

    @Test
    void acceptedOffer_isWithdrawn_andRefundedToTheProprietor() {
        freehold(REGION, COUNCIL, STEVE);
        offer(FIRM, 20);
        offerPayment(FIRM, 22, 5);

        succeed();

        Assertions.assertEquals(List.of(), offerers());
        Assertions.assertEquals(refundTo(BOSS, 5), refunds());
    }

    @Test
    void pendingInstalment_waits() {
        freehold(REGION, FIRM, STEVE);
        offer(FIRM, 20);
        offerPayment(FIRM, 22, 5);
        update("UPDATE FreeholdContractOfferPayment SET pendingPayment = 3, pendingSince = NOW()");

        Assertions.assertEquals(Succession.NOTHING, succeed());

        Assertions.assertEquals(FIRM, contract().authority());
        Assertions.assertEquals(List.of(FIRM), offerers());
        Assertions.assertEquals(List.of(new RegionRef(REGION, WORLD_ID)), logic.regionsNaming(FIRM));
    }

    @Test
    void aPurchasePaidInFull_waitsToBeFinished() {
        freehold(REGION, COUNCIL, STEVE);
        auction(UUID.randomUUID());
        bid(FIRM, 20);
        bidPayment(FIRM, 20, 20);

        Assertions.assertEquals(Succession.NOTHING, succeed());

        Assertions.assertEquals(FIRM, currentBidPayment().bidder());
    }

    @Test
    void withoutAHoldingAccount_aPartPaidPurchaseWaits() {
        freehold(REGION, COUNCIL, STEVE);
        offer(FIRM, 20);
        offerPayment(FIRM, 22, 5);
        holdingAvailable = false;

        Assertions.assertEquals(Succession.NOTHING, succeed());
        Assertions.assertEquals(List.of(FIRM), offerers());

        holdingAvailable = true;
        succeed();
        Assertions.assertEquals(List.of(), offerers());
    }

    @Test
    void proprietorsOwnPurchases_onThePlotTheyReceive_areWithdrawn() {
        freehold(REGION, COUNCIL, FIRM);
        offer(PROPRIETOR, 20);
        offerPayment(PROPRIETOR, 22, 7);

        succeed();

        Assertions.assertEquals(PROPRIETOR, contract().titleHolderParty());
        Assertions.assertEquals(List.of(), offerers());
        Assertions.assertEquals(refundTo(BOSS, 7), refunds());
    }

    @Test
    void proprietorsOwnPurchase_fromSomeoneElse_goesOn() {
        freehold(REGION, FIRM, STEVE);
        offer(PROPRIETOR, 20);

        succeed();

        Assertions.assertEquals(List.of(PROPRIETOR), offerers());
    }

    @Test
    void proprietorsInstalmentUnderWay_keepsTheTitleWithTheFirm() {
        freehold(REGION, COUNCIL, FIRM);
        offer(PROPRIETOR, 20);
        offerPayment(PROPRIETOR, 22, 5);
        update("UPDATE FreeholdContractOfferPayment SET pendingPayment = 3, pendingSince = NOW()");

        Assertions.assertEquals(Succession.NOTHING, succeed());

        Assertions.assertEquals(FIRM, contract().titleHolderParty());
    }

    @Test
    void priceAndOffersStay() {
        freehold(REGION, COUNCIL, FIRM);
        offer(STEVE, 20);

        succeed();

        Assertions.assertEquals(100.0, contract().price());
        Assertions.assertEquals(List.of(STEVE), offerers());
    }

    // --- Access entries ---

    @Test
    void accessEntries_areDeleted_onAnyPlot() {
        freehold(REGION, COUNCIL, STEVE);
        logic.addPlotAccess(REGION, WORLD_ID, FIRM, "", null);
        logic.addPlotAccess(REGION, WORLD_ID, FIRM, "Architect", null);
        logic.addPlotAccess(REGION, WORLD_ID, COUNCIL, "", null);
        logic.recordAccessMembers(REGION, WORLD_ID, Set.of(EMPLOYEE), Set.of());

        Assertions.assertEquals(new Succession(false, false, false, true), succeed());

        Assertions.assertEquals(List.of(42), logic.plotAccess(REGION, WORLD_ID).entries().stream()
                .map(PlotAccessEntity::accountId).toList());
        Assertions.assertEquals(Set.of(EMPLOYEE), logic.plotAccess(REGION, WORLD_ID).recorded(),
                "the sync takes them out of WorldGuard, so it must still know them");
    }

    // --- Finding what to pass on ---

    @Test
    void accountsInUse_areBusinessAccountsThatSomethingNames() {
        Party.Account other = new Party.Account(78, AccountKind.BUSINESS);
        freehold(REGION, COUNCIL, FIRM);
        logic.addPlotAccess(REGION, WORLD_ID, other, "", null);
        inDatabase(wrapper -> idOf(wrapper, new Party.Account(79, AccountKind.BUSINESS)));

        Assertions.assertEquals(List.of(FIRM, other), logic.listBusinessAccountsInUse());
    }

    @Test
    void regionsNaming_findsEachPlaceOnce() {
        freehold("titled", FIRM, FIRM);
        freehold("authority", FIRM, STEVE);
        Assertions.assertTrue(logic.createLeasehold("let", WORLD_ID, 25.0, 3600, 3, FIRM));
        freehold("other", COUNCIL, STEVE);
        freehold(REGION, COUNCIL, STEVE);
        logic.addPlotAccess(REGION, WORLD_ID, FIRM, "", null);

        Assertions.assertEquals(Set.of("titled", "authority", "let", REGION),
                Set.copyOf(logic.regionsNaming(FIRM).stream().map(RegionRef::regionId).toList()));
        Assertions.assertEquals(4, logic.regionsNaming(FIRM).size());
    }

    @Test
    void groupOnTheAccount_isLeftAlone() {
        Assertions.assertInstanceOf(RealtyBackend.MapGroupResult.Created.class, logic.mapGroup("builders", FIRM));
        Party group = Party.group("builders", 77, AccountKind.BUSINESS);
        freehold(REGION, COUNCIL, group);

        Assertions.assertEquals(List.of(), logic.listBusinessAccountsInUse());
        Assertions.assertEquals(Succession.NOTHING, succeed());
        Assertions.assertEquals(group, contract().titleHolderParty());
    }

    @Test
    void twice_changesNothing() {
        freehold(REGION, FIRM, FIRM);
        standingFee(FIRM, 5);
        logic.addPlotAccess(REGION, WORLD_ID, FIRM, "", null);

        Assertions.assertEquals(new Succession(true, false, true, true), succeed());
        Assertions.assertEquals(Succession.NOTHING, succeed());
        logic.succeedPartyElsewhere(FIRM, PROPRIETOR);

        Assertions.assertEquals(List.of(), logic.regionsNaming(FIRM));
        Assertions.assertEquals(List.of(), logic.listBusinessAccountsInUse());
        Assertions.assertEquals(List.of("1"),
                query("SELECT COUNT(*) FROM FreeholdHistory WHERE eventType = 'SET_TITLEHOLDER'"));
    }
}
