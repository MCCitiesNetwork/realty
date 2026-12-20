package io.github.md5sha256.realty.database;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.ActorContext;
import io.github.md5sha256.realty.api.HistoryEventType;
import io.github.md5sha256.realty.api.LeaseholdModificationStatus;
import io.github.md5sha256.realty.api.LeaseholdRoles;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.RealtyBackend.AcceptOfferResult;
import io.github.md5sha256.realty.api.RealtyBackend.BidResult;
import io.github.md5sha256.realty.api.RealtyBackend.CreateAuctionResult;
import io.github.md5sha256.realty.api.RealtyBackend.ExpiredBidPayment;
import io.github.md5sha256.realty.api.RealtyBackend.ExpiredOfferPayment;
import io.github.md5sha256.realty.api.RealtyBackend.ListResult;
import io.github.md5sha256.realty.api.RealtyBackend.OfferResult;
import io.github.md5sha256.realty.api.RealtyBackend.PayBidResult;
import io.github.md5sha256.realty.api.RealtyBackend.PayOfferResult;
import io.github.md5sha256.realty.api.RealtyBackend.RegionInfo;
import io.github.md5sha256.realty.database.entity.FreeholdContractBidPaymentEntity;
import io.github.md5sha256.realty.database.entity.FreeholdContractOfferPaymentEntity;
import io.github.md5sha256.realty.database.entity.HistoryEntry;
import io.github.md5sha256.realty.database.entity.InboundOfferView;
import io.github.md5sha256.realty.database.entity.LeaseholdContractEntity;
import io.github.md5sha256.realty.database.entity.LeaseholdHistoryEntity;
import io.github.md5sha256.realty.database.entity.LeaseholdModificationView;
import org.apache.ibatis.session.SqlSession;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

class RealtyBackendImplTest extends AbstractDatabaseTest {

    private static final UUID WORLD_ID = UUID.randomUUID();
    private static final UUID AUTHORITY = UUID.randomUUID();
    private static final UUID PLAYER_A = UUID.randomUUID();
    private static final UUID PLAYER_B = UUID.randomUUID();
    private static final UUID PLAYER_C = UUID.randomUUID();

    private static final Party GOV = Party.account(42, AccountKind.GOVERNMENT);
    private static final ActorContext MANAGER = new ActorContext(PLAYER_A, Set.of(GOV), Set.of(), false);

    private static final AtomicInteger REGION_COUNTER = new AtomicInteger();

    private static String uniqueRegionId() {
        return "region_" + REGION_COUNTER.incrementAndGet();
    }

    private static void createFreeholdRegion(String regionId, UUID worldId, UUID authority, UUID titleHolder) {
        boolean created = logic.createFreehold(regionId, worldId, 1000.0, Party.personal(authority), titleHolder);
        Assertions.assertTrue(created, "Expected freehold region to be created");
        openToOffers(regionId, worldId);
    }

    private static void createAuctionOnRegion(String regionId, UUID worldId) {
        logic.createAuction(regionId, worldId, ActorContext.player(AUTHORITY, false), 3600, 3600, 100.0, 10.0);
    }

    private static void insertBidPaymentWithDeadline(String regionId, UUID worldId, UUID bidderId,
                                                      LocalDateTime deadline) {
        try (SqlSessionWrapper wrapper = database.openSession();
             SqlSession session = wrapper.session()) {
            // Owes the bid's price, as a payment with no fees does.
            double price = wrapper.freeholdContractBidMapper().selectHighestBid(regionId, worldId).bidAmount();
            wrapper.freeholdContractBidPaymentMapper().insertPayment(regionId, worldId, partyId(wrapper, bidderId), 0, deadline, price);
            session.commit();
        }
    }

    private static void expireBidPayment(String regionId) {
        try (SqlSessionWrapper wrapper = database.openSession();
             SqlSession session = wrapper.session();
             java.sql.PreparedStatement statement = session.getConnection().prepareStatement("""
                     UPDATE FreeholdContractBidPayment
                     SET paymentDeadline = NOW() - INTERVAL 1 DAY
                     WHERE realtyRegionId = (SELECT realtyRegionId FROM RealtyRegion WHERE worldGuardRegionId = ?)
                     """)) {
            statement.setString(1, regionId);
            Assertions.assertEquals(1, statement.executeUpdate());
            session.commit();
        } catch (java.sql.SQLException ex) {
            throw new AssertionError(ex);
        }
    }

    private static void applyPartialBidPayment(String regionId, UUID worldId, UUID bidderId, double amount) {
        try (SqlSessionWrapper wrapper = database.openSession();
             SqlSession session = wrapper.session()) {
            wrapper.freeholdContractBidPaymentMapper().updatePayment(regionId, worldId, partyId(wrapper, bidderId), amount);
            session.commit();
        }
    }

    private static void insertOfferPaymentWithDeadline(String regionId, UUID worldId, UUID offererId,
                                                        LocalDateTime deadline) {
        try (SqlSessionWrapper wrapper = database.openSession();
             SqlSession session = wrapper.session()) {
            // Owes the offer's price, as a payment with no fees does.
            double price = wrapper.freeholdContractOfferMapper().selectByOfferer(regionId, worldId, partyId(wrapper, offererId)).offerPrice();
            wrapper.freeholdContractOfferPaymentMapper().insertPayment(regionId, worldId, partyId(wrapper, offererId), 0, deadline,
                    price, null);
            session.commit();
        }
    }

    private static void applyPartialOfferPayment(String regionId, UUID worldId, UUID offererId, double amount) {
        try (SqlSessionWrapper wrapper = database.openSession();
             SqlSession session = wrapper.session()) {
            wrapper.freeholdContractOfferPaymentMapper().updatePayment(regionId, worldId, partyId(wrapper, offererId), amount);
            session.commit();
        }
    }

    private static void placeAndAcceptOffer(String regionId, UUID worldId, UUID offererId, double price) {
        OfferResult offerResult = logic.placeOffer(regionId, worldId, ActorContext.player(offererId, false), price, false);
        Assertions.assertInstanceOf(OfferResult.Success.class, offerResult);
        AcceptOfferResult acceptResult = logic.acceptOffer(regionId, worldId, ActorContext.player(AUTHORITY, false), offererId);
        Assertions.assertInstanceOf(AcceptOfferResult.Success.class, acceptResult);
    }

    // --- CreateFreehold ---

    @Nested
    @DisplayName("createFreehold")
    class CreateFreehold {

        @Test
        @DisplayName("succeeds for a new region")
        void succeeds() {
            String regionId = uniqueRegionId();
            boolean result = logic.createFreehold(regionId, WORLD_ID, 500.0, Party.personal(AUTHORITY), PLAYER_A);
            Assertions.assertTrue(result);

            RegionInfo info = logic.getRegionInfo(regionId, WORLD_ID);
            Assertions.assertNotNull(info.freehold());
        }

        @Test
        @DisplayName("returns false for duplicate region")
        void duplicateRegion() {
            String regionId = uniqueRegionId();
            logic.createFreehold(regionId, WORLD_ID, 500.0, Party.personal(AUTHORITY), PLAYER_A);

            boolean second = logic.createFreehold(regionId, WORLD_ID, 800.0, Party.personal(AUTHORITY), PLAYER_B);
            Assertions.assertFalse(second);
        }

        @Test
        @DisplayName("succeeds with null titleholder (for freehold)")
        void succeedsWithNullTitleHolder() {
            String regionId = uniqueRegionId();
            boolean result = logic.createFreehold(regionId, WORLD_ID, 500.0, Party.personal(AUTHORITY), (Party) null);
            Assertions.assertTrue(result);

            RegionInfo info = logic.getRegionInfo(regionId, WORLD_ID);
            Assertions.assertNotNull(info.freehold());
            Assertions.assertNull(info.freehold().titleHolderId());
        }
    }

    // --- CreateLeasehold ---

    @Nested
    @DisplayName("createLeasehold")
    class CreateLeasehold {

        @Test
        @DisplayName("succeeds for a new region")
        void succeeds() {
            String regionId = uniqueRegionId();
            boolean result = logic.createLeasehold(regionId, WORLD_ID, 200.0, 86400, 5, Party.personal(PLAYER_A));
            Assertions.assertTrue(result);

            RegionInfo info = logic.getRegionInfo(regionId, WORLD_ID);
            Assertions.assertNotNull(info.leasehold());
        }

        @Test
        @DisplayName("returns false for duplicate region")
        void duplicateRegion() {
            String regionId = uniqueRegionId();
            logic.createFreehold(regionId, WORLD_ID, 500.0, Party.personal(AUTHORITY), PLAYER_A);

            boolean second = logic.createLeasehold(regionId, WORLD_ID, 200.0, 86400, 5, Party.personal(PLAYER_B));
            Assertions.assertFalse(second);
        }

        @Test
        @DisplayName("succeeds with null tenant (for rent)")
        void succeedsWithNullTenant() {
            String regionId = uniqueRegionId();
            boolean result = logic.createLeasehold(regionId, WORLD_ID, 200.0, 86400, 5, Party.personal(PLAYER_A));
            Assertions.assertTrue(result);

            RegionInfo info = logic.getRegionInfo(regionId, WORLD_ID);
            Assertions.assertNotNull(info.leasehold());
            Assertions.assertNull(info.leasehold().tenantId());
        }
    }

    // --- Unrent refund (early lease termination) ---

    @Nested
    @DisplayName("unrentRegion refund")
    class UnrentRefund {

        @Test
        @DisplayName("refund never exceeds one period, even after many renewals")
        void renewThenUnrentIsClampedToOnePeriod() {
            String regionId = uniqueRegionId();
            // price 200 per period, 1-day period, up to 5 renewals.
            logic.createLeasehold(regionId, WORLD_ID, 200.0, 86400, 5, Party.personal(PLAYER_A));
            logic.rentRegion(regionId, WORLD_ID, PLAYER_B);

            // Each renewal pushes endDate out by another period without re-escrowing.
            for (int i = 0; i < 5; i++) {
                logic.renewLeasehold(regionId, WORLD_ID, PLAYER_B);
            }

            RealtyBackend.UnrentResult result = logic.unrentRegion(regionId, WORLD_ID, PLAYER_B);
            RealtyBackend.UnrentResult.Success success =
                    Assertions.assertInstanceOf(RealtyBackend.UnrentResult.Success.class, result);

            // Pre-fix this returned price * (1 + renewals) = 1200.0, draining the landlord.
            // The refund must be clamped to a single period's price.
            Assertions.assertTrue(success.refund() <= 200.0 + 0.01,
                    "Refund must not exceed one period's price, was " + success.refund());
        }
    }

    // --- Leasehold modifications ---

    @Nested
    @DisplayName("modifications")
    class Modifications {

        @Test
        @DisplayName("a landlord proposal is active and applies on the tenant's next renewal")
        void landlordProposalAppliesOnRenew() {
            String regionId = uniqueRegionId();
            logic.createLeasehold(regionId, WORLD_ID, 200.0, 86400, 5, Party.personal(PLAYER_A));
            logic.rentRegion(regionId, WORLD_ID, PLAYER_B);

            RealtyBackend.ProposeModificationResult proposal = logic.proposeModification(
                    regionId, WORLD_ID, ActorContext.player(PLAYER_A, false), 300.0, null, null);
            RealtyBackend.ProposeModificationResult.Success success =
                    Assertions.assertInstanceOf(RealtyBackend.ProposeModificationResult.Success.class, proposal);
            Assertions.assertTrue(success.active(), "Landlord proposal should be active");

            // Price is unchanged until the tenant renews.
            Assertions.assertEquals(200.0, logic.getLeaseholdContract(regionId, WORLD_ID).price());

            RealtyBackend.RenewLeaseholdResult renew = logic.renewLeasehold(regionId, WORLD_ID, PLAYER_B);
            RealtyBackend.RenewLeaseholdResult.Success renewed =
                    Assertions.assertInstanceOf(RealtyBackend.RenewLeaseholdResult.Success.class, renew);
            Assertions.assertEquals(300.0, renewed.price(), "Renewal should charge the new price");
            Assertions.assertEquals(300.0, logic.getLeaseholdContract(regionId, WORLD_ID).price());
        }

        @Test
        @DisplayName("a tenant proposal only applies after the landlord accepts it")
        void tenantProposalRequiresAccept() {
            String regionId = uniqueRegionId();
            logic.createLeasehold(regionId, WORLD_ID, 200.0, 86400, 5, Party.personal(PLAYER_A));
            logic.rentRegion(regionId, WORLD_ID, PLAYER_B);

            RealtyBackend.ProposeModificationResult proposal = logic.proposeModification(
                    regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 150.0, null, null);
            RealtyBackend.ProposeModificationResult.Success success =
                    Assertions.assertInstanceOf(RealtyBackend.ProposeModificationResult.Success.class, proposal);
            Assertions.assertFalse(success.active(), "Tenant proposal must await the landlord");

            // Renewing before acceptance keeps the old price.
            RealtyBackend.RenewLeaseholdResult beforeAccept = logic.renewLeasehold(regionId, WORLD_ID, PLAYER_B);
            Assertions.assertEquals(200.0,
                    ((RealtyBackend.RenewLeaseholdResult.Success) beforeAccept).price());

            Assertions.assertInstanceOf(RealtyBackend.ResolveModificationResult.Success.class,
                    logic.acceptModification(regionId, WORLD_ID, ActorContext.player(PLAYER_A, false)));

            RealtyBackend.RenewLeaseholdResult afterAccept = logic.renewLeasehold(regionId, WORLD_ID, PLAYER_B);
            Assertions.assertEquals(150.0,
                    ((RealtyBackend.RenewLeaseholdResult.Success) afterAccept).price());
        }

        @Test
        @DisplayName("inbox lists tenant proposals awaiting the landlord; outbox lists the proposer's own")
        void inboxAndOutbox() {
            String regionId = uniqueRegionId();
            logic.createLeasehold(regionId, WORLD_ID, 200.0, 86400, 5, Party.personal(PLAYER_A));
            logic.rentRegion(regionId, WORLD_ID, PLAYER_B);
            logic.proposeModification(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 150.0, null, null);

            // Landlord (PLAYER_A) sees it in their inbox; tenant (PLAYER_B) sees it in their outbox.
            Assertions.assertEquals(1, logic.listModificationsAwaitingLandlord(Set.of(Party.personal(PLAYER_A))).size());
            Assertions.assertEquals(1, logic.listPendingModificationsByProposer(PLAYER_B).size());
            // The tenant has nothing awaiting them as a landlord; the landlord proposed nothing.
            Assertions.assertTrue(logic.listModificationsAwaitingLandlord(Set.of(Party.personal(PLAYER_B))).isEmpty());
            Assertions.assertTrue(logic.listPendingModificationsByProposer(PLAYER_A).isEmpty());

            // Once the landlord rejects it, both listings clear.
            logic.rejectModification(regionId, WORLD_ID, ActorContext.player(PLAYER_A, false));
            Assertions.assertTrue(logic.listModificationsAwaitingLandlord(Set.of(Party.personal(PLAYER_A))).isEmpty());
            Assertions.assertTrue(logic.listPendingModificationsByProposer(PLAYER_B).isEmpty());
        }

        @Test
        @DisplayName("a stranger cannot propose a modification")
        void strangerCannotPropose() {
            String regionId = uniqueRegionId();
            logic.createLeasehold(regionId, WORLD_ID, 200.0, 86400, 5, Party.personal(PLAYER_A));
            logic.rentRegion(regionId, WORLD_ID, PLAYER_B);

            Assertions.assertInstanceOf(RealtyBackend.ProposeModificationResult.NotAuthorized.class,
                    logic.proposeModification(regionId, WORLD_ID, ActorContext.player(PLAYER_C, false), 300.0, null, null));
        }

        /** A lease of PLAYER_A's with 5 extensions, rented by PLAYER_B, who has proposed these terms. */
        private String tenantProposal(Double price, Integer maxExtensions) {
            return tenantProposal(5, price, maxExtensions);
        }

        /** As above, for a lease with {@code leaseMaxExtensions} extensions (-1 for unlimited). */
        private String tenantProposal(int leaseMaxExtensions, Double price, Integer maxExtensions) {
            String regionId = uniqueRegionId();
            logic.createLeasehold(regionId, WORLD_ID, 200.0, 86400, leaseMaxExtensions, Party.personal(PLAYER_A));
            logic.rentRegion(regionId, WORLD_ID, PLAYER_B);
            Assertions.assertInstanceOf(RealtyBackend.ProposeModificationResult.Success.class,
                    logic.proposeModification(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false),
                            price, null, maxExtensions));
            return regionId;
        }

        @Test
        @DisplayName("accepting a proposal above the cap is refused and leaves it pending")
        void acceptAboveCapIsRefusedAndStaysPending() {
            String regionId = tenantProposal(null, 8);

            Assertions.assertEquals(new RealtyBackend.ResolveModificationResult.AboveExtensionCap(5, 8),
                    logic.acceptModification(regionId, WORLD_ID, ActorContext.player(PLAYER_A, false), 5));
            Assertions.assertEquals(1,
                    logic.listModificationsAwaitingLandlord(Set.of(Party.personal(PLAYER_A))).stream()
                            .filter(view -> view.worldGuardRegionId().equals(regionId))
                            .count());
        }

        @Test
        @DisplayName("accepting a proposal at the cap succeeds")
        void acceptAtCapSucceeds() {
            String regionId = tenantProposal(null, 5);
            Assertions.assertInstanceOf(RealtyBackend.ResolveModificationResult.Success.class,
                    logic.acceptModification(regionId, WORLD_ID, ActorContext.player(PLAYER_A, false), 5));
        }

        @Test
        @DisplayName("no cap accepts any count")
        void nullCapAcceptsAnyCount() {
            String regionId = tenantProposal(null, 8);
            Assertions.assertInstanceOf(RealtyBackend.ResolveModificationResult.Success.class,
                    logic.acceptModification(regionId, WORLD_ID, ActorContext.player(PLAYER_A, false), null));
        }

        @Test
        @DisplayName("a proposal that lowers a lease above the cap is accepted")
        void loweringALeaseAboveTheCapIsAccepted() {
            String regionId = tenantProposal(20, null, 10);
            Assertions.assertInstanceOf(RealtyBackend.ResolveModificationResult.Success.class,
                    logic.acceptModification(regionId, WORLD_ID, ActorContext.player(PLAYER_A, false), 5));
        }

        @Test
        @DisplayName("a proposal that lowers an unlimited lease is accepted")
        void loweringAnUnlimitedLeaseIsAccepted() {
            String regionId = tenantProposal(-1, null, 10);
            Assertions.assertInstanceOf(RealtyBackend.ResolveModificationResult.Success.class,
                    logic.acceptModification(regionId, WORLD_ID, ActorContext.player(PLAYER_A, false), 5));
        }

        @Test
        @DisplayName("a proposal that raises a lease already above the cap is refused")
        void raisingALeaseAboveTheCapIsRefused() {
            String regionId = tenantProposal(20, null, 21);
            Assertions.assertEquals(new RealtyBackend.ResolveModificationResult.AboveExtensionCap(5, 21),
                    logic.acceptModification(regionId, WORLD_ID, ActorContext.player(PLAYER_A, false), 5));
        }

        @Test
        @DisplayName("a proposal replaced after it was read is not resolved")
        void replacedProposalIsNotResolved() {
            String regionId = uniqueRegionId();
            logic.createLeasehold(regionId, WORLD_ID, 200.0, 86400, 5, Party.personal(PLAYER_A));
            logic.rentRegion(regionId, WORLD_ID, PLAYER_B);
            RealtyBackend.ProposeModificationResult.Success first = Assertions.assertInstanceOf(
                    RealtyBackend.ProposeModificationResult.Success.class,
                    logic.proposeModification(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false),
                            null, null, 3));
            // The tenant replaces it, which supersedes the first row.
            logic.proposeModification(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), null, null, 4);

            try (SqlSessionWrapper wrapper = database.openSession()) {
                Assertions.assertEquals(0, wrapper.leaseholdModificationMapper().resolveAwaitingLandlord(
                        first.modificationId(), LeaseholdModificationStatus.ACTIVE));
            }
        }

        @Test
        @DisplayName("a proposal that leaves extensions unchanged ignores the cap")
        void proposalWithoutExtensionsIgnoresCap() {
            String regionId = tenantProposal(150.0, null);
            Assertions.assertInstanceOf(RealtyBackend.ResolveModificationResult.Success.class,
                    logic.acceptModification(regionId, WORLD_ID, ActorContext.player(PLAYER_A, false), 0));
        }
    }

    // --- Termination ---

    @Nested
    @DisplayName("termination")
    class Termination {

        @Test
        @DisplayName("scheduling a termination blocks extension and is honoured by the sweep")
        void scheduleBlocksExtensionAndSweepEndsLease() {
            String regionId = uniqueRegionId();
            logic.createLeasehold(regionId, WORLD_ID, 200.0, 3600, 5, Party.personal(PLAYER_A));
            logic.rentRegion(regionId, WORLD_ID, PLAYER_B);

            LocalDateTime effective = LocalDateTime.now().minusMinutes(1);
            // endDate (newEndDate) half a period past the effective date → 50% refund of one period.
            LocalDateTime newEndDate = effective.plusSeconds(1800);
            RealtyBackend.TerminateLeaseholdResult terminate =
                    logic.terminateLease(regionId, WORLD_ID, newEndDate, effective, "landlord");
            Assertions.assertInstanceOf(RealtyBackend.TerminateLeaseholdResult.Success.class, terminate);

            // Extension is blocked while a termination is pending.
            Assertions.assertInstanceOf(RealtyBackend.RenewLeaseholdResult.Terminating.class,
                    logic.renewLeasehold(regionId, WORLD_ID, PLAYER_B));

            List<RealtyBackend.TerminatedLeasehold> swept = logic.clearTerminatedLeaseholds();
            Assertions.assertEquals(1, swept.size());
            RealtyBackend.TerminatedLeasehold ended = swept.get(0);
            Assertions.assertEquals(PLAYER_B, ended.tenantId());
            Assertions.assertEquals(100.0, ended.refund(), 0.5, "Refund should be half of one period");
            Assertions.assertEquals(logic.getRegionWithState(regionId, WORLD_ID).region().realtyRegionId(),
                    ended.realtyRegionId());

            // The tenant has been cleared.
            Assertions.assertNull(logic.getLeaseholdContract(regionId, WORLD_ID).tenantId());
        }

        @Test
        @DisplayName("a region's current name is read by its stable id, and follows a rename")
        void currentNameFollowsARename() {
            String regionId = uniqueRegionId();
            String renamed = uniqueRegionId();
            logic.createLeasehold(regionId, WORLD_ID, 200.0, 3600, 5, Party.personal(PLAYER_A));
            int id = logic.getRegionWithState(regionId, WORLD_ID).region().realtyRegionId();
            Assertions.assertEquals(regionId, logic.getWorldGuardRegionId(id));

            Assertions.assertInstanceOf(RealtyBackend.RenameRegionResult.Success.class,
                    logic.renameRegion(regionId, renamed, WORLD_ID, ActorContext.console()));

            Assertions.assertEquals(renamed, logic.getWorldGuardRegionId(id));
            Assertions.assertNull(logic.getWorldGuardRegionId(Integer.MAX_VALUE));
        }

        @Test
        @DisplayName("a tenant under eviction cannot unrent their way out and re-rent")
        void unrentBlockedWhileTerminating() {
            String regionId = uniqueRegionId();
            logic.createLeasehold(regionId, WORLD_ID, 200.0, 3600, 5, Party.personal(PLAYER_A));
            logic.rentRegion(regionId, WORLD_ID, PLAYER_B);

            LocalDateTime effective = LocalDateTime.now().plusDays(7);
            Assertions.assertInstanceOf(RealtyBackend.TerminateLeaseholdResult.Success.class,
                    logic.terminateLease(regionId, WORLD_ID, effective, effective, "landlord"));

            // Pre-fix this succeeded, clearing the termination along with the tenant.
            Assertions.assertInstanceOf(RealtyBackend.UnrentResult.Terminating.class,
                    logic.unrentRegion(regionId, WORLD_ID, PLAYER_B));

            LeaseholdContractEntity lease = logic.getLeaseholdContract(regionId, WORLD_ID);
            Assertions.assertEquals(PLAYER_B, lease.tenantId(), "Tenant must still be on the lease");
            Assertions.assertNotNull(lease.terminationEffectiveDate(), "Eviction must still be pending");

            // ...so the region is still occupied and cannot be re-rented.
            Assertions.assertInstanceOf(RealtyBackend.RentResult.AlreadyOccupied.class,
                    logic.rentRegion(regionId, WORLD_ID, PLAYER_B));
        }

        @Test
        @DisplayName("cannot terminate a vacant lease")
        void cannotTerminateVacant() {
            String regionId = uniqueRegionId();
            logic.createLeasehold(regionId, WORLD_ID, 200.0, 3600, 5, Party.personal(PLAYER_A));

            Assertions.assertInstanceOf(RealtyBackend.TerminateLeaseholdResult.NotOccupied.class,
                    logic.terminateLease(regionId, WORLD_ID, LocalDateTime.now().plusDays(7),
                            LocalDateTime.now().plusDays(7), "landlord"));
        }
    }

    // --- Rentable ---

    @Nested
    @DisplayName("rentable")
    class Rentable {

        @Test
        @DisplayName("a closed leasehold cannot be rented, and reopening restores it")
        void closedBlocksRent() {
            String regionId = uniqueRegionId();
            logic.createLeasehold(regionId, WORLD_ID, 200.0, 3600, 5, Party.personal(PLAYER_A));

            // Landlord closes it to new tenants.
            Assertions.assertInstanceOf(RealtyBackend.SetRentableResult.Success.class,
                    logic.setRentable(regionId, WORLD_ID, ActorContext.player(PLAYER_A, false), false));
            Assertions.assertFalse(logic.getLeaseholdContract(regionId, WORLD_ID).acceptingTenants());

            Assertions.assertInstanceOf(RealtyBackend.RentResult.NotAcceptingTenants.class,
                    logic.rentRegion(regionId, WORLD_ID, PLAYER_B));

            // Reopening lets a tenant rent again.
            Assertions.assertInstanceOf(RealtyBackend.SetRentableResult.Success.class,
                    logic.setRentable(regionId, WORLD_ID, ActorContext.player(PLAYER_A, false), true));
            Assertions.assertInstanceOf(RealtyBackend.RentResult.Success.class,
                    logic.rentRegion(regionId, WORLD_ID, PLAYER_B));
        }

        @Test
        @DisplayName("only the landlord (or an admin) can toggle rentable")
        void onlyLandlordCanToggle() {
            String regionId = uniqueRegionId();
            logic.createLeasehold(regionId, WORLD_ID, 200.0, 3600, 5, Party.personal(PLAYER_A));

            Assertions.assertInstanceOf(RealtyBackend.SetRentableResult.NotAuthorized.class,
                    logic.setRentable(regionId, WORLD_ID, ActorContext.player(PLAYER_C, false), false));
            // A no-op toggle reports NoChange (default is accepting).
            Assertions.assertInstanceOf(RealtyBackend.SetRentableResult.NoChange.class,
                    logic.setRentable(regionId, WORLD_ID, ActorContext.player(PLAYER_A, false), true));
            // Admin bypass can toggle regardless of who they are.
            Assertions.assertInstanceOf(RealtyBackend.SetRentableResult.Success.class,
                    logic.setRentable(regionId, WORLD_ID, ActorContext.player(PLAYER_C, true), false));
        }
    }

    // --- DeleteRegion ---

    @Nested
    @DisplayName("deleteRegion")
    class DeleteRegion {

        @Test
        @DisplayName("returns 1 when region exists")
        void existingRegion() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);

            int deleted = logic.deleteRegion(regionId, WORLD_ID);
            Assertions.assertEquals(1, deleted);

            RegionInfo info = logic.getRegionInfo(regionId, WORLD_ID);
            Assertions.assertNull(info.freehold());
        }

        @Test
        @DisplayName("returns 0 when region does not exist")
        void nonExistentRegion() {
            int deleted = logic.deleteRegion("nonexistent", WORLD_ID);
            Assertions.assertEquals(0, deleted);
        }

        @Test
        @DisplayName("cascades to auctions")
        void cascadesAuctions() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            createAuctionOnRegion(regionId, WORLD_ID);

            logic.deleteRegion(regionId, WORLD_ID);

            RegionInfo info = logic.getRegionInfo(regionId, WORLD_ID);
            Assertions.assertNull(info.auction());
        }
    }

    // --- GetRegionInfo ---

    @Nested
    @DisplayName("getRegionInfo")
    class GetRegionInfo {

        @Test
        @DisplayName("returns all null for unregistered region")
        void noContracts() {
            RegionInfo info = logic.getRegionInfo("nonexistent", WORLD_ID);
            Assertions.assertNull(info.freehold());
            Assertions.assertNull(info.leasehold());
            Assertions.assertNull(info.auction());
        }

        @Test
        @DisplayName("returns freehold when freehold exists")
        void withFreehold() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);

            RegionInfo info = logic.getRegionInfo(regionId, WORLD_ID);
            Assertions.assertNotNull(info.freehold());
            Assertions.assertNull(info.leasehold());
        }

        @Test
        @DisplayName("returns leasehold when rental exists")
        void withLeasehold() {
            String regionId = uniqueRegionId();
            logic.createLeasehold(regionId, WORLD_ID, 200.0, 86400, 5, Party.personal(PLAYER_A));

            RegionInfo info = logic.getRegionInfo(regionId, WORLD_ID);
            Assertions.assertNotNull(info.leasehold());
            Assertions.assertNull(info.freehold());
        }
    }

    // --- CheckRegionAuthority ---

    @Nested
    @DisplayName("checkRegionAuthority")
    class CheckRegionAuthority {

        @Test
        @DisplayName("returns true when player is title holder of freehold")
        void isTitleHolder() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);

            Assertions.assertTrue(logic.checkRegionAuthority(regionId, WORLD_ID, ActorContext.player(PLAYER_A, false)));
        }

        @Test
        @DisplayName("returns false when player is authority but not title holder of freehold")
        void isAuthorityNotTitleHolder() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);

            Assertions.assertFalse(logic.checkRegionAuthority(regionId, WORLD_ID, ActorContext.player(AUTHORITY, false)));
        }

        @Test
        @DisplayName("returns true when player is tenant of leasehold")
        void isTenant() {
            String regionId = uniqueRegionId();
            logic.createLeasehold(regionId, WORLD_ID, 200.0, 86400, 5, Party.personal(PLAYER_A));

            Assertions.assertTrue(logic.checkRegionAuthority(regionId, WORLD_ID, ActorContext.player(PLAYER_A, false)));
        }

        @Test
        @DisplayName("returns false for unrelated player")
        void unrelatedPlayer() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);

            Assertions.assertFalse(logic.checkRegionAuthority(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false)));
        }

        @Test
        @DisplayName("returns false for non-existent region")
        void noRegion() {
            Assertions.assertFalse(logic.checkRegionAuthority("nonexistent", WORLD_ID, ActorContext.player(PLAYER_A, false)));
        }
    }

    // --- ListRegions ---

    @Nested
    @DisplayName("listRegions")
    class ListRegions {

        @Test
        @DisplayName("returns empty result when no regions exist")
        void empty() {
            ListResult result = logic.listRegions(PLAYER_A, 10, 0);
            Assertions.assertEquals(0, result.totalCount());
            Assertions.assertTrue(result.owned().isEmpty());
            Assertions.assertTrue(result.authority().isEmpty());
            Assertions.assertTrue(result.landlord().isEmpty());
            Assertions.assertTrue(result.rented().isEmpty());
        }

        @Test
        @DisplayName("counts owned region for title holder")
        void ownedRegion() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);

            ListResult result = logic.listRegions(PLAYER_A, 10, 0);
            Assertions.assertEquals(1, result.ownedCount());
            Assertions.assertEquals(1, result.owned().size());
        }

        @Test
        @DisplayName("counts authority region for the freehold authority")
        void authorityRegion() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, PLAYER_A, PLAYER_B);

            ListResult result = logic.listRegions(PLAYER_A, 10, 0);
            Assertions.assertEquals(1, result.authorityCount());
            Assertions.assertEquals(0, result.landlordCount());
        }

        @Test
        @DisplayName("counts landlord region for the landlord of a lease")
        void landlordRegion() {
            String regionId = uniqueRegionId();
            logic.createLeasehold(regionId, WORLD_ID, 200.0, 86400, 5, Party.personal(PLAYER_A));

            ListResult result = logic.listRegions(PLAYER_A, 10, 0);
            Assertions.assertEquals(1, result.landlordCount());
            Assertions.assertEquals(0, result.authorityCount());
        }

        @Test
        @DisplayName("counts rented region for tenant")
        void rentedRegion() {
            String regionId = uniqueRegionId();
            logic.createLeasehold(regionId, WORLD_ID, 200.0, 86400, 5, Party.personal(PLAYER_A));
            logic.rentRegion(regionId, WORLD_ID, PLAYER_B);

            ListResult result = logic.listRegions(PLAYER_B, 10, 0);
            Assertions.assertEquals(1, result.rentedCount());
        }

        @Test
        @DisplayName("pagination limits results")
        void pagination() {
            for (int i = 0; i < 3; i++) {
                createFreeholdRegion(uniqueRegionId(), WORLD_ID, AUTHORITY, PLAYER_A);
            }

            ListResult page1 = logic.listRegions(PLAYER_A, 2, 0);
            Assertions.assertEquals(3, page1.ownedCount());
            Assertions.assertEquals(2, page1.owned().size());

            ListResult page2 = logic.listRegions(PLAYER_A, 2, 2);
            Assertions.assertEquals(1, page2.owned().size());
        }
    }

    // --- Auction ---

    @Nested
    @DisplayName("Auction (create and cancel)")
    class Auction {

        @Test
        @DisplayName("createAuction succeeds when region exists")
        void createSucceeds() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            createAuctionOnRegion(regionId, WORLD_ID);

            RegionInfo info = logic.getRegionInfo(regionId, WORLD_ID);
            Assertions.assertNotNull(info.auction());
        }

        @Test
        @DisplayName("cannot auction a region that already has an offer")
        void cannotAuctionWithExistingOffer() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            Assertions.assertInstanceOf(OfferResult.Success.class,
                    logic.placeOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 500.0, false));

            // Offers and auctions are mutually exclusive: placeOffer already refuses when an
            // auction exists, so createAuction must refuse the mirror case.
            Assertions.assertInstanceOf(CreateAuctionResult.OffersExist.class,
                    logic.createAuction(regionId, WORLD_ID, ActorContext.player(AUTHORITY, false), 3600, 3600, 100.0, 10.0));

            RegionInfo info = logic.getRegionInfo(regionId, WORLD_ID);
            Assertions.assertNull(info.auction(), "No auction should have been created");
        }

        @Test
        @DisplayName("cancelAuction returns 1 when active auction exists")
        void cancelExisting() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            createAuctionOnRegion(regionId, WORLD_ID);

            RealtyBackend.CancelAuctionResult result = logic.cancelAuction(regionId, WORLD_ID);
            Assertions.assertEquals(1, result.deleted());

            RegionInfo info = logic.getRegionInfo(regionId, WORLD_ID);
            Assertions.assertNull(info.auction());
        }

        @Test
        @DisplayName("cancelAuction returns 0 when no auction exists")
        void cancelNonExistent() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);

            RealtyBackend.CancelAuctionResult result = logic.cancelAuction(regionId, WORLD_ID);
            Assertions.assertEquals(0, result.deleted());
        }

        @Test
        @DisplayName("titleHolder can create auction")
        void titleHolderCanCreate() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);

            CreateAuctionResult result = logic.createAuction(regionId, WORLD_ID, ActorContext.player(PLAYER_A, false), 3600, 3600, 100.0, 10.0);
            Assertions.assertInstanceOf(CreateAuctionResult.Success.class, result);
        }

        @Test
        @DisplayName("sanctioned auctioneer can create auction")
        void sanctionedAuctioneerCanCreate() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            UUID sanctioned = UUID.randomUUID();
            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                wrapper.freeholdContractSanctionedAuctioneerMapper().insert(regionId, WORLD_ID, sanctioned);
                session.commit();
            }

            CreateAuctionResult result = logic.createAuction(regionId, WORLD_ID, ActorContext.player(sanctioned, false), 3600, 3600, 100.0, 10.0);
            Assertions.assertInstanceOf(CreateAuctionResult.Success.class, result);
        }

        @Test
        @DisplayName("non-sanctioned player cannot create auction")
        void nonSanctionedCannotCreate() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);

            UUID stranger = UUID.randomUUID();
            CreateAuctionResult result = logic.createAuction(regionId, WORLD_ID, ActorContext.player(stranger, false), 3600, 3600, 100.0, 10.0);
            Assertions.assertInstanceOf(CreateAuctionResult.NotSanctioned.class, result);
        }

        @Test
        @DisplayName("createAuction returns NoFreeholdContract when no freehold contract exists")
        void noFreeholdContract() {
            CreateAuctionResult result = logic.createAuction("nonexistent", WORLD_ID, ActorContext.player(AUTHORITY, false), 3600, 3600, 100.0, 10.0);
            Assertions.assertInstanceOf(CreateAuctionResult.NoFreeholdContract.class, result);
        }
    }

    // --- Bid ---

    @Nested
    @DisplayName("performBid")
    class Bid {

        @Test
        @DisplayName("returns NoAuction when no auction exists")
        void noAuction() {
            BidResult result = logic.performBid("nonexistent", WORLD_ID, ActorContext.player(PLAYER_A, false), 200.0, false);
            Assertions.assertInstanceOf(BidResult.NoAuction.class, result);
        }

        @Test
        @DisplayName("returns BidTooLowMinimum when bid is below minimum")
        void belowMinBid() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            createAuctionOnRegion(regionId, WORLD_ID); // minBid = 100.0

            BidResult result = logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 50.0, false);
            Assertions.assertInstanceOf(BidResult.BidTooLowMinimum.class, result);
            Assertions.assertEquals(100.0, ((BidResult.BidTooLowMinimum) result).minBid());
        }

        @Test
        @DisplayName("returns Success for valid first bid")
        void successFirstBid() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            createAuctionOnRegion(regionId, WORLD_ID);

            BidResult result = logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 150.0, false);
            Assertions.assertInstanceOf(BidResult.Success.class, result);
        }

        @Test
        @DisplayName("returns BidTooLowCurrent when bid is below current highest")
        void belowCurrentHighest() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            createAuctionOnRegion(regionId, WORLD_ID);

            logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_C, false), 200.0, false);

            BidResult result = logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 150.0, false);
            Assertions.assertInstanceOf(BidResult.BidTooLowCurrent.class, result);
            Assertions.assertEquals(200.0, ((BidResult.BidTooLowCurrent) result).currentHighest());
        }

        @Test
        @DisplayName("returns Success when bid exceeds current highest")
        void aboveCurrentHighest() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            createAuctionOnRegion(regionId, WORLD_ID);

            logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_C, false), 200.0, false);

            BidResult result = logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 300.0, false);
            Assertions.assertInstanceOf(BidResult.Success.class, result);
        }
    }

    // --- Offer ---

    @Nested
    @DisplayName("Offer (place and withdraw)")
    class Offer {

        @Test
        @DisplayName("placeOffer returns NoFreeholdContract when no freehold contract exists")
        void noFreeholdContract() {
            OfferResult result = logic.placeOffer("nonexistent", WORLD_ID, ActorContext.player(PLAYER_A, false), 500.0, false);
            Assertions.assertInstanceOf(OfferResult.NoFreeholdContract.class, result);
        }

        @Test
        @DisplayName("placeOffer succeeds for non-authority player")
        void success() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);

            OfferResult result = logic.placeOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 500.0, false);
            Assertions.assertInstanceOf(OfferResult.Success.class, result);
        }

        @Test
        @DisplayName("placeOffer returns IsOwner when offerer is authority")
        void isAuthority() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);

            OfferResult result = logic.placeOffer(regionId, WORLD_ID, ActorContext.player(AUTHORITY, false), 500.0, false);
            Assertions.assertInstanceOf(OfferResult.IsOwner.class, result);
        }

        @Test
        @DisplayName("placeOffer returns AlreadyHasOffer when duplicate offer")
        void alreadyHasOffer() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            logic.placeOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 500.0, false);

            OfferResult result = logic.placeOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 600.0, false);
            Assertions.assertInstanceOf(OfferResult.AlreadyHasOffer.class, result);
        }

        @Test
        @DisplayName("placeOffer returns AuctionExists when auction exists on region")
        void auctionExists() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            createAuctionOnRegion(regionId, WORLD_ID);

            OfferResult result = logic.placeOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 500.0, false);
            Assertions.assertInstanceOf(OfferResult.AuctionExists.class, result);
        }
    }

    // --- Withdraw Offer ---

    @Nested
    @DisplayName("withdrawOffer")
    class WithdrawOffer {

        @Test
        @DisplayName("returns Success when offer exists and is not accepted")
        void withdrawExisting() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            logic.placeOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 500.0, false);

            RealtyBackend.WithdrawOfferResult result = logic.withdrawOffer(regionId, WORLD_ID, PLAYER_B);
            Assertions.assertInstanceOf(RealtyBackend.WithdrawOfferResult.Success.class, result);
        }

        @Test
        @DisplayName("returns NoOffer when no offer exists")
        void withdrawNonExistent() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);

            RealtyBackend.WithdrawOfferResult result = logic.withdrawOffer(regionId, WORLD_ID, PLAYER_B);
            Assertions.assertInstanceOf(RealtyBackend.WithdrawOfferResult.NoOffer.class, result);
        }

        @Test
        @DisplayName("returns OfferAccepted when the offerer's offer has been accepted")
        void withdrawAccepted() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            placeAndAcceptOffer(regionId, WORLD_ID, PLAYER_B, 500.0);

            RealtyBackend.WithdrawOfferResult result = logic.withdrawOffer(regionId, WORLD_ID, PLAYER_B);
            Assertions.assertInstanceOf(RealtyBackend.WithdrawOfferResult.OfferAccepted.class, result);
        }

        @Test
        @DisplayName("returns NoOffer when another offer on the region has been accepted")
        void withdrawAfterOtherOfferAccepted() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            UUID playerC = UUID.randomUUID();
            logic.placeOffer(regionId, WORLD_ID, ActorContext.player(playerC, false), 600.0, false);
            placeAndAcceptOffer(regionId, WORLD_ID, PLAYER_B, 500.0);

            RealtyBackend.WithdrawOfferResult result = logic.withdrawOffer(regionId, WORLD_ID, playerC);
            Assertions.assertInstanceOf(RealtyBackend.WithdrawOfferResult.NoOffer.class, result);
        }
    }

    // --- Accept Offer ---

    @Nested
    @DisplayName("acceptOffer")
    class AcceptOffer {

        @Test
        @DisplayName("removes other offers on the region")
        void removesOtherOffers() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            UUID playerC = UUID.randomUUID();
            logic.placeOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 500.0, false);
            logic.placeOffer(regionId, WORLD_ID, ActorContext.player(playerC, false), 600.0, false);

            logic.acceptOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_A, false), PLAYER_B);

            RealtyBackend.WithdrawOfferResult result = logic.withdrawOffer(regionId, WORLD_ID, playerC);
            Assertions.assertInstanceOf(RealtyBackend.WithdrawOfferResult.NoOffer.class, result);
        }

        @Test
        @DisplayName("titleHolder can accept offer")
        void titleHolderCanAccept() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            logic.placeOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 500.0, false);

            AcceptOfferResult result = logic.acceptOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_A, false), PLAYER_B);
            Assertions.assertInstanceOf(AcceptOfferResult.Success.class, result);
        }

        @Test
        @DisplayName("sanctioned auctioneer can accept offer")
        void sanctionedAuctioneerCanAccept() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            UUID sanctioned = UUID.randomUUID();
            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                wrapper.freeholdContractSanctionedAuctioneerMapper().insert(regionId, WORLD_ID, sanctioned);
                session.commit();
            }
            logic.placeOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 500.0, false);

            AcceptOfferResult result = logic.acceptOffer(regionId, WORLD_ID, ActorContext.player(sanctioned, false), PLAYER_B);
            Assertions.assertInstanceOf(AcceptOfferResult.Success.class, result);
        }

        @Test
        @DisplayName("non-sanctioned player cannot accept offer")
        void nonSanctionedCannotAccept() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            logic.placeOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 500.0, false);

            UUID stranger = UUID.randomUUID();
            AcceptOfferResult result = logic.acceptOffer(regionId, WORLD_ID, ActorContext.player(stranger, false), PLAYER_B);
            Assertions.assertInstanceOf(AcceptOfferResult.NotSanctioned.class, result);
        }
    }

    // --- Pay Offer ---

    @Nested
    @DisplayName("payOffer")
    class PayOffer {

        @Test
        @DisplayName("returns NoPaymentRecord when no accepted offer exists")
        void noPaymentRecord() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);

            PayOfferResult result = payOfferConfirmed(regionId, WORLD_ID, PLAYER_B, 100.0);
            Assertions.assertInstanceOf(PayOfferResult.NoPaymentRecord.class, result);
        }

        @Test
        @DisplayName("returns NoPaymentRecord when offerer does not match")
        void wrongOfferer() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            placeAndAcceptOffer(regionId, WORLD_ID, PLAYER_B, 500.0);

            UUID otherPlayer = UUID.randomUUID();
            PayOfferResult result = payOfferConfirmed(regionId, WORLD_ID, otherPlayer, 100.0);
            Assertions.assertInstanceOf(PayOfferResult.NoPaymentRecord.class, result);
        }

        @Test
        @DisplayName("returns PaymentExpired and records nothing after the deadline")
        void paymentExpired() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            logic.placeOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 500.0, false);
            insertOfferPaymentWithDeadline(regionId, WORLD_ID, PLAYER_B, LocalDateTime.now().minusMinutes(1));

            PayOfferResult result = payOfferConfirmed(regionId, WORLD_ID, PLAYER_B, 100.0);
            Assertions.assertInstanceOf(PayOfferResult.PaymentExpired.class, result);
            try (SqlSessionWrapper wrapper = database.openSession()) {
                Assertions.assertEquals(0.0, wrapper.freeholdContractOfferPaymentMapper()
                        .selectByRegion(regionId, WORLD_ID).currentPayment());
            }
        }

        @Test
        @DisplayName("returns ExceedsAmountOwed when payment exceeds remaining")
        void exceedsAmountOwed() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            placeAndAcceptOffer(regionId, WORLD_ID, PLAYER_B, 500.0);

            PayOfferResult result = payOfferConfirmed(regionId, WORLD_ID, PLAYER_B, 501.0);
            Assertions.assertInstanceOf(PayOfferResult.ExceedsAmountOwed.class, result);
            Assertions.assertEquals(500.0, ((PayOfferResult.ExceedsAmountOwed) result).amountOwed());
        }

        @Test
        @DisplayName("returns Success for partial payment")
        void partialPayment() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            placeAndAcceptOffer(regionId, WORLD_ID, PLAYER_B, 500.0);

            PayOfferResult result = payOfferConfirmed(regionId, WORLD_ID, PLAYER_B, 200.0);
            Assertions.assertInstanceOf(PayOfferResult.Success.class, result);
            PayOfferResult.Success success = (PayOfferResult.Success) result;
            Assertions.assertEquals(200.0, success.newTotal());
            Assertions.assertEquals(300.0, success.remaining());
        }

        @Test
        @DisplayName("returns ExceedsAmountOwed after partial payment reduces remaining")
        void exceedsAfterPartialPayment() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            placeAndAcceptOffer(regionId, WORLD_ID, PLAYER_B, 500.0);

            payOfferConfirmed(regionId, WORLD_ID, PLAYER_B, 300.0);

            PayOfferResult result = payOfferConfirmed(regionId, WORLD_ID, PLAYER_B, 201.0);
            Assertions.assertInstanceOf(PayOfferResult.ExceedsAmountOwed.class, result);
            Assertions.assertEquals(200.0, ((PayOfferResult.ExceedsAmountOwed) result).amountOwed());
        }

        @Test
        @DisplayName("returns FullyPaid when exact amount is paid")
        void fullyPaidExact() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            placeAndAcceptOffer(regionId, WORLD_ID, PLAYER_B, 500.0);

            PayOfferResult result = payOfferConfirmed(regionId, WORLD_ID, PLAYER_B, 500.0);
            Assertions.assertInstanceOf(PayOfferResult.FullyPaid.class, result);
        }

        @Test
        @DisplayName("returns FullyPaid after multiple partial payments")
        void fullyPaidAfterPartials() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            placeAndAcceptOffer(regionId, WORLD_ID, PLAYER_B, 500.0);

            PayOfferResult first = payOfferConfirmed(regionId, WORLD_ID, PLAYER_B, 200.0);
            Assertions.assertInstanceOf(PayOfferResult.Success.class, first);

            PayOfferResult second = payOfferConfirmed(regionId, WORLD_ID, PLAYER_B, 300.0);
            Assertions.assertInstanceOf(PayOfferResult.FullyPaid.class, second);
        }

        @Test
        @DisplayName("full payment transfers title holder to offerer")
        void transfersTitleHolder() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            placeAndAcceptOffer(regionId, WORLD_ID, PLAYER_B, 500.0);

            payOfferConfirmed(regionId, WORLD_ID, PLAYER_B, 500.0);
            // Ownership transfer is deferred to finalizeOfferPurchase, which the
            // paper layer invokes only after the economy payment clears.
            logic.finalizeOfferPurchase(regionId, WORLD_ID, Party.personal(PLAYER_B));

            RegionInfo info = logic.getRegionInfo(regionId, WORLD_ID);
            Assertions.assertNotNull(info.freehold());
            Assertions.assertEquals(PLAYER_B, info.freehold().titleHolderId());
        }

        @Test
        @DisplayName("full payment clears payment record")
        void clearsPaymentRecord() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            placeAndAcceptOffer(regionId, WORLD_ID, PLAYER_B, 500.0);

            payOfferConfirmed(regionId, WORLD_ID, PLAYER_B, 500.0);
            // The payment record is cleared by finalizeOfferPurchase, not by payOffer.
            logic.finalizeOfferPurchase(regionId, WORLD_ID, Party.personal(PLAYER_B));

            PayOfferResult result = payOfferConfirmed(regionId, WORLD_ID, PLAYER_B, 1.0);
            Assertions.assertInstanceOf(PayOfferResult.NoPaymentRecord.class, result);
        }

        @Test
        @DisplayName("full payment removes accepted offer")
        void clearsAcceptedOffer() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            placeAndAcceptOffer(regionId, WORLD_ID, PLAYER_B, 500.0);

            payOfferConfirmed(regionId, WORLD_ID, PLAYER_B, 500.0);
            // The accepted offer is removed by finalizeOfferPurchase, not by payOffer.
            logic.finalizeOfferPurchase(regionId, WORLD_ID, Party.personal(PLAYER_B));

            RealtyBackend.WithdrawOfferResult withdrawn = logic.withdrawOffer(regionId, WORLD_ID, PLAYER_B);
            Assertions.assertInstanceOf(RealtyBackend.WithdrawOfferResult.NoOffer.class, withdrawn);
        }
    }

    // --- Clear Expired Bid Payments ---

    @Nested
    @DisplayName("clearExpiredBidPayments")
    class ClearExpiredBidPayments {

        @Test
        @DisplayName("returns empty list when no payments exist")
        void noPayments() {
            List<ExpiredBidPayment> refunds = logic.clearExpiredBidPayments();
            Assertions.assertTrue(refunds.isEmpty());
        }

        @Test
        @DisplayName("returns empty list when no payments are expired")
        void noExpired() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            createAuctionOnRegion(regionId, WORLD_ID);
            logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 200.0, false);
            insertBidPaymentWithDeadline(regionId, WORLD_ID, PLAYER_B, LocalDateTime.now().plusHours(1));

            List<ExpiredBidPayment> refunds = logic.clearExpiredBidPayments();
            Assertions.assertTrue(refunds.isEmpty());
        }

        @Test
        @DisplayName("clears expired payment and returns refund with zero amount when no partial payment")
        void expiredNoPartialPayment() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            createAuctionOnRegion(regionId, WORLD_ID);
            logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 200.0, false);
            insertBidPaymentWithDeadline(regionId, WORLD_ID, PLAYER_B, LocalDateTime.now().minusDays(1));

            List<ExpiredBidPayment> refunds = logic.clearExpiredBidPayments();
            Assertions.assertEquals(1, refunds.size());
            Assertions.assertEquals(Party.personal(PLAYER_B), refunds.getFirst().bidder().party());
            Assertions.assertEquals(0.0, refunds.getFirst().refundAmount());
        }

        @Test
        @DisplayName("clears expired payment and returns partial payment as refund")
        void expiredWithPartialPayment() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            createAuctionOnRegion(regionId, WORLD_ID);
            logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 200.0, false);
            insertBidPaymentWithDeadline(regionId, WORLD_ID, PLAYER_B, LocalDateTime.now().plusHours(1));
            applyPartialBidPayment(regionId, WORLD_ID, PLAYER_B, 75.0);

            // Now expire it by updating the deadline directly
            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                FreeholdContractBidPaymentEntity payment = wrapper.freeholdContractBidPaymentMapper()
                        .selectByRegion(regionId, WORLD_ID);
                Assertions.assertNotNull(payment);
                wrapper.freeholdContractBidPaymentMapper().deleteByBidId(payment.bidId());
                wrapper.freeholdContractBidPaymentMapper().insertPayment(regionId, WORLD_ID, partyId(wrapper, PLAYER_B), 0,
                        LocalDateTime.now().minusDays(1), payment.totalDue());
                wrapper.freeholdContractBidPaymentMapper().updatePayment(regionId, WORLD_ID, partyId(wrapper, PLAYER_B), 75.0);
                session.commit();
            }

            List<ExpiredBidPayment> refunds = logic.clearExpiredBidPayments();
            Assertions.assertEquals(1, refunds.size());
            Assertions.assertEquals(Party.personal(PLAYER_B), refunds.getFirst().bidder().party());
            Assertions.assertEquals(75.0, refunds.getFirst().refundAmount());
        }

        @Test
        @DisplayName("expired payment record is deleted")
        void paymentRecordDeleted() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            createAuctionOnRegion(regionId, WORLD_ID);
            logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 200.0, false);
            insertBidPaymentWithDeadline(regionId, WORLD_ID, PLAYER_B, LocalDateTime.now().minusDays(1));

            logic.clearExpiredBidPayments();

            PayBidResult result = payBidConfirmed(regionId, WORLD_ID, PLAYER_B, 1.0);
            Assertions.assertInstanceOf(PayBidResult.NoPaymentRecord.class, result);
        }

        @Test
        @DisplayName("promotes next highest bidder after expiry")
        void promotesNextBidder() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            createAuctionOnRegion(regionId, WORLD_ID);
            logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_C, false), 150.0, false);
            logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 200.0, false);
            // PLAYER_B is highest bidder — create an expired payment for them
            insertBidPaymentWithDeadline(regionId, WORLD_ID, PLAYER_B, LocalDateTime.now().minusDays(1));

            logic.clearExpiredBidPayments();

            // PLAYER_C should now have a payment record as the next highest bidder
            try (SqlSessionWrapper wrapper = database.openSession()) {
                FreeholdContractBidPaymentEntity nextPayment = wrapper.freeholdContractBidPaymentMapper()
                        .selectByRegion(regionId, WORLD_ID);
                Assertions.assertNotNull(nextPayment, "Next highest bidder should have a payment record");
                Assertions.assertEquals(Party.personal(PLAYER_C), nextPayment.bidder());
                Assertions.assertEquals(150.0, nextPayment.bidPrice());
                Assertions.assertEquals(0.0, nextPayment.currentPayment());
                Assertions.assertTrue(nextPayment.paymentDeadline().isAfter(LocalDateTime.now()));
            }
        }

        @Test
        @DisplayName("a second missed payment moves on to the third bidder, not back to the first")
        void secondExpirySkipsEarlierDefaulter() {
            String regionId = uniqueRegionId();
            UUID third = UUID.randomUUID();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            createAuctionOnRegion(regionId, WORLD_ID);
            logic.performBid(regionId, WORLD_ID, ActorContext.player(third, false), 120.0, false);
            logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_C, false), 150.0, false);
            logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 200.0, false);
            insertBidPaymentWithDeadline(regionId, WORLD_ID, PLAYER_B, LocalDateTime.now().minusDays(1));
            logic.clearExpiredBidPayments();
            expireBidPayment(regionId);

            logic.clearExpiredBidPayments();

            try (SqlSessionWrapper wrapper = database.openSession()) {
                FreeholdContractBidPaymentEntity nextPayment = wrapper.freeholdContractBidPaymentMapper()
                        .selectByRegion(regionId, WORLD_ID);
                Assertions.assertNotNull(nextPayment, "The third bidder should have a payment record");
                Assertions.assertEquals(Party.personal(third), nextPayment.bidder());
                Assertions.assertEquals(120.0, nextPayment.bidPrice());
            }
        }

        @Test
        @DisplayName("a bidder who already missed a payment is not asked again through a lower bid")
        void earlierDefaulterLowerBidSkipped() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            createAuctionOnRegion(regionId, WORLD_ID);
            logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 150.0, false);
            logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_C, false), 200.0, false);
            logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 300.0, false);
            insertBidPaymentWithDeadline(regionId, WORLD_ID, PLAYER_B, LocalDateTime.now().minusDays(1));
            logic.clearExpiredBidPayments();
            expireBidPayment(regionId);

            logic.clearExpiredBidPayments();

            try (SqlSessionWrapper wrapper = database.openSession()) {
                Assertions.assertNull(wrapper.freeholdContractBidPaymentMapper().selectByRegion(regionId, WORLD_ID),
                        "Nobody is left who has not missed a payment");
            }
        }

        @Test
        @DisplayName("no promotion when only one bidder exists")
        void noPromotionSingleBidder() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            createAuctionOnRegion(regionId, WORLD_ID);
            logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 200.0, false);
            insertBidPaymentWithDeadline(regionId, WORLD_ID, PLAYER_B, LocalDateTime.now().minusDays(1));

            logic.clearExpiredBidPayments();

            try (SqlSessionWrapper wrapper = database.openSession()) {
                FreeholdContractBidPaymentEntity nextPayment = wrapper.freeholdContractBidPaymentMapper()
                        .selectByRegion(regionId, WORLD_ID);
                Assertions.assertNull(nextPayment, "No payment should exist when there is no next bidder");
            }
        }

        @Test
        @DisplayName("handles multiple expired payments across different regions")
        void multipleExpired() {
            String regionId1 = uniqueRegionId();
            String regionId2 = uniqueRegionId();
            createFreeholdRegion(regionId1, WORLD_ID, AUTHORITY, PLAYER_A);
            createFreeholdRegion(regionId2, WORLD_ID, AUTHORITY, PLAYER_A);
            createAuctionOnRegion(regionId1, WORLD_ID);
            createAuctionOnRegion(regionId2, WORLD_ID);
            logic.performBid(regionId1, WORLD_ID, ActorContext.player(PLAYER_C, false), 150.0, false);
            logic.performBid(regionId2, WORLD_ID, ActorContext.player(PLAYER_B, false), 250.0, false);
            insertBidPaymentWithDeadline(regionId1, WORLD_ID, PLAYER_C, LocalDateTime.now().minusDays(1));
            insertBidPaymentWithDeadline(regionId2, WORLD_ID, PLAYER_B, LocalDateTime.now().minusDays(1));

            List<ExpiredBidPayment> refunds = logic.clearExpiredBidPayments();
            Assertions.assertEquals(2, refunds.size());
        }
    }

    // --- Clear Expired Offer Payments ---

    @Nested
    @DisplayName("clearExpiredOfferPayments")
    class ClearExpiredOfferPayments {

        @Test
        @DisplayName("returns empty list when no payments exist")
        void noPayments() {
            List<ExpiredOfferPayment> refunds = logic.clearExpiredOfferPayments();
            Assertions.assertTrue(refunds.isEmpty());
        }

        @Test
        @DisplayName("returns empty list when no payments are expired")
        void noExpired() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            logic.placeOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 500.0, false);
            insertOfferPaymentWithDeadline(regionId, WORLD_ID, PLAYER_B, LocalDateTime.now().plusHours(1));

            List<ExpiredOfferPayment> refunds = logic.clearExpiredOfferPayments();
            Assertions.assertTrue(refunds.isEmpty());
        }

        @Test
        @DisplayName("clears expired payment and returns refund with zero amount when no partial payment")
        void expiredNoPartialPayment() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            logic.placeOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 500.0, false);
            insertOfferPaymentWithDeadline(regionId, WORLD_ID, PLAYER_B, LocalDateTime.now().minusDays(1));

            List<ExpiredOfferPayment> refunds = logic.clearExpiredOfferPayments();
            Assertions.assertEquals(1, refunds.size());
            Assertions.assertEquals(Party.personal(PLAYER_B), refunds.getFirst().offerer().party());
            Assertions.assertEquals(0.0, refunds.getFirst().refundAmount());
        }

        @Test
        @DisplayName("clears expired payment and returns partial payment as refund")
        void expiredWithPartialPayment() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            logic.placeOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 500.0, false);
            insertOfferPaymentWithDeadline(regionId, WORLD_ID, PLAYER_B, LocalDateTime.now().plusHours(1));
            applyPartialOfferPayment(regionId, WORLD_ID, PLAYER_B, 150.0);

            // Expire it by re-inserting with past deadline
            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                FreeholdContractOfferPaymentEntity payment = wrapper.freeholdContractOfferPaymentMapper()
                        .selectByRegion(regionId, WORLD_ID);
                Assertions.assertNotNull(payment);
                wrapper.freeholdContractOfferPaymentMapper().deleteByOfferId(payment.offerId());
                wrapper.freeholdContractOfferPaymentMapper().insertPayment(regionId, WORLD_ID, partyId(wrapper, PLAYER_B), 0,
                        LocalDateTime.now().minusDays(1), payment.totalDue(), payment.acceptedBy());
                wrapper.freeholdContractOfferPaymentMapper().updatePayment(regionId, WORLD_ID, partyId(wrapper, PLAYER_B), 150.0);
                session.commit();
            }

            List<ExpiredOfferPayment> refunds = logic.clearExpiredOfferPayments();
            Assertions.assertEquals(1, refunds.size());
            Assertions.assertEquals(Party.personal(PLAYER_B), refunds.getFirst().offerer().party());
            Assertions.assertEquals(150.0, refunds.getFirst().refundAmount());
        }

        @Test
        @DisplayName("expired payment record is deleted")
        void paymentRecordDeleted() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            logic.placeOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 500.0, false);
            insertOfferPaymentWithDeadline(regionId, WORLD_ID, PLAYER_B, LocalDateTime.now().minusDays(1));

            logic.clearExpiredOfferPayments();

            PayOfferResult result = payOfferConfirmed(regionId, WORLD_ID, PLAYER_B, 1.0);
            Assertions.assertInstanceOf(PayOfferResult.NoPaymentRecord.class, result);
        }

        @Test
        @DisplayName("handles multiple expired payments across different regions")
        void multipleExpired() {
            String regionId1 = uniqueRegionId();
            String regionId2 = uniqueRegionId();
            createFreeholdRegion(regionId1, WORLD_ID, AUTHORITY, PLAYER_A);
            createFreeholdRegion(regionId2, WORLD_ID, AUTHORITY, PLAYER_A);
            logic.placeOffer(regionId1, WORLD_ID, ActorContext.player(PLAYER_C, false), 400.0, false);
            logic.placeOffer(regionId2, WORLD_ID, ActorContext.player(PLAYER_B, false), 600.0, false);
            insertOfferPaymentWithDeadline(regionId1, WORLD_ID, PLAYER_C, LocalDateTime.now().minusDays(1));
            insertOfferPaymentWithDeadline(regionId2, WORLD_ID, PLAYER_B, LocalDateTime.now().minusDays(1));

            List<ExpiredOfferPayment> refunds = logic.clearExpiredOfferPayments();
            Assertions.assertEquals(2, refunds.size());
        }
    }

    // --- Toggle Offers ---

    @Nested
    @DisplayName("toggleOffers")
    class ToggleOffers {

        @Test
        @DisplayName("a new freehold refuses offers until they are turned on")
        void newFreeholdRefusesOffers() {
            String regionId = uniqueRegionId();
            Assertions.assertTrue(logic.createFreehold(regionId, WORLD_ID, 1000.0, Party.personal(AUTHORITY), PLAYER_A));

            Assertions.assertInstanceOf(OfferResult.NotAcceptingOffers.class,
                    logic.placeOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 500.0, false));
            Assertions.assertInstanceOf(RealtyBackend.ToggleOffersResult.Success.class,
                    logic.toggleOffers(regionId, WORLD_ID, ActorContext.player(PLAYER_A, false), true));
            Assertions.assertInstanceOf(OfferResult.Success.class,
                    logic.placeOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 500.0, false));
        }

        @Test
        @DisplayName("titleHolder can toggle offers off")
        void titleHolderCanToggleOff() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);

            RealtyBackend.ToggleOffersResult result = logic.toggleOffers(regionId, WORLD_ID, ActorContext.player(PLAYER_A, false), false);
            Assertions.assertInstanceOf(RealtyBackend.ToggleOffersResult.Success.class, result);
            Assertions.assertFalse(((RealtyBackend.ToggleOffersResult.Success) result).acceptingOffers());
        }

        @Test
        @DisplayName("sanctioned auctioneer can toggle offers")
        void sanctionedAuctioneerCanToggle() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            UUID sanctioned = UUID.randomUUID();
            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                wrapper.freeholdContractSanctionedAuctioneerMapper().insert(regionId, WORLD_ID, sanctioned);
                session.commit();
            }

            RealtyBackend.ToggleOffersResult result = logic.toggleOffers(regionId, WORLD_ID, ActorContext.player(sanctioned, false), false);
            Assertions.assertInstanceOf(RealtyBackend.ToggleOffersResult.Success.class, result);
        }

        @Test
        @DisplayName("non-sanctioned player cannot toggle offers")
        void nonSanctionedCannotToggle() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);

            UUID stranger = UUID.randomUUID();
            RealtyBackend.ToggleOffersResult result = logic.toggleOffers(regionId, WORLD_ID, ActorContext.player(stranger, false), false);
            Assertions.assertInstanceOf(RealtyBackend.ToggleOffersResult.NotSanctioned.class, result);
        }

        @Test
        @DisplayName("placing offer fails when not accepting offers")
        void placeOfferFailsWhenNotAccepting() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            logic.toggleOffers(regionId, WORLD_ID, ActorContext.player(PLAYER_A, false), false);

            OfferResult result = logic.placeOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 500.0, false);
            Assertions.assertInstanceOf(OfferResult.NotAcceptingOffers.class, result);
        }

        @Test
        @DisplayName("placing offer succeeds after re-enabling offers")
        void placeOfferSucceedsAfterReEnable() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            logic.toggleOffers(regionId, WORLD_ID, ActorContext.player(PLAYER_A, false), false);
            logic.toggleOffers(regionId, WORLD_ID, ActorContext.player(PLAYER_A, false), true);

            OfferResult result = logic.placeOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 500.0, false);
            Assertions.assertInstanceOf(OfferResult.Success.class, result);
        }

        @Test
        @DisplayName("setting the state the freehold already has is no change")
        void sameStateIsNoChange() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            logic.toggleOffers(regionId, WORLD_ID, ActorContext.player(PLAYER_A, false), false);

            RealtyBackend.ToggleOffersResult result =
                    logic.toggleOffers(regionId, WORLD_ID, ActorContext.player(PLAYER_A, false), false);
            Assertions.assertInstanceOf(RealtyBackend.ToggleOffersResult.NoChange.class, result);
        }
    }

    @Nested
    @DisplayName("listActiveAuctions")
    class ListActiveAuctions {

        private RealtyBackend.ActiveAuction listed(String regionId) {
            return logic.listActiveAuctions().stream()
                    .filter(auction -> auction.regionId().equals(regionId))
                    .findFirst().orElseThrow(() -> new AssertionError(regionId + " not listed"));
        }

        @Test
        @DisplayName("an auction taking bids is listed with its standing bid and end")
        void bidding() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            createAuctionOnRegion(regionId, WORLD_ID);
            logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 150.0, false);

            RealtyBackend.ActiveAuction auction = listed(regionId);
            Assertions.assertEquals(RealtyBackend.ActiveAuction.Phase.BIDDING, auction.phase());
            Assertions.assertEquals(Party.personal(PLAYER_B), auction.highestBid().bidder());
            Assertions.assertNotNull(auction.biddingEndsAt());
            Assertions.assertNull(auction.paymentDeadline());
        }

        @Test
        @DisplayName("an auction whose winner is paying is listed with the amount paid")
        void awaitingPayment() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            createAuctionOnRegion(regionId, WORLD_ID);
            logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 150.0, false);
            insertBidPaymentWithDeadline(regionId, WORLD_ID, PLAYER_B, LocalDateTime.now().plusDays(1));
            applyPartialBidPayment(regionId, WORLD_ID, PLAYER_B, 50.0);

            RealtyBackend.ActiveAuction auction = listed(regionId);
            Assertions.assertEquals(RealtyBackend.ActiveAuction.Phase.AWAITING_PAYMENT, auction.phase());
            Assertions.assertEquals(50.0, auction.amountPaid());
            Assertions.assertNotNull(auction.paymentDeadline());
            Assertions.assertNull(auction.biddingEndsAt());
        }

        @Test
        @DisplayName("after a missed payment, the listed bid is the runner-up's, who now owes")
        void runnerUpPaying() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            createAuctionOnRegion(regionId, WORLD_ID);
            logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_C, false), 150.0, false);
            logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 200.0, false);
            insertBidPaymentWithDeadline(regionId, WORLD_ID, PLAYER_B, LocalDateTime.now().minusDays(1));
            logic.clearExpiredBidPayments();

            RealtyBackend.ActiveAuction auction = listed(regionId);
            Assertions.assertEquals(RealtyBackend.ActiveAuction.Phase.AWAITING_PAYMENT, auction.phase());
            Assertions.assertEquals(Party.personal(PLAYER_C), auction.highestBid().bidder());
            Assertions.assertEquals(150.0, auction.highestBid().bidAmount());
        }
    }

    @Nested
    @DisplayName("listOfferListings")
    class ListOfferListings {

        private java.util.Optional<RealtyBackend.OfferListing> listed(String regionId) {
            return logic.listOfferListings().stream()
                    .filter(listing -> listing.regionId().equals(regionId))
                    .findFirst();
        }

        @Test
        @DisplayName("a freehold accepting offers is listed with its open offers")
        void accepting() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            logic.placeOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 500.0, false);

            RealtyBackend.OfferListing listing = listed(regionId).orElseThrow();
            Assertions.assertEquals(Party.personal(PLAYER_A), listing.titleHolder());
            Assertions.assertEquals(List.of(Party.personal(PLAYER_B)),
                    listing.offers().stream().map(InboundOfferView::offerer).toList());
        }

        @Test
        @DisplayName("a freehold not accepting offers is left out")
        void notAccepting() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            logic.toggleOffers(regionId, WORLD_ID, ActorContext.player(PLAYER_A, false), false);

            Assertions.assertTrue(listed(regionId).isEmpty());
        }

        @Test
        @DisplayName("a freehold still being paid for through an offer stays listed after offers are turned off")
        void beingPaidFor() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            placeAndAcceptOffer(regionId, WORLD_ID, PLAYER_B, 500.0);
            logic.toggleOffers(regionId, WORLD_ID, ActorContext.player(PLAYER_A, false), false);

            RealtyBackend.OfferListing listing = listed(regionId).orElseThrow();
            Assertions.assertTrue(listing.offers().getFirst().accepted());
        }

        @Test
        @DisplayName("a freehold with an auction running is left out")
        void auctioned() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, AUTHORITY, PLAYER_A);
            createAuctionOnRegion(regionId, WORLD_ID);

            Assertions.assertTrue(listed(regionId).isEmpty());
        }
    }

    @Nested
    @DisplayName("history search by player")
    class HistorySearchByPlayer {

        // Through the leasehold history mapper, so that the page and the count are both checked.
        private static List<LeaseholdHistoryEntity> searchByPlayer(String regionId, UUID playerId) {
            try (SqlSessionWrapper wrapper = database.openSession()) {
                List<LeaseholdHistoryEntity> found = wrapper.leaseholdHistoryMapper()
                        .searchHistory(regionId, WORLD_ID, null, null, playerId, 50, 0);
                Assertions.assertEquals(found.size(), wrapper.leaseholdHistoryMapper()
                        .countHistory(regionId, WORLD_ID, null, null, playerId));
                return found;
            }
        }

        @Test
        @DisplayName("a player is found as the landlord of a record")
        void historySearchByPlayer_stillFindsAPlayerLandlord() {
            String regionId = uniqueRegionId();
            logic.createLeasehold(regionId, WORLD_ID, 200.0, 86400, 5, Party.personal(PLAYER_A));
            logic.setDuration(regionId, WORLD_ID, 3600);

            List<LeaseholdHistoryEntity> found = searchByPlayer(regionId, PLAYER_A);
            Assertions.assertEquals(1, found.size());
            Assertions.assertEquals(Party.personal(PLAYER_A), found.getFirst().landlord());
            Assertions.assertNull(found.getFirst().tenantId());
            Assertions.assertEquals(List.of(), searchByPlayer(regionId, PLAYER_B));
        }

        @Test
        @DisplayName("an account landlord matches no player, and its tenant is still found")
        void historySearchByPlayer_ignoresAccountLandlords() {
            String regionId = uniqueRegionId();
            Party.Account landlord = Party.account(42, AccountKind.GOVERNMENT);
            logic.createLeasehold(regionId, WORLD_ID, 200.0, 86400, 5, landlord);
            logic.setDuration(regionId, WORLD_ID, 3600);
            logic.rentRegion(regionId, WORLD_ID, PLAYER_B);

            Assertions.assertEquals(List.of(), searchByPlayer(regionId, PLAYER_A));
            List<LeaseholdHistoryEntity> found = searchByPlayer(regionId, PLAYER_B);
            Assertions.assertEquals(1, found.size());
            Assertions.assertEquals("RENT", found.getFirst().eventType());
            Assertions.assertEquals(landlord, found.getFirst().landlord());
        }
    }

    @Nested
    @DisplayName("freehold history search by player")
    class FreeholdHistorySearchByPlayer {

        private static List<HistoryEntry> searchByPlayer(String regionId, UUID playerId) {
            RealtyBackend.HistoryResult result = logic.searchHistory(regionId, WORLD_ID, null, null, playerId, 50, 0);
            Assertions.assertEquals(result.entries().size(), result.totalCount());
            return result.entries();
        }

        @Test
        @DisplayName("a player authority is found by its player id")
        void playerAuthority_isFoundByPlayerId() {
            String regionId = uniqueRegionId();
            Assertions.assertTrue(logic.createFreehold(regionId, WORLD_ID, 1000.0, Party.personal(PLAYER_A), (Party) null));
            logic.setPrice(regionId, WORLD_ID, 1200.0);

            List<HistoryEntry> found = searchByPlayer(regionId, PLAYER_A);
            Assertions.assertEquals(1, found.size());
            HistoryEntry.Freehold entry = Assertions.assertInstanceOf(HistoryEntry.Freehold.class, found.getFirst());
            Assertions.assertEquals("SET_PRICE", entry.eventType());
            Assertions.assertEquals(Party.personal(PLAYER_A), entry.authority());
            Assertions.assertNull(entry.buyer());
            Assertions.assertEquals(List.of(), searchByPlayer(regionId, PLAYER_B));
        }

        @Test
        @DisplayName("an account authority matches no player, and the titleholder is still found")
        void accountAuthority_isIgnored() {
            String regionId = uniqueRegionId();
            Assertions.assertTrue(logic.createFreehold(regionId, WORLD_ID, 1000.0, GOV, PLAYER_B));
            logic.setPrice(regionId, WORLD_ID, 1200.0);

            Assertions.assertEquals(List.of(), searchByPlayer(regionId, PLAYER_A));
            List<HistoryEntry> found = searchByPlayer(regionId, PLAYER_B);
            Assertions.assertEquals(1, found.size());
            HistoryEntry.Freehold entry = Assertions.assertInstanceOf(HistoryEntry.Freehold.class, found.getFirst());
            Assertions.assertEquals(GOV, entry.authority());
            Assertions.assertEquals(Party.personal(PLAYER_B), entry.buyer());
        }
    }

    // --- Parties ---

    @Nested
    @DisplayName("parties")
    class Parties {

        private static final ActorContext STRANGER = ActorContext.player(PLAYER_C, false);
        private static final UUID TENANT = UUID.randomUUID();

        private static String governmentLeasehold() {
            String regionId = uniqueRegionId();
            Assertions.assertTrue(logic.createLeasehold(regionId, WORLD_ID, 200.0, 86400, 5, GOV));
            return regionId;
        }

        private static String governmentFreehold() {
            String regionId = uniqueRegionId();
            Assertions.assertTrue(logic.createFreehold(regionId, WORLD_ID, 1000.0, GOV, PLAYER_B));
            openToOffers(regionId, WORLD_ID);
            return regionId;
        }

        @Test
        @DisplayName("a manager of an account landlord can toggle rentable")
        void managerOfAnAccountLandlord_canToggleRentable() {
            String regionId = governmentLeasehold();

            Assertions.assertInstanceOf(RealtyBackend.SetRentableResult.Success.class,
                    logic.setRentable(regionId, WORLD_ID, MANAGER, false));
        }

        @Test
        @DisplayName("a stranger cannot toggle rentable")
        void stranger_cannotToggleRentable() {
            String regionId = governmentLeasehold();

            Assertions.assertInstanceOf(RealtyBackend.SetRentableResult.NotAuthorized.class,
                    logic.setRentable(regionId, WORLD_ID, STRANGER, false));
        }

        @Test
        @DisplayName("an admin can toggle rentable")
        void admin_canToggleRentable() {
            String regionId = governmentLeasehold();

            Assertions.assertInstanceOf(RealtyBackend.SetRentableResult.Success.class,
                    logic.setRentable(regionId, WORLD_ID, ActorContext.player(PLAYER_C, true), false));
        }

        @Test
        @DisplayName("a manager of an account landlord proposes as the landlord, under their own UUID")
        void managerOfAnAccountLandlord_proposesAsLandlord() {
            String regionId = governmentLeasehold();
            logic.rentRegion(regionId, WORLD_ID, TENANT);

            RealtyBackend.ProposeModificationResult.Success success = Assertions.assertInstanceOf(
                    RealtyBackend.ProposeModificationResult.Success.class,
                    logic.proposeModification(regionId, WORLD_ID, MANAGER, 300.0, null, null));
            Assertions.assertEquals(LeaseholdRoles.LANDLORD, success.proposerRole());
            Assertions.assertTrue(success.active());
            // The landlord is not a player, so the acting player is stored as the proposer.
            Assertions.assertEquals(1, logic.listPendingModificationsByProposer(PLAYER_A).size());
        }

        @Test
        @DisplayName("another manager of the landlord can withdraw a landlord proposal")
        void anotherManager_canWithdrawALandlordProposal() {
            String regionId = governmentLeasehold();
            logic.rentRegion(regionId, WORLD_ID, TENANT);
            logic.proposeModification(regionId, WORLD_ID, MANAGER, 300.0, null, null);

            ActorContext anotherManager = new ActorContext(PLAYER_B, Set.of(GOV), Set.of(), false);
            Assertions.assertInstanceOf(RealtyBackend.ResolveModificationResult.NotAuthorized.class,
                    logic.withdrawModification(regionId, WORLD_ID, ActorContext.player(TENANT, false)));
            Assertions.assertInstanceOf(RealtyBackend.ResolveModificationResult.NotAuthorized.class,
                    logic.withdrawModification(regionId, WORLD_ID, STRANGER));
            Assertions.assertInstanceOf(RealtyBackend.ResolveModificationResult.Success.class,
                    logic.withdrawModification(regionId, WORLD_ID, anotherManager));
        }

        @Test
        @DisplayName("another manager of the landlord can cancel a termination the landlord started")
        void anotherManager_canCancelALandlordTermination() {
            String regionId = governmentLeasehold();
            logic.rentRegion(regionId, WORLD_ID, TENANT);
            LocalDateTime effective = LocalDateTime.now().plusDays(7);
            logic.terminateLease(regionId, WORLD_ID, effective, effective, LeaseholdRoles.LANDLORD);

            ActorContext anotherManager = new ActorContext(PLAYER_B, Set.of(GOV), Set.of(), false);
            Assertions.assertInstanceOf(RealtyBackend.CancelTerminationResult.NotAuthorized.class,
                    logic.cancelTermination(regionId, WORLD_ID, ActorContext.player(TENANT, false)));
            Assertions.assertInstanceOf(RealtyBackend.CancelTerminationResult.NotAuthorized.class,
                    logic.cancelTermination(regionId, WORLD_ID, STRANGER));
            RealtyBackend.CancelTerminationResult.Success success = Assertions.assertInstanceOf(
                    RealtyBackend.CancelTerminationResult.Success.class,
                    logic.cancelTermination(regionId, WORLD_ID, anotherManager));
            Assertions.assertEquals(TENANT, success.tenantId());
        }

        @Test
        @DisplayName("a tenant who also manages the landlord acts as the tenant")
        void tenantWhoAlsoManagesTheLandlord_actsAsTenant() {
            String regionId = governmentLeasehold();
            logic.rentRegion(regionId, WORLD_ID, TENANT);

            ActorContext tenantManager = new ActorContext(TENANT, Set.of(GOV), Set.of(), false);
            RealtyBackend.ProposeModificationResult.Success success = Assertions.assertInstanceOf(
                    RealtyBackend.ProposeModificationResult.Success.class,
                    logic.proposeModification(regionId, WORLD_ID, tenantManager, 150.0, null, null));
            Assertions.assertEquals(LeaseholdRoles.TENANT, success.proposerRole());
            Assertions.assertFalse(success.active());
        }

        @Test
        @DisplayName("a manager of an account authority can create an auction, which names them")
        void managerOfAnAccountAuthority_canCreateAnAuction() {
            String regionId = governmentFreehold();

            Assertions.assertInstanceOf(CreateAuctionResult.Success.class,
                    logic.createAuction(regionId, WORLD_ID, MANAGER, 3600, 3600, 100.0, 10.0));
            Assertions.assertEquals(PLAYER_A, logic.getRegionInfo(regionId, WORLD_ID).auction().auctioneerId());
        }

        @Test
        @DisplayName("a manager of an account authority can accept an offer")
        void managerOfAnAccountAuthority_canAcceptAnOffer() {
            String regionId = governmentFreehold();
            UUID offerer = UUID.randomUUID();
            logic.placeOffer(regionId, WORLD_ID, ActorContext.player(offerer, false), 500.0, false);

            Assertions.assertInstanceOf(AcceptOfferResult.Success.class,
                    logic.acceptOffer(regionId, WORLD_ID, MANAGER, offerer));
        }

        @Test
        @DisplayName("a stranger cannot accept an offer, even with the admin bypass")
        void stranger_cannotAcceptAnOffer() {
            String regionId = governmentFreehold();
            UUID offerer = UUID.randomUUID();
            logic.placeOffer(regionId, WORLD_ID, ActorContext.player(offerer, false), 500.0, false);

            Assertions.assertInstanceOf(AcceptOfferResult.NotSanctioned.class,
                    logic.acceptOffer(regionId, WORLD_ID, STRANGER, offerer));
            Assertions.assertInstanceOf(AcceptOfferResult.NotSanctioned.class,
                    logic.acceptOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_C, true), offerer));
        }

        @Test
        @DisplayName("a manager of the landlord has region authority; a manager of the freehold authority does not")
        void checkRegionAuthority_managerOfLandlordIsTrue_authorityIsFalse() {
            String leasehold = governmentLeasehold();
            String freehold = governmentFreehold();

            Assertions.assertTrue(logic.checkRegionAuthority(leasehold, WORLD_ID, MANAGER));
            Assertions.assertFalse(logic.checkRegionAuthority(leasehold, WORLD_ID, STRANGER));
            Assertions.assertFalse(logic.checkRegionAuthority(leasehold, WORLD_ID, ActorContext.player(PLAYER_C, true)));
            Assertions.assertFalse(logic.checkRegionAuthority(freehold, WORLD_ID, MANAGER));
        }

        @Test
        @DisplayName("withdrawing a landlord proposal after the tenant left records no tenant")
        void withdrawOnAVacantLease_recordsNoTenant() {
            String regionId = uniqueRegionId();
            logic.createLeasehold(regionId, WORLD_ID, 200.0, 86400, 5, Party.personal(PLAYER_A));
            logic.rentRegion(regionId, WORLD_ID, TENANT);
            logic.proposeModification(regionId, WORLD_ID, ActorContext.player(PLAYER_A, false), 300.0, null, null);
            Assertions.assertInstanceOf(RealtyBackend.UnrentResult.Success.class,
                    logic.unrentRegion(regionId, WORLD_ID, TENANT));

            Assertions.assertInstanceOf(RealtyBackend.ResolveModificationResult.Success.class,
                    logic.withdrawModification(regionId, WORLD_ID, ActorContext.player(PLAYER_A, false)));

            try (SqlSessionWrapper wrapper = database.openSession()) {
                List<LeaseholdHistoryEntity> withdrawals = wrapper.leaseholdHistoryMapper().searchHistory(
                        regionId, WORLD_ID, HistoryEventType.MODIFY_WITHDRAW.name(), null, null, 50, 0);
                Assertions.assertEquals(1, withdrawals.size());
                Assertions.assertNull(withdrawals.getFirst().tenantId(),
                        "The landlord must not be recorded as the tenant");
            }
        }

        @Test
        @DisplayName("withdrawing a landlord proposal after the tenant left reports no tenant, not the landlord")
        void withdrawOnAVacantLease_reportsNoTenant() {
            String regionId = uniqueRegionId();
            logic.createLeasehold(regionId, WORLD_ID, 200.0, 86400, 5, Party.personal(PLAYER_A));
            logic.rentRegion(regionId, WORLD_ID, TENANT);
            logic.proposeModification(regionId, WORLD_ID, ActorContext.player(PLAYER_A, false), 300.0, null, null);
            logic.unrentRegion(regionId, WORLD_ID, TENANT);

            RealtyBackend.ResolveModificationResult.Success success = Assertions.assertInstanceOf(
                    RealtyBackend.ResolveModificationResult.Success.class,
                    logic.withdrawModification(regionId, WORLD_ID, ActorContext.player(PLAYER_A, false)));

            Assertions.assertNull(success.tenantId());
        }

        @Test
        @DisplayName("cancelling a termination on a lease with no tenant reports no tenant, not the landlord")
        void cancelTerminationWithNoTenant_reportsNoTenant() throws SQLException {
            String regionId = uniqueRegionId();
            logic.createLeasehold(regionId, WORLD_ID, 200.0, 86400, 5, Party.personal(PLAYER_A));
            logic.rentRegion(regionId, WORLD_ID, TENANT);
            LocalDateTime effective = LocalDateTime.now().plusDays(7);
            logic.terminateLease(regionId, WORLD_ID, effective, effective, LeaseholdRoles.LANDLORD);
            int contractId = logic.getLeaseholdContract(regionId, WORLD_ID).leaseholdContractId();
            // A tenant cleared by hand while the termination was pending.
            try (SqlSessionWrapper wrapper = database.openSession(true);
                 Statement statement = wrapper.session().getConnection().createStatement()) {
                statement.executeUpdate(
                        "UPDATE LeaseholdContract SET tenantId = NULL WHERE leaseholdContractId = " + contractId);
            }

            RealtyBackend.CancelTerminationResult.Success success = Assertions.assertInstanceOf(
                    RealtyBackend.CancelTerminationResult.Success.class,
                    logic.cancelTermination(regionId, WORLD_ID, ActorContext.player(PLAYER_A, false)));
            Assertions.assertNull(success.tenantId());
            Assertions.assertEquals(Party.personal(PLAYER_A), success.landlord());
        }
    }

    // --- Inbox ---

    @Nested
    @DisplayName("the inbox of proposals awaiting a landlord")
    class Inbox {

        private static final Party BUSINESS = Party.account(77, AccountKind.BUSINESS);

        private static String leaseWithATenantProposal(Party landlord) {
            String regionId = uniqueRegionId();
            Assertions.assertTrue(logic.createLeasehold(regionId, WORLD_ID, 200.0, 86400, 5, landlord));
            logic.rentRegion(regionId, WORLD_ID, PLAYER_C);
            Assertions.assertInstanceOf(RealtyBackend.ProposeModificationResult.Success.class,
                    logic.proposeModification(regionId, WORLD_ID, ActorContext.player(PLAYER_C, false),
                            150.0, null, null));
            return regionId;
        }

        @Test
        @DisplayName("a proposal to an account landlord reaches every manager of the account")
        void inbox_reachesEveryManagerOfAnAccountLandlord() {
            String regionId = leaseWithATenantProposal(GOV);

            List<LeaseholdModificationView> forA = logic.listModificationsAwaitingLandlord(
                    Set.of(Party.personal(PLAYER_A), GOV));
            Assertions.assertEquals(1, forA.size());
            Assertions.assertEquals(regionId, forA.getFirst().worldGuardRegionId());
            Assertions.assertEquals(1, logic.listModificationsAwaitingLandlord(
                    Set.of(Party.personal(PLAYER_B), GOV)).size());
        }

        @Test
        @DisplayName("no parties, no proposals")
        void inbox_ofNoParties_isEmpty() {
            leaseWithATenantProposal(GOV);

            Assertions.assertEquals(List.of(), logic.listModificationsAwaitingLandlord(Set.of()));
        }

        @Test
        @DisplayName("proposals to a party the actor does not manage are left out")
        void inbox_ignoresPartiesTheActorDoesNotManage() {
            String govRegion = leaseWithATenantProposal(GOV);
            leaseWithATenantProposal(BUSINESS);
            leaseWithATenantProposal(Party.personal(PLAYER_B));

            List<LeaseholdModificationView> inbox = logic.listModificationsAwaitingLandlord(
                    Set.of(Party.personal(PLAYER_A), GOV));
            Assertions.assertEquals(List.of(govRegion),
                    inbox.stream().map(LeaseholdModificationView::worldGuardRegionId).toList());
        }
    }

    // --- Assignment ---

    @Nested
    @DisplayName("assigning a landlord")
    class Assignment {

        private static final Party BUSINESS = Party.account(77, AccountKind.BUSINESS);

        private static String governmentLeasehold() {
            String regionId = uniqueRegionId();
            Assertions.assertTrue(logic.createLeasehold(regionId, WORLD_ID, 200.0, 86400, 5, GOV));
            return regionId;
        }

        /** A group is mapped by a command, not by the backend, so its row is written directly. */
        private static String groupLeasehold(Party.Group group) throws SQLException {
            try (SqlSessionWrapper wrapper = database.openSession(true)) {
                TestParties.insertGroup(wrapper.session().getConnection(), group.groupName(),
                        group.accountId(), group.accountKind());
            }
            String regionId = uniqueRegionId();
            Assertions.assertTrue(logic.createLeasehold(regionId, WORLD_ID, 200.0, 86400, 5, group));
            return regionId;
        }

        private static Party landlordOf(String regionId) {
            return logic.getLeaseholdContract(regionId, WORLD_ID).landlord();
        }

        @Test
        @DisplayName("an authorizer of the current landlord who manages the new one can reassign")
        void authorizerOfCurrent_whoManagesNew_canReassign() {
            String regionId = governmentLeasehold();
            ActorContext authorizer = new ActorContext(PLAYER_A, Set.of(GOV, BUSINESS), Set.of(GOV), false);

            RealtyBackend.SetLandlordResult.Success success = Assertions.assertInstanceOf(
                    RealtyBackend.SetLandlordResult.Success.class,
                    logic.setLandlord(regionId, WORLD_ID, BUSINESS, authorizer));
            Assertions.assertEquals(GOV, success.previousLandlord());
            Assertions.assertEquals(BUSINESS, landlordOf(regionId));
        }

        @Test
        @DisplayName("a member of the current landlord who does not authorize it cannot reassign")
        void memberOfCurrent_whoIsNotAuthorizer_cannotReassign() {
            String regionId = governmentLeasehold();

            Assertions.assertEquals(new RealtyBackend.SetLandlordResult.NotAllowedToReassign(GOV),
                    logic.setLandlord(regionId, WORLD_ID, Party.personal(PLAYER_A), MANAGER));
            Assertions.assertEquals(GOV, landlordOf(regionId));
        }

        @Test
        @DisplayName("an authorizer of a group's account who is not in the group can reassign it")
        void authorizerOfAGroupsAccount_notInTheGroup_canReassign() throws SQLException {
            Party.Group police = Party.group("police", 43, AccountKind.GOVERNMENT);
            String regionId = groupLeasehold(police);
            ActorContext authorizer = new ActorContext(PLAYER_A, Set.of(BUSINESS), Set.of(police), false);

            RealtyBackend.SetLandlordResult.Success success = Assertions.assertInstanceOf(
                    RealtyBackend.SetLandlordResult.Success.class,
                    logic.setLandlord(regionId, WORLD_ID, BUSINESS, authorizer));
            Assertions.assertEquals(police, success.previousLandlord());
            Assertions.assertEquals(BUSINESS, landlordOf(regionId));
        }

        @Test
        @DisplayName("a member of a group who does not authorize its account cannot reassign it")
        void memberOfAGroup_whoIsNotAuthorizer_cannotReassign() throws SQLException {
            Party.Group rangers = Party.group("rangers", 44, AccountKind.GOVERNMENT);
            String regionId = groupLeasehold(rangers);
            ActorContext member = new ActorContext(PLAYER_A, Set.of(rangers), Set.of(), false);

            Assertions.assertEquals(new RealtyBackend.SetLandlordResult.NotAllowedToReassign(rangers),
                    logic.setLandlord(regionId, WORLD_ID, Party.personal(PLAYER_A), member));
            Assertions.assertEquals(rangers, landlordOf(regionId));
        }

        @Test
        @DisplayName("nobody can hand the role to a party they do not manage")
        void cannotHandARoleToAPartyYouDoNotManage() {
            String regionId = governmentLeasehold();
            ActorContext authorizer = new ActorContext(PLAYER_A, Set.of(GOV), Set.of(GOV), false);

            Assertions.assertEquals(new RealtyBackend.SetLandlordResult.NotAllowedToAssign(BUSINESS),
                    logic.setLandlord(regionId, WORLD_ID, BUSINESS, authorizer));
            Assertions.assertEquals(GOV, landlordOf(regionId));
        }

        @Test
        @DisplayName("an admin bypasses both rules")
        void admin_bypassesBothRules() {
            String regionId = governmentLeasehold();

            Assertions.assertInstanceOf(RealtyBackend.SetLandlordResult.Success.class,
                    logic.setLandlord(regionId, WORLD_ID, BUSINESS, ActorContext.player(PLAYER_C, true)));
            Assertions.assertEquals(BUSINESS, landlordOf(regionId));
        }

        @Test
        @DisplayName("the console bypasses both rules")
        void console_bypassesBothRules() {
            String regionId = governmentLeasehold();

            Assertions.assertInstanceOf(RealtyBackend.SetLandlordResult.Success.class,
                    logic.setLandlord(regionId, WORLD_ID, BUSINESS, ActorContext.console()));
            Assertions.assertEquals(BUSINESS, landlordOf(regionId));
        }
    }

    // --- Conflict of interest ---

    @Nested
    @DisplayName("conflict of interest")
    class ConflictOfInterest {

        private static String governmentFreehold() {
            String regionId = uniqueRegionId();
            Assertions.assertTrue(logic.createFreehold(regionId, WORLD_ID, 1000.0, GOV, PLAYER_B));
            openToOffers(regionId, WORLD_ID);
            return regionId;
        }

        @Test
        @DisplayName("a manager of the authority cannot buy")
        void managerOfTheAuthority_cannotBuy() {
            String regionId = governmentFreehold();

            Assertions.assertInstanceOf(RealtyBackend.BuyResult.IsAuthority.class,
                    logic.executeBuy(regionId, WORLD_ID, MANAGER, false));
        }

        @Test
        @DisplayName("a manager of the authority cannot bid")
        void managerOfTheAuthority_cannotBid() {
            String regionId = governmentFreehold();
            Assertions.assertInstanceOf(CreateAuctionResult.Success.class,
                    logic.createAuction(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 3600, 3600, 100.0, 10.0));

            Assertions.assertInstanceOf(BidResult.IsOwner.class,
                    logic.performBid(regionId, WORLD_ID, MANAGER, 200.0, false));
        }

        @Test
        @DisplayName("a manager of the authority cannot place an offer")
        void managerOfTheAuthority_cannotPlaceAnOffer() {
            String regionId = governmentFreehold();

            Assertions.assertInstanceOf(OfferResult.IsOwner.class,
                    logic.placeOffer(regionId, WORLD_ID, MANAGER, 500.0, false));
        }

        @Test
        @DisplayName("a member of a group authority cannot buy")
        void memberOfAGroupAuthority_cannotBuy() throws SQLException {
            // A group is mapped by a command, not by the backend, so its row is written directly.
            try (SqlSessionWrapper wrapper = database.openSession(true)) {
                TestParties.insertGroup(wrapper.session().getConnection(), "wardens", 42, AccountKind.GOVERNMENT);
            }
            Party wardens = Party.group("wardens", 42, AccountKind.GOVERNMENT);
            String regionId = uniqueRegionId();
            Assertions.assertTrue(logic.createFreehold(regionId, WORLD_ID, 1000.0, wardens, PLAYER_B));
            ActorContext warden = new ActorContext(PLAYER_A, Set.of(wardens), Set.of(), false);

            Assertions.assertInstanceOf(RealtyBackend.BuyResult.IsAuthority.class,
                    logic.executeBuy(regionId, WORLD_ID, warden, false));
        }

        @Test
        @DisplayName("with the permission, a manager of the authority can buy")
        void withThePermission_aManagerCanBuy() {
            String regionId = governmentFreehold();

            Assertions.assertInstanceOf(RealtyBackend.BuyResult.Success.class,
                    logic.executeBuy(regionId, WORLD_ID, MANAGER, true));
        }

        @Test
        @DisplayName("dealing with oneself is refused even with the permission")
        void selfDealing_isRefusedEvenWithThePermission() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, WORLD_ID, PLAYER_A, PLAYER_B);

            Assertions.assertInstanceOf(RealtyBackend.BuyResult.IsAuthority.class,
                    logic.executeBuy(regionId, WORLD_ID, ActorContext.player(PLAYER_A, false), true));
        }
    }
}
