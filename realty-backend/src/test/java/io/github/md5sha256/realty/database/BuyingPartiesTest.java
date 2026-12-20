package io.github.md5sha256.realty.database;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.ActorContext;
import io.github.md5sha256.realty.api.FeeSide;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.database.entity.FreeholdContractAuctionEntity;
import io.github.md5sha256.realty.database.entity.FreeholdContractBid;
import io.github.md5sha256.realty.database.entity.FreeholdContractBidPaymentEntity;
import io.github.md5sha256.realty.database.entity.FreeholdContractEntity;
import io.github.md5sha256.realty.database.entity.FreeholdContractOfferEntity;
import io.github.md5sha256.realty.database.entity.FreeholdContractOfferPaymentEntity;
import io.github.md5sha256.realty.database.entity.InboundOfferView;
import io.github.md5sha256.realty.database.entity.PendingRefundEntity;
import io.github.md5sha256.realty.database.entity.SaleFeeEntity;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Every table that names a titleholder or a buyer takes a player, an account and a group alike. */
class BuyingPartiesTest extends AbstractDatabaseTest {

    private static final UUID WORLD_ID = UUID.randomUUID();
    private static final UUID AUTHORITY = UUID.randomUUID();
    private static final UUID PLACED_BY = UUID.randomUUID();
    private static final String REGION = "plot";

    private static final Party.Account FIRM = Party.account(77, AccountKind.BUSINESS);
    private static final Party.Account GOV = Party.account(42, AccountKind.GOVERNMENT);
    private static final Party.Group POLICE = Party.group("police", 42, AccountKind.GOVERNMENT);
    private static final List<Party> PARTIES = List.of(Party.personal(UUID.randomUUID()), FIRM, POLICE);

    @BeforeEach
    void mapTheGroup() {
        Assertions.assertInstanceOf(RealtyBackend.MapGroupResult.Created.class, logic.mapGroup("police", GOV));
    }

    private static void freehold(String region, Party titleHolder) {
        Assertions.assertTrue(logic.createFreehold(region, WORLD_ID, 100.0, Party.personal(AUTHORITY), titleHolder));
    }

    private static int auction() {
        Assertions.assertInstanceOf(RealtyBackend.CreateAuctionResult.Success.class, logic.createAuction(REGION, WORLD_ID,
                ActorContext.player(AUTHORITY, false), 3600, 3600, 1.0, 1.0));
        try (SqlSessionWrapper wrapper = database.openSession(true)) {
            FreeholdContractAuctionEntity auction = wrapper.freeholdContractAuctionMapper()
                    .selectActiveByRegion(REGION, WORLD_ID);
            return auction.freeholdContractAuctionId();
        }
    }

    private static void bid(SqlSessionWrapper wrapper, int auctionId, Party bidder, UUID placedBy, double amount) {
        Assertions.assertEquals(1, wrapper.freeholdContractBidMapper().performContractBid(
                new FreeholdContractBid(auctionId, bidder, placedBy, amount, LocalDateTime.now()),
                wrapper.partyMapper().findOrInsert(bidder)));
    }

    @Test
    void title_isReadBack() {
        for (int i = 0; i < PARTIES.size(); i++) {
            Party party = PARTIES.get(i);
            freehold("titled_" + i, party);
            try (SqlSessionWrapper wrapper = database.openSession()) {
                FreeholdContractEntity read = wrapper.freeholdContractMapper().selectByRegion("titled_" + i, WORLD_ID);
                FreeholdContractEntity locked = wrapper.freeholdContractMapper()
                        .selectByRegionForUpdate("titled_" + i, WORLD_ID);
                Assertions.assertEquals(party, read.titleHolderParty());
                Assertions.assertEquals(read, locked);
            }
            Assertions.assertEquals(1, logic.countRegionsByTitleHolder(party));
            Assertions.assertEquals(1, logic.listOwnedRegions(party, 10, 0).totalCount());
        }
    }

    @Test
    void noTitle_isReadBackAsNull() {
        freehold(REGION, null);
        try (SqlSessionWrapper wrapper = database.openSession()) {
            Assertions.assertNull(wrapper.freeholdContractMapper().selectByRegion(REGION, WORLD_ID).titleHolderParty());
            Assertions.assertNull(wrapper.freeholdContractMapper()
                    .selectByRegionForUpdate(REGION, WORLD_ID).titleHolderParty());
        }
    }

    @Test
    void titleHolderId_calledByReflection_isAUuidOrNull() throws ReflectiveOperationException {
        UUID player = UUID.randomUUID();
        FreeholdContractEntity held = new FreeholdContractEntity(1, GOV, Party.personal(player), null, false);
        FreeholdContractEntity firmHeld = new FreeholdContractEntity(1, GOV, FIRM, null, false);

        Assertions.assertEquals(UUID.class, FreeholdContractEntity.class.getMethod("titleHolderId").getReturnType());
        Assertions.assertEquals(player, FreeholdContractEntity.class.getMethod("titleHolderId").invoke(held));
        Assertions.assertNull(FreeholdContractEntity.class.getMethod("titleHolderId").invoke(firmHeld));
    }

    @Test
    void bidsAndTheirPayment_areReadBack() {
        freehold(REGION, null);
        int auctionId = auction();
        for (int i = 0; i < PARTIES.size(); i++) {
            Party party = PARTIES.get(i);
            try (SqlSessionWrapper wrapper = database.openSession()) {
                bid(wrapper, auctionId, party, PLACED_BY, 10.0 * (i + 1));
                FreeholdContractBid highest = wrapper.freeholdContractBidMapper().selectHighestBid(REGION, WORLD_ID);
                Assertions.assertEquals(party, highest.bidder());
                Assertions.assertEquals(PLACED_BY, highest.placedBy());
                Assertions.assertEquals(1, wrapper.freeholdContractBidPaymentMapper().insertPayment(REGION, WORLD_ID,
                        wrapper.partyMapper().findOrInsert(party), 0, LocalDateTime.now().plusDays(1), 10.0));
                FreeholdContractBidPaymentEntity payment = wrapper.freeholdContractBidPaymentMapper()
                        .selectByRegion(REGION, WORLD_ID);
                Assertions.assertEquals(party, payment.bidder());
                Assertions.assertEquals(PLACED_BY, payment.placedBy());
                wrapper.freeholdContractBidPaymentMapper().deleteByRegion(REGION, WORLD_ID);
                wrapper.session().commit();
            }
        }
    }

    @Test
    void offersAndTheirPayment_areReadBack() {
        freehold(REGION, null);
        for (Party party : PARTIES) {
            try (SqlSessionWrapper wrapper = database.openSession()) {
                int partyId = wrapper.partyMapper().findOrInsert(party);
                wrapper.freeholdContractOfferMapper().insertOffer(REGION, WORLD_ID, partyId, PLACED_BY, 5.0);
                FreeholdContractOfferEntity offer = wrapper.freeholdContractOfferMapper()
                        .selectByOfferer(REGION, WORLD_ID, partyId);
                Assertions.assertEquals(party, offer.offerer());
                Assertions.assertEquals(PLACED_BY, offer.placedBy());
                Assertions.assertEquals(1, wrapper.freeholdContractOfferPaymentMapper().insertPayment(REGION, WORLD_ID,
                        partyId, 0, LocalDateTime.now().plusDays(1), 5.0, null));
                FreeholdContractOfferPaymentEntity payment = wrapper.freeholdContractOfferPaymentMapper()
                        .selectByRegion(REGION, WORLD_ID);
                Assertions.assertEquals(party, payment.offerer());
                Assertions.assertEquals(PLACED_BY, payment.placedBy());
                wrapper.freeholdContractOfferPaymentMapper().deleteByRegion(REGION, WORLD_ID);
                wrapper.session().commit();
            }
        }
    }

    /** One person's offers for several parties can be equal in every plain column; MyBatis must not merge them. */
    @Test
    void offersOfEqualPriceAndTime_areAllListed() {
        freehold(REGION, FIRM);
        LocalDateTime sameSecond = LocalDateTime.now().withNano(0);
        try (SqlSessionWrapper wrapper = database.openSession()) {
            for (Party party : PARTIES) {
                wrapper.freeholdContractOfferMapper().restoreOffer(REGION, WORLD_ID,
                        wrapper.partyMapper().findOrInsert(party), PLACED_BY, 5.0, sameSecond);
            }
            Set<Party> open = wrapper.freeholdContractOfferMapper().selectAllOpen().stream()
                    .map(InboundOfferView::offerer).collect(Collectors.toSet());
            Set<Party> inbound = wrapper.freeholdContractOfferMapper()
                    .selectAllByTitleHolder(wrapper.partyMapper().findOrInsert(FIRM)).stream()
                    .map(InboundOfferView::offerer).collect(Collectors.toSet());
            Assertions.assertEquals(Set.copyOf(PARTIES), open);
            Assertions.assertEquals(open, inbound);
        }
    }

    @Test
    void history_feeLinesAndRefunds_areReadBack() {
        for (int i = 0; i < PARTIES.size(); i++) {
            Party party = PARTIES.get(i);
            try (SqlSessionWrapper wrapper = database.openSession()) {
                int partyId = wrapper.partyMapper().findOrInsert(party);
                wrapper.freeholdHistoryMapper().insert("sold_" + i, WORLD_ID, "BUY", partyId, partyId, 5.0);
                wrapper.saleFeeMapper().insert(new SaleFeeEntity(0, "bid", i + 1, null, "sold_" + i, WORLD_ID, partyId,
                        PLACED_BY, "fee", "levy", partyId, FeeSide.BUYER, 5.0, 1.0, "locked", null, 0, null, null));
                wrapper.pendingRefundMapper().insert(partyId, PLACED_BY, 3.0, "sold_" + i, WORLD_ID, "bid-expired");

                Assertions.assertEquals(party, wrapper.freeholdHistoryMapper()
                        .searchHistory("sold_" + i, WORLD_ID, null, null, null, 10, 0).getFirst().buyer());
                SaleFeeEntity line = wrapper.saleFeeMapper().selectBySale("bid", i + 1).getFirst();
                Assertions.assertEquals(partyId, line.buyerPartyId());
                Assertions.assertEquals(PLACED_BY, line.placedBy());
                PendingRefundEntity refund = wrapper.pendingRefundMapper().selectDue(60, 24).getLast();
                Assertions.assertEquals(partyId, refund.buyerPartyId());
                Assertions.assertEquals(PLACED_BY, refund.placedBy());
                wrapper.session().commit(true);
            }
        }
        Assertions.assertEquals(PARTIES, logic.dueRefunds().stream().map(RealtyBackend.DueRefund::buyer).toList());
    }

    @Test
    void historyOfAPlayer_findsThemAsTheBuyer() {
        UUID buyer = UUID.randomUUID();
        freehold(REGION, null);
        logic.setTitleHolder(REGION, WORLD_ID, buyer);

        Assertions.assertEquals(1, logic.searchHistory(REGION, WORLD_ID, null, null, buyer, 10, 0).totalCount());
        Assertions.assertEquals(0,
                logic.searchHistory(REGION, WORLD_ID, null, null, UUID.randomUUID(), 10, 0).totalCount());
    }

    @Test
    void runnerUp_keepsItsOwnPlacedBy() {
        freehold(REGION, null);
        int auctionId = auction();
        UUID firmsManager = UUID.randomUUID();
        try (SqlSessionWrapper wrapper = database.openSession()) {
            bid(wrapper, auctionId, FIRM, firmsManager, 10.0);
            bid(wrapper, auctionId, POLICE, PLACED_BY, 20.0);
            Assertions.assertEquals(1, wrapper.freeholdContractBidPaymentMapper()
                    .insertNextPayment(auctionId, 20.0, LocalDateTime.now().plusDays(1)));

            FreeholdContractBidPaymentEntity next = wrapper.freeholdContractBidPaymentMapper()
                    .selectByRegion(REGION, WORLD_ID);
            Assertions.assertEquals(FIRM, next.bidder());
            Assertions.assertEquals(firmsManager, next.placedBy());
        }
    }

    @Test
    void cancelledAuction_tellsEachPartyOnce_withWhoPlacedItsHighestBid() {
        freehold(REGION, null);
        int auctionId = auction();
        UUID firmsManager = UUID.randomUUID();
        try (SqlSessionWrapper wrapper = database.openSession()) {
            bid(wrapper, auctionId, FIRM, PLACED_BY, 10.0);
            bid(wrapper, auctionId, POLICE, PLACED_BY, 20.0);
            bid(wrapper, auctionId, FIRM, firmsManager, 30.0);
            wrapper.session().commit();
        }

        Assertions.assertEquals(Set.of(new RealtyBackend.Placed(FIRM, firmsManager),
                        new RealtyBackend.Placed(POLICE, PLACED_BY)),
                Set.copyOf(logic.cancelAuction(REGION, WORLD_ID).bidders()));
    }

    @Test
    void groupNamedByATitle_countsAsInUse() {
        freehold(REGION, POLICE);

        RealtyBackend.UnmapGroupResult.StillInUse inUse = Assertions.assertInstanceOf(
                RealtyBackend.UnmapGroupResult.StillInUse.class, logic.unmapGroup("police"));
        Assertions.assertEquals(1, inUse.contractCount());
        Assertions.assertEquals(1, logic.listGroupMappings().getFirst().contractCount());
    }

    @Test
    void groupNamedByAnOffer_countsAsInUse() {
        freehold(REGION, null);
        try (SqlSessionWrapper wrapper = database.openSession()) {
            wrapper.freeholdContractOfferMapper().insertOffer(REGION, WORLD_ID,
                    wrapper.partyMapper().findOrInsert(POLICE), PLACED_BY, 5.0);
            wrapper.session().commit();
        }

        Assertions.assertInstanceOf(RealtyBackend.UnmapGroupResult.StillInUse.class, logic.unmapGroup("police"));
    }
}
