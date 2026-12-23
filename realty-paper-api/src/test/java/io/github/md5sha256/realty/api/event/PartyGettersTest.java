package io.github.md5sha256.realty.api.event;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.FeeQuote;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Every event that carries a landlord now exposes it as a {@link Party}, alongside the
 * deprecated player-UUID getter kept for source compatibility, and so do the sale events for
 * titleholders and buyers. A tenant is always a player, but also gains a {@link Party}-typed getter for a uniform surface.
 */
// The deprecated getters are called on purpose: they must agree with the new ones.
@SuppressWarnings("removal")
class PartyGettersTest {

    // The events under test never touch the region themselves, so a bare, unmocked
    // instance is enough to satisfy the RealtyRegionEvent constructor.
    private static final WorldGuardRegion REGION = new WorldGuardRegion(null, null);

    @Test
    void playerLandlord_bothGettersAgree() {
        UUID landlordId = UUID.randomUUID();
        Party landlord = Party.personal(landlordId);
        RegionRentedEvent event = new RegionRentedEvent(REGION, UUID.randomUUID(), landlord, 10.0, 60L);

        Assertions.assertEquals(landlord, event.getLandlord());
        Assertions.assertEquals(landlordId, event.getLandlordId());
    }

    @Test
    void accountLandlord_deprecatedGetterIsNull() {
        Party landlord = Party.account(42, AccountKind.GOVERNMENT);
        RegionRentedEvent event = new RegionRentedEvent(REGION, UUID.randomUUID(), landlord, 10.0, 60L);

        Assertions.assertEquals(landlord, event.getLandlord());
        Assertions.assertNull(event.getLandlordId());
    }

    @Test
    void tenantIsAlwaysAPlayerParty() {
        UUID tenantId = UUID.randomUUID();
        RegionRentedEvent event = new RegionRentedEvent(
                REGION, tenantId, Party.personal(UUID.randomUUID()), 10.0, 60L);

        Assertions.assertEquals(Party.personal(tenantId), event.getTenant());
        Assertions.assertEquals(tenantId, event.getTenantId());
    }

    @Test
    void tenantEvents_exposeTheTenantAsAPlayerParty() {
        UUID tenantId = UUID.randomUUID();
        Party tenant = Party.personal(tenantId);

        LeaseExtendEvent extend = new LeaseExtendEvent(REGION, tenantId);
        LeaseExtendedEvent extended = new LeaseExtendedEvent(REGION, tenantId, 10.0);
        RegionRentEvent rent = new RegionRentEvent(REGION, tenantId);
        RegionUnrentEvent unrent = new RegionUnrentEvent(REGION, tenantId);

        Assertions.assertEquals(tenant, extend.getTenant());
        Assertions.assertEquals(tenantId, extend.getTenantId());
        Assertions.assertEquals(tenant, extended.getTenant());
        Assertions.assertEquals(tenantId, extended.getTenantId());
        Assertions.assertEquals(tenant, rent.getTenant());
        Assertions.assertEquals(tenantId, rent.getTenantId());
        Assertions.assertEquals(tenant, unrent.getTenant());
        Assertions.assertEquals(tenantId, unrent.getTenantId());
    }

    @Test
    void tenantSet_exposesNewAndPreviousTenant_andNoneAsNull() {
        UUID newTenantId = UUID.randomUUID();
        UUID previousTenantId = UUID.randomUUID();
        Party landlord = Party.account(42, AccountKind.GOVERNMENT);

        TenantSetEvent replaced = new TenantSetEvent(REGION, newTenantId, previousTenantId, landlord);
        TenantSetEvent cleared = new TenantSetEvent(REGION, null, previousTenantId, landlord);
        TenantSetEvent first = new TenantSetEvent(REGION, newTenantId, null, landlord);

        Assertions.assertEquals(Party.personal(newTenantId), replaced.getNewTenant());
        Assertions.assertEquals(newTenantId, replaced.getNewTenantId());
        Assertions.assertEquals(Party.personal(previousTenantId), replaced.getPreviousTenant());
        Assertions.assertEquals(previousTenantId, replaced.getPreviousTenantId());
        Assertions.assertNull(cleared.getNewTenant());
        Assertions.assertNull(first.getPreviousTenant());
    }

    @Test
    void purchaseEvents_exposeNewAndPreviousTitleHolder_andNoneAsNull() {
        UUID buyerId = UUID.randomUUID();
        UUID sellerId = UUID.randomUUID();
        Party buyer = Party.personal(buyerId);
        Party seller = Party.personal(sellerId);

        RegionBoughtEvent bought = new RegionBoughtEvent(REGION, buyerId, sellerId, 10.0);
        AuctionWonPurchaseEvent won = new AuctionWonPurchaseEvent(REGION, buyerId, sellerId, 10.0);
        OfferPurchaseCompletedEvent completed = new OfferPurchaseCompletedEvent(REGION, buyerId, sellerId, 10.0);

        Assertions.assertEquals(buyer, bought.getNewTitleHolder());
        Assertions.assertEquals(buyerId, bought.getBuyerId());
        Assertions.assertEquals(seller, bought.getPreviousTitleHolder());
        Assertions.assertEquals(sellerId, bought.getPreviousTitleHolderId());
        Assertions.assertEquals(buyer, won.getNewTitleHolder());
        Assertions.assertEquals(buyerId, won.getWinnerId());
        Assertions.assertEquals(seller, won.getPreviousTitleHolder());
        Assertions.assertEquals(sellerId, won.getPreviousTitleHolderId());
        Assertions.assertEquals(buyer, completed.getNewTitleHolder());
        Assertions.assertEquals(buyerId, completed.getOffererId());
        Assertions.assertEquals(seller, completed.getPreviousTitleHolder());
        Assertions.assertEquals(sellerId, completed.getPreviousTitleHolderId());

        Assertions.assertNull(new RegionBoughtEvent(REGION, buyerId, null, 10.0).getPreviousTitleHolder());
        Assertions.assertNull(new AuctionWonPurchaseEvent(REGION, buyerId, null, 10.0).getPreviousTitleHolder());
        Assertions.assertNull(new OfferPurchaseCompletedEvent(REGION, buyerId, null, 10.0).getPreviousTitleHolder());
    }

    @Test
    void offerEvents_exposeTheTitleHolder_andNoneAsNull() {
        UUID offererId = UUID.randomUUID();
        UUID titleHolderId = UUID.randomUUID();
        Party titleHolder = Party.personal(titleHolderId);

        OfferPlacedEvent placed = new OfferPlacedEvent(REGION, offererId, titleHolderId, 10.0);
        OfferWithdrawnEvent withdrawn = new OfferWithdrawnEvent(REGION, offererId, titleHolderId);

        Assertions.assertEquals(titleHolder, placed.getTitleHolder());
        Assertions.assertEquals(titleHolderId, placed.getTitleHolderId());
        Assertions.assertEquals(titleHolder, withdrawn.getTitleHolder());
        Assertions.assertEquals(titleHolderId, withdrawn.getTitleHolderId());
        Assertions.assertNull(new OfferPlacedEvent(REGION, offererId, null, 10.0).getTitleHolder());
        Assertions.assertNull(new OfferWithdrawnEvent(REGION, offererId, null).getTitleHolder());
    }

    private static final Party FIRM = Party.account(42, AccountKind.BUSINESS);
    private static final Party SELLER = Party.account(43, AccountKind.BUSINESS);
    private static final UUID PLACED_BY = UUID.randomUUID();

    @Test
    void regionBuy_byAnAccount() {
        RegionBuyEvent event = new RegionBuyEvent(REGION, FIRM, PLACED_BY);
        Assertions.assertEquals(FIRM, event.getBuyer());
        Assertions.assertNull(event.getBuyerId());
        Assertions.assertEquals(PLACED_BY, event.getPlacedBy());
    }

    @Test
    void regionBought_byAnAccountFromAnAccount() {
        RegionBoughtEvent event = new RegionBoughtEvent(REGION, FIRM, PLACED_BY, SELLER, 10.0, FeeQuote.none(10.0));
        Assertions.assertEquals(FIRM, event.getNewTitleHolder());
        Assertions.assertNull(event.getBuyerId());
        Assertions.assertEquals(PLACED_BY, event.getPlacedBy());
        Assertions.assertEquals(SELLER, event.getPreviousTitleHolder());
        Assertions.assertNull(event.getPreviousTitleHolderId());
    }

    @Test
    void auctionWonPurchase_byAnAccountFromAnAccount() {
        AuctionWonPurchaseEvent event =
                new AuctionWonPurchaseEvent(REGION, FIRM, SELLER, 10.0, FeeQuote.none(10.0));
        Assertions.assertEquals(FIRM, event.getNewTitleHolder());
        Assertions.assertNull(event.getWinnerId());
        Assertions.assertEquals(SELLER, event.getPreviousTitleHolder());
        Assertions.assertNull(event.getPreviousTitleHolderId());
    }

    @Test
    void offerPurchaseCompleted_byAnAccountFromAnAccount() {
        OfferPurchaseCompletedEvent event =
                new OfferPurchaseCompletedEvent(REGION, FIRM, SELLER, 10.0, FeeQuote.none(10.0));
        Assertions.assertEquals(FIRM, event.getNewTitleHolder());
        Assertions.assertNull(event.getOffererId());
        Assertions.assertEquals(SELLER, event.getPreviousTitleHolder());
        Assertions.assertNull(event.getPreviousTitleHolderId());
    }

    @Test
    void auctionBid_forAnAccount() {
        AuctionBidEvent event = new AuctionBidEvent(REGION, FIRM, PLACED_BY, 10.0);
        Assertions.assertEquals(FIRM, event.getBidder());
        Assertions.assertNull(event.getBidderId());
        Assertions.assertEquals(PLACED_BY, event.getPlacedBy());
    }

    @Test
    void auctionBidPlaced_forAnAccountOverAnAccount() {
        RealtyBackend.Placed outbid = new RealtyBackend.Placed(SELLER, UUID.randomUUID());
        AuctionBidPlacedEvent event =
                new AuctionBidPlacedEvent(REGION, FIRM, PLACED_BY, 10.0, outbid, Instant.EPOCH);
        Assertions.assertEquals(FIRM, event.getBidder());
        Assertions.assertNull(event.getBidderId());
        Assertions.assertEquals(PLACED_BY, event.getPlacedBy());
        Assertions.assertEquals(Optional.of(outbid), event.getPreviousBidder());
        Assertions.assertEquals(Optional.empty(), event.getPreviousBidderId());
    }

    @Test
    void auctionCancelled_namesEveryBidder_butOnlyPlayersById() {
        UUID player = UUID.randomUUID();
        List<RealtyBackend.Placed> bidders = List.of(new RealtyBackend.Placed(FIRM, PLACED_BY),
                new RealtyBackend.Placed(Party.personal(player), player));
        AuctionCancelledEvent event = new AuctionCancelledEvent(REGION, bidders, null);
        Assertions.assertEquals(bidders, event.getBidders());
        Assertions.assertEquals(List.of(player), event.getBidderIds());
    }

    @Test
    void auctionEnded_wonByAnAccount() {
        AuctionEndedEvent event = new AuctionEndedEvent(REGION, FIRM, PLACED_BY, UUID.randomUUID());
        Assertions.assertEquals(FIRM, event.getWinner());
        Assertions.assertNull(event.getWinnerId());
        Assertions.assertEquals(PLACED_BY, event.getPlacedBy());

        AuctionEndedEvent unsold = new AuctionEndedEvent(REGION, null, UUID.randomUUID());
        Assertions.assertNull(unsold.getWinner());
        Assertions.assertNull(unsold.getPlacedBy());
    }

    @Test
    void paymentsExpired_forAnAccount() {
        AuctionPaymentExpiredEvent bid = new AuctionPaymentExpiredEvent("plot", null, REGION, FIRM, PLACED_BY,
                10.0, true, false);
        OfferPaymentExpiredEvent offer = new OfferPaymentExpiredEvent("plot", null, REGION, FIRM, PLACED_BY,
                10.0, true, false);
        Assertions.assertEquals(FIRM, bid.getBidder());
        Assertions.assertNull(bid.getBidderId());
        Assertions.assertEquals(PLACED_BY, bid.getPlacedBy());
        Assertions.assertEquals(FIRM, offer.getOfferer());
        Assertions.assertNull(offer.getOffererId());
        Assertions.assertEquals(PLACED_BY, offer.getPlacedBy());
    }

    @Test
    void offerPlacedAndWithdrawn_byAnAccountToAnAccount() {
        OfferPlacedEvent placed = new OfferPlacedEvent(REGION, FIRM, PLACED_BY, SELLER, 10.0);
        OfferWithdrawnEvent withdrawn = new OfferWithdrawnEvent(REGION, FIRM, SELLER);
        Assertions.assertEquals(FIRM, placed.getOfferer());
        Assertions.assertNull(placed.getOffererId());
        Assertions.assertEquals(PLACED_BY, placed.getPlacedBy());
        Assertions.assertEquals(SELLER, placed.getTitleHolder());
        Assertions.assertNull(placed.getTitleHolderId());
        Assertions.assertEquals(FIRM, withdrawn.getOfferer());
        Assertions.assertNull(withdrawn.getOffererId());
        Assertions.assertEquals(SELLER, withdrawn.getTitleHolder());
        Assertions.assertNull(withdrawn.getTitleHolderId());
    }

    @Test
    void offerAnswered_forAnAccount() {
        UUID accepter = UUID.randomUUID();
        OfferAcceptEvent accept = new OfferAcceptEvent(REGION, accepter, FIRM);
        OfferAcceptedEvent accepted =
                new OfferAcceptedEvent(REGION, accepter, FIRM, PLACED_BY, 10.0, 11.0, Instant.EPOCH);
        OfferRejectedEvent rejected = new OfferRejectedEvent(REGION, accepter, FIRM, PLACED_BY);
        Assertions.assertEquals(FIRM, accept.getOfferer());
        Assertions.assertNull(accept.getOffererId());
        Assertions.assertEquals(FIRM, accepted.getOfferer());
        Assertions.assertNull(accepted.getOffererId());
        Assertions.assertEquals(PLACED_BY, accepted.getPlacedBy());
        Assertions.assertEquals(FIRM, rejected.getOfferer());
        Assertions.assertNull(rejected.getOffererId());
        Assertions.assertEquals(PLACED_BY, rejected.getPlacedBy());
    }

    @Test
    void refundAndProceeds_ofAnAccountsPurchase() {
        RefundPaidEvent refund = new RefundPaidEvent(FIRM, PLACED_BY, 10.0, "plot", null, "bid-expired", false);
        SaleProceedsPaidEvent proceeds =
                new SaleProceedsPaidEvent("plot", null, SELLER, 10.0, 9.0, FIRM, PLACED_BY);
        Assertions.assertEquals(FIRM, refund.getBuyer());
        Assertions.assertNull(refund.getBuyerId());
        Assertions.assertEquals(PLACED_BY, refund.getPlacedBy());
        Assertions.assertEquals(FIRM, proceeds.getBuyer());
        Assertions.assertNull(proceeds.getBuyerId());
        Assertions.assertEquals(PLACED_BY, proceeds.getPlacedBy());

        FeePaidEvent fee = new FeePaidEvent("plot", null, "levy", SELLER, 1.0, FIRM, PLACED_BY);
        Assertions.assertEquals(FIRM, fee.getBuyer());
        Assertions.assertNull(fee.getBuyerId());
        Assertions.assertEquals(PLACED_BY, fee.getPlacedBy());
    }

    @Test
    void titleEvents_ofAccounts() {
        TitleTransferEvent transfer = new TitleTransferEvent(REGION, FIRM);
        TitleTransferredEvent transferred = new TitleTransferredEvent(REGION, FIRM, SELLER);
        Assertions.assertEquals(FIRM, transfer.getNewTitleHolder());
        Assertions.assertNull(transfer.getNewTitleHolderId());
        Assertions.assertEquals(FIRM, transferred.getNewTitleHolder());
        Assertions.assertNull(transferred.getNewTitleHolderId());
        Assertions.assertEquals(SELLER, transferred.getPreviousTitleHolder());
        Assertions.assertNull(transferred.getPreviousTitleHolderId());
    }
}
