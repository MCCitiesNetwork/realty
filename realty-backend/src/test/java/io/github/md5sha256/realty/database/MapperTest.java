package io.github.md5sha256.realty.database;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.ActorContext;
import io.github.md5sha256.realty.api.FeeSide;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.database.entity.ExpiredLeaseholdView;
import io.github.md5sha256.realty.database.entity.FreeholdContractAuctionEntity;
import io.github.md5sha256.realty.database.entity.FreeholdContractBid;
import io.github.md5sha256.realty.database.entity.FreeholdContractBidPaymentEntity;
import io.github.md5sha256.realty.database.entity.FreeholdContractEntity;
import io.github.md5sha256.realty.database.entity.FreeholdContractOfferEntity;
import io.github.md5sha256.realty.database.entity.FreeholdContractOfferPaymentEntity;
import io.github.md5sha256.realty.database.entity.FreeholdHistoryEntity;
import io.github.md5sha256.realty.database.entity.InboundOfferView;
import io.github.md5sha256.realty.database.entity.LeaseholdContractEntity;
import io.github.md5sha256.realty.database.entity.OutboundOfferView;
import io.github.md5sha256.realty.database.entity.RealtyRegionEntity;
import io.github.md5sha256.realty.database.entity.RegionFeeEntity;
import io.github.md5sha256.realty.database.entity.SaleFeeEntity;
import org.apache.ibatis.session.SqlSession;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

class MapperTest extends AbstractDatabaseTest {

    private static final UUID WORLD_ID = UUID.randomUUID();
    private static final UUID AUTHORITY = UUID.randomUUID();
    private static final UUID PLAYER_A = UUID.randomUUID();
    private static final UUID PLAYER_B = UUID.randomUUID();
    private static final UUID PLAYER_C = UUID.randomUUID();

    private static final AtomicInteger REGION_COUNTER = new AtomicInteger();

    private static String uniqueRegionId() {
        return "mapper_region_" + REGION_COUNTER.incrementAndGet();
    }

    private static void createFreeholdRegion(String regionId, UUID authority, UUID titleHolder) {
        boolean created = logic.createFreehold(regionId, WORLD_ID, 1000.0, Party.personal(authority), titleHolder);
        Assertions.assertTrue(created);
        openToOffers(regionId, WORLD_ID);
    }

    private static void createLeaseholdRegion(String regionId, UUID landlord) {
        boolean created = logic.createLeasehold(regionId, WORLD_ID, 200.0, 86400, 5, Party.personal(landlord));
        Assertions.assertTrue(created);
    }

    // ==================== RealtyRegionMapper ====================

    @Nested
    @DisplayName("RealtyRegionMapper")
    class RealtyRegionMapperTests {

        @Test
        @DisplayName("registerWorldGuardRegion inserts and returns region id")
        void register() {
            String regionId = uniqueRegionId();
            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int id = wrapper.realtyRegionMapper().registerWorldGuardRegion(regionId, WORLD_ID);
                session.commit();
                Assertions.assertTrue(id > 0);
            }
        }

        @Test
        @DisplayName("selectByWorldGuardRegion returns inserted region")
        void selectByWg() {
            String regionId = uniqueRegionId();
            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                wrapper.realtyRegionMapper().registerWorldGuardRegion(regionId, WORLD_ID);
                session.commit();

                RealtyRegionEntity entity = wrapper.realtyRegionMapper()
                        .selectByWorldGuardRegion(regionId, WORLD_ID);
                Assertions.assertNotNull(entity);
                Assertions.assertEquals(regionId, entity.worldGuardRegionId());
                Assertions.assertEquals(WORLD_ID, entity.worldId());
            }
        }

        @Test
        @DisplayName("selectByWorldGuardRegion returns null for nonexistent")
        void selectByWgNull() {
            try (SqlSessionWrapper wrapper = database.openSession()) {
                RealtyRegionEntity entity = wrapper.realtyRegionMapper()
                        .selectByWorldGuardRegion("nonexistent", WORLD_ID);
                Assertions.assertNull(entity);
            }
        }

        @Test
        @DisplayName("selectById returns inserted region")
        void selectById() {
            String regionId = uniqueRegionId();
            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int id = wrapper.realtyRegionMapper().registerWorldGuardRegion(regionId, WORLD_ID);
                session.commit();

                RealtyRegionEntity entity = wrapper.realtyRegionMapper().selectById(id);
                Assertions.assertNotNull(entity);
                Assertions.assertEquals(regionId, entity.worldGuardRegionId());
            }
        }

        @Test
        @DisplayName("deleteByWorldGuardRegion returns 1 for existing region")
        void deleteByWg() {
            String regionId = uniqueRegionId();
            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                wrapper.realtyRegionMapper().registerWorldGuardRegion(regionId, WORLD_ID);
                session.commit();

                int deleted = wrapper.realtyRegionMapper().deleteByWorldGuardRegion(regionId, WORLD_ID);
                session.commit();
                Assertions.assertEquals(1, deleted);

                RealtyRegionEntity entity = wrapper.realtyRegionMapper()
                        .selectByWorldGuardRegion(regionId, WORLD_ID);
                Assertions.assertNull(entity);
            }
        }

        @Test
        @DisplayName("deleteByWorldGuardRegion returns 0 for nonexistent")
        void deleteByWgNonexistent() {
            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int deleted = wrapper.realtyRegionMapper().deleteByWorldGuardRegion("nonexistent", WORLD_ID);
                session.commit();
                Assertions.assertEquals(0, deleted);
            }
        }

        @Test
        @DisplayName("deleteByRealtyRegionId returns 1 for existing region")
        void deleteById() {
            String regionId = uniqueRegionId();
            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int id = wrapper.realtyRegionMapper().registerWorldGuardRegion(regionId, WORLD_ID);
                session.commit();

                int deleted = wrapper.realtyRegionMapper().deleteByRealtyRegionId(id);
                session.commit();
                Assertions.assertEquals(1, deleted);
            }
        }

        @Test
        @DisplayName("selectRegionsByTitleHolder returns owned regions")
        void selectByTitleHolder() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);

            try (SqlSessionWrapper wrapper = database.openSession()) {
                List<RealtyRegionEntity> regions = wrapper.realtyRegionMapper()
                        .selectRegionsByTitleHolder(partyId(wrapper, PLAYER_A), 10, 0);
                Assertions.assertFalse(regions.isEmpty());
            }
        }

        @Test
        @DisplayName("selectRegionsByAuthority returns authority regions")
        void selectByAuthority() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);

            try (SqlSessionWrapper wrapper = database.openSession()) {
                int authorityPartyId = wrapper.partyMapper().findOrInsert(Party.personal(AUTHORITY));
                List<RealtyRegionEntity> regions = wrapper.realtyRegionMapper()
                        .selectRegionsByAuthority(authorityPartyId, 10, 0);
                Assertions.assertFalse(regions.isEmpty());
            }
        }

        @Test
        @DisplayName("selectRegionsByTenant returns rented regions")
        void selectByTenant() {
            String regionId = uniqueRegionId();
            createLeaseholdRegion(regionId, AUTHORITY);
            logic.rentRegion(regionId, WORLD_ID, PLAYER_A);

            try (SqlSessionWrapper wrapper = database.openSession()) {
                List<RealtyRegionEntity> regions = wrapper.realtyRegionMapper()
                        .selectRegionsByTenant(PLAYER_A, 10, 0);
                Assertions.assertFalse(regions.isEmpty());
            }
        }

        @Test
        @DisplayName("countRegionsByTitleHolder returns correct count")
        void countByTitleHolder() {
            createFreeholdRegion(uniqueRegionId(), AUTHORITY, PLAYER_A);
            createFreeholdRegion(uniqueRegionId(), AUTHORITY, PLAYER_A);

            try (SqlSessionWrapper wrapper = database.openSession()) {
                int count = wrapper.realtyRegionMapper().countRegionsByTitleHolder(partyId(wrapper, PLAYER_A));
                Assertions.assertEquals(2, count);
            }
        }

        @Test
        @DisplayName("countRegionsByAuthority returns correct count")
        void countByAuthority() {
            createFreeholdRegion(uniqueRegionId(), AUTHORITY, PLAYER_A);

            try (SqlSessionWrapper wrapper = database.openSession()) {
                int authorityPartyId = wrapper.partyMapper().findOrInsert(Party.personal(AUTHORITY));
                int count = wrapper.realtyRegionMapper().countRegionsByAuthority(authorityPartyId);
                Assertions.assertTrue(count >= 1);
            }
        }

        @Test
        @DisplayName("countRegionsByTenant returns correct count")
        void countByTenant() {
            String regionId = uniqueRegionId();
            createLeaseholdRegion(regionId, AUTHORITY);
            logic.rentRegion(regionId, WORLD_ID, PLAYER_B);

            try (SqlSessionWrapper wrapper = database.openSession()) {
                int count = wrapper.realtyRegionMapper().countRegionsByTenant(PLAYER_B);
                Assertions.assertTrue(count >= 1);
            }
        }
    }

    // ==================== FreeholdContractMapper ====================

    @Nested
    @DisplayName("FreeholdContractMapper")
    class FreeholdContractMapperTests {

        @Test
        @DisplayName("selectByRegion returns freehold contract")
        void selectByRegion() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);

            try (SqlSessionWrapper wrapper = database.openSession()) {
                FreeholdContractEntity entity = wrapper.freeholdContractMapper()
                        .selectByRegion(regionId, WORLD_ID);
                Assertions.assertNotNull(entity);
                Assertions.assertEquals(Party.personal(AUTHORITY), entity.authority());
                Assertions.assertEquals(PLAYER_A, entity.titleHolderId());
                Assertions.assertEquals(1000.0, entity.price());
            }
        }

        @Test
        @DisplayName("selectByRegion returns null for nonexistent")
        void selectByRegionNull() {
            try (SqlSessionWrapper wrapper = database.openSession()) {
                FreeholdContractEntity entity = wrapper.freeholdContractMapper()
                        .selectByRegion("nonexistent", WORLD_ID);
                Assertions.assertNull(entity);
            }
        }

        @Test
        @DisplayName("existsByRegionAndAuthority returns true for authority")
        void existsByAuthority() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);

            try (SqlSessionWrapper wrapper = database.openSession()) {
                Assertions.assertTrue(wrapper.freeholdContractMapper()
                        .existsByRegionAndAuthority(regionId, WORLD_ID, Party.personal(AUTHORITY)));
            }
        }

        @Test
        @DisplayName("existsByRegionAndAuthority returns false for non-authority")
        void existsByAuthorityFalse() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);

            try (SqlSessionWrapper wrapper = database.openSession()) {
                Assertions.assertFalse(wrapper.freeholdContractMapper()
                        .existsByRegionAndAuthority(regionId, WORLD_ID, Party.personal(PLAYER_B)));
            }
        }

        @Test
        @DisplayName("existsByRegionAndTitleHolder returns true for title holder")
        void existsByTitleHolder() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);

            try (SqlSessionWrapper wrapper = database.openSession()) {
                Assertions.assertTrue(wrapper.freeholdContractMapper()
                        .existsByRegionAndTitleHolder(regionId, WORLD_ID, PLAYER_A));
            }
        }

        @Test
        @DisplayName("existsByRegionAndTitleHolder returns false for non-title-holder")
        void existsByTitleHolderFalse() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);

            try (SqlSessionWrapper wrapper = database.openSession()) {
                Assertions.assertFalse(wrapper.freeholdContractMapper()
                        .existsByRegionAndTitleHolder(regionId, WORLD_ID, PLAYER_B));
            }
        }

        @Test
        @DisplayName("updatePriceByRegion sets new price")
        void updatePrice() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int updated = wrapper.freeholdContractMapper()
                        .updatePriceByRegion(regionId, WORLD_ID, 2000.0, false, null, null);
                session.commit();
                Assertions.assertEquals(1, updated);

                FreeholdContractEntity entity = wrapper.freeholdContractMapper()
                        .selectByRegion(regionId, WORLD_ID);
                Assertions.assertEquals(2000.0, entity.price());
            }
        }

        @Test
        @DisplayName("updatePriceByRegion with null unsets price")
        void updatePriceNull() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                wrapper.freeholdContractMapper().updatePriceByRegion(regionId, WORLD_ID, null, false, null, null);
                session.commit();

                FreeholdContractEntity entity = wrapper.freeholdContractMapper()
                        .selectByRegion(regionId, WORLD_ID);
                Assertions.assertNull(entity.price());
            }
        }

        @Test
        @DisplayName("updateFreeholdByRegion updates price and title holder")
        void updateFreehold() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int updated = wrapper.freeholdContractMapper()
                        .updateFreeholdByRegion(regionId, WORLD_ID, 3000.0, partyId(wrapper, PLAYER_B));
                session.commit();
                Assertions.assertEquals(1, updated);

                FreeholdContractEntity entity = wrapper.freeholdContractMapper()
                        .selectByRegion(regionId, WORLD_ID);
                Assertions.assertEquals(3000.0, entity.price());
                Assertions.assertEquals(PLAYER_B, entity.titleHolderId());
            }
        }

        @Test
        @DisplayName("updatePriceByRegion returns 0 for nonexistent region")
        void updatePriceNonexistent() {
            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int updated = wrapper.freeholdContractMapper()
                        .updatePriceByRegion("nonexistent", WORLD_ID, 500.0, false, null, null);
                session.commit();
                Assertions.assertEquals(0, updated);
            }
        }
    }

    // ==================== LeaseholdContractMapper ====================

    @Nested
    @DisplayName("LeaseholdContractMapper")
    class LeaseholdContractMapperTests {

        @Test
        @DisplayName("selectByRegion returns leasehold contract")
        void selectByRegion() {
            String regionId = uniqueRegionId();
            createLeaseholdRegion(regionId, AUTHORITY);

            try (SqlSessionWrapper wrapper = database.openSession()) {
                LeaseholdContractEntity entity = wrapper.leaseholdContractMapper()
                        .selectByRegion(regionId, WORLD_ID);
                Assertions.assertNotNull(entity);
                Assertions.assertEquals(Party.personal(AUTHORITY), entity.landlord());
                Assertions.assertEquals(200.0, entity.price());
                Assertions.assertEquals(86400, entity.durationSeconds());
            }
        }

        @Test
        @DisplayName("selectByRegion returns null for nonexistent")
        void selectByRegionNull() {
            try (SqlSessionWrapper wrapper = database.openSession()) {
                LeaseholdContractEntity entity = wrapper.leaseholdContractMapper()
                        .selectByRegion("nonexistent", WORLD_ID);
                Assertions.assertNull(entity);
            }
        }

        @Test
        @DisplayName("existsByRegionAndTenant returns true for tenant")
        void existsByTenant() {
            String regionId = uniqueRegionId();
            createLeaseholdRegion(regionId, AUTHORITY);
            logic.rentRegion(regionId, WORLD_ID, PLAYER_A);

            try (SqlSessionWrapper wrapper = database.openSession()) {
                Assertions.assertTrue(wrapper.leaseholdContractMapper()
                        .existsByRegionAndTenant(regionId, WORLD_ID, PLAYER_A));
            }
        }

        @Test
        @DisplayName("existsByRegionAndTenant returns false for non-tenant")
        void existsByTenantFalse() {
            String regionId = uniqueRegionId();
            createLeaseholdRegion(regionId, AUTHORITY);

            try (SqlSessionWrapper wrapper = database.openSession()) {
                Assertions.assertFalse(wrapper.leaseholdContractMapper()
                        .existsByRegionAndTenant(regionId, WORLD_ID, PLAYER_A));
            }
        }

        @Test
        @DisplayName("rentRegion sets tenant and returns 1")
        void rentRegion() {
            String regionId = uniqueRegionId();
            createLeaseholdRegion(regionId, AUTHORITY);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int updated = wrapper.leaseholdContractMapper()
                        .rentRegion(regionId, WORLD_ID, PLAYER_A);
                session.commit();
                Assertions.assertEquals(1, updated);

                LeaseholdContractEntity entity = wrapper.leaseholdContractMapper()
                        .selectByRegion(regionId, WORLD_ID);
                Assertions.assertEquals(PLAYER_A, entity.tenantId());
            }
        }

        @Test
        @DisplayName("rentRegion returns 0 when tenant already set")
        void rentRegionAlreadyOccupied() {
            String regionId = uniqueRegionId();
            createLeaseholdRegion(regionId, AUTHORITY);
            logic.rentRegion(regionId, WORLD_ID, PLAYER_A);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int updated = wrapper.leaseholdContractMapper()
                        .rentRegion(regionId, WORLD_ID, PLAYER_B);
                session.commit();
                Assertions.assertEquals(0, updated);
            }
        }

        @Test
        @DisplayName("renewLeasehold increments extension count")
        void renewLeasehold() {
            String regionId = uniqueRegionId();
            createLeaseholdRegion(regionId, AUTHORITY);
            logic.rentRegion(regionId, WORLD_ID, PLAYER_A);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int updated = wrapper.leaseholdContractMapper()
                        .renewLeasehold(regionId, WORLD_ID, PLAYER_A);
                session.commit();
                Assertions.assertEquals(1, updated);

                LeaseholdContractEntity entity = wrapper.leaseholdContractMapper()
                        .selectByRegion(regionId, WORLD_ID);
                Assertions.assertEquals(1, entity.currentMaxExtensions());
            }
        }

        @Test
        @DisplayName("applyModificationTerms seeds the extension count when capping an uncapped lease")
        void applyModificationTermsSeedsExtensionCount() {
            String regionId = uniqueRegionId();
            Assertions.assertTrue(logic.createLeasehold(regionId, WORLD_ID, 200.0, 86400, -1, Party.personal(AUTHORITY)));
            logic.rentRegion(regionId, WORLD_ID, PLAYER_A);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                wrapper.leaseholdContractMapper()
                        .applyModificationTerms(regionId, WORLD_ID, null, null, 3);
                session.commit();

                LeaseholdContractEntity entity = wrapper.leaseholdContractMapper()
                        .selectByRegion(regionId, WORLD_ID);
                Assertions.assertEquals(3, entity.maxExtensions());
                Assertions.assertEquals(0, entity.currentMaxExtensions());
            }
        }

        @Test
        @DisplayName("renewLeasehold returns 0 for wrong tenant")
        void renewLeaseholdWrongTenant() {
            String regionId = uniqueRegionId();
            createLeaseholdRegion(regionId, AUTHORITY);
            logic.rentRegion(regionId, WORLD_ID, PLAYER_A);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int updated = wrapper.leaseholdContractMapper()
                        .renewLeasehold(regionId, WORLD_ID, PLAYER_B);
                session.commit();
                Assertions.assertEquals(0, updated);
            }
        }

        @Test
        @DisplayName("clearTenant sets tenant to null")
        void clearTenant() {
            String regionId = uniqueRegionId();
            createLeaseholdRegion(regionId, AUTHORITY);
            logic.rentRegion(regionId, WORLD_ID, PLAYER_A);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                LeaseholdContractEntity lease = wrapper.leaseholdContractMapper()
                        .selectByRegion(regionId, WORLD_ID);
                int updated = wrapper.leaseholdContractMapper().clearTenant(lease.leaseholdContractId());
                session.commit();
                Assertions.assertEquals(1, updated);

                LeaseholdContractEntity after = wrapper.leaseholdContractMapper()
                        .selectByRegion(regionId, WORLD_ID);
                Assertions.assertNull(after.tenantId());
            }
        }

        @Test
        @DisplayName("selectExpiredLeaseholds returns expired leases with tenants")
        void selectExpiredLeaseholds() throws InterruptedException {
            String regionId = uniqueRegionId();
            logic.createLeasehold(regionId, WORLD_ID, 100.0, 1, -1, Party.personal(AUTHORITY));
            logic.rentRegion(regionId, WORLD_ID, PLAYER_A);

            Thread.sleep(2500);

            try (SqlSessionWrapper wrapper = database.openSession()) {
                List<ExpiredLeaseholdView> expired = wrapper.leaseholdContractMapper().selectExpiredLeaseholds();
                Assertions.assertFalse(expired.isEmpty());
                ExpiredLeaseholdView view = expired.stream()
                        .filter(e -> e.worldGuardRegionId().equals(regionId)).findFirst().orElseThrow();
                // The region's stable id, which a rename does not change.
                Assertions.assertEquals(wrapper.realtyRegionMapper().selectByWorldGuardRegion(regionId, WORLD_ID)
                        .realtyRegionId(), view.realtyRegionId());
            }
        }

        @Test
        @DisplayName("updateDurationByRegion updates duration")
        void updateDuration() {
            String regionId = uniqueRegionId();
            createLeaseholdRegion(regionId, AUTHORITY);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int updated = wrapper.leaseholdContractMapper()
                        .updateDurationByRegion(regionId, WORLD_ID, 172800, null, false);
                session.commit();
                Assertions.assertEquals(1, updated);

                LeaseholdContractEntity entity = wrapper.leaseholdContractMapper()
                        .selectByRegion(regionId, WORLD_ID);
                Assertions.assertEquals(172800, entity.durationSeconds());
            }
        }

        @Test
        @DisplayName("updatePriceByRegion updates price")
        void updatePrice() {
            String regionId = uniqueRegionId();
            createLeaseholdRegion(regionId, AUTHORITY);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int updated = wrapper.leaseholdContractMapper()
                        .updatePriceByRegion(regionId, WORLD_ID, 350.0, null, false);
                session.commit();
                Assertions.assertEquals(1, updated);

                LeaseholdContractEntity entity = wrapper.leaseholdContractMapper()
                        .selectByRegion(regionId, WORLD_ID);
                Assertions.assertEquals(350.0, entity.price());
            }
        }

        @Test
        @DisplayName("updateDurationByRegion returns 0 for nonexistent")
        void updateDurationNonexistent() {
            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int updated = wrapper.leaseholdContractMapper()
                        .updateDurationByRegion("nonexistent", WORLD_ID, 172800, null, false);
                session.commit();
                Assertions.assertEquals(0, updated);
            }
        }

        @Test
        @DisplayName("updateLandlordByRegion updates landlord")
        void updateLandlord() {
            String regionId = uniqueRegionId();
            createLeaseholdRegion(regionId, AUTHORITY);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int partyId = wrapper.partyMapper().findOrInsert(Party.personal(PLAYER_A));
                int updated = wrapper.leaseholdContractMapper()
                        .updateLandlordByRegion(regionId, WORLD_ID, partyId, null, false);
                session.commit();
                Assertions.assertEquals(1, updated);

                LeaseholdContractEntity entity = wrapper.leaseholdContractMapper()
                        .selectByRegion(regionId, WORLD_ID);
                Assertions.assertEquals(Party.personal(PLAYER_A), entity.landlord());
            }
        }

        @Test
        @DisplayName("updateLandlordByRegion returns 0 for nonexistent")
        void updateLandlordNonexistent() {
            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int partyId = wrapper.partyMapper().findOrInsert(Party.personal(PLAYER_A));
                int updated = wrapper.leaseholdContractMapper()
                        .updateLandlordByRegion("nonexistent", WORLD_ID, partyId, null, false);
                session.commit();
                Assertions.assertEquals(0, updated);
            }
        }
    }

    // ==================== FreeholdContractAuctionMapper ====================

    @Nested
    @DisplayName("FreeholdContractAuctionMapper")
    class FreeholdContractAuctionMapperTests {

        @Test
        @DisplayName("createAuction inserts and selectActiveByRegion returns it")
        void createAndSelect() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int id = wrapper.freeholdContractAuctionMapper().createAuction(
                        regionId, WORLD_ID, AUTHORITY, LocalDateTime.now(),
                        3600, 3600, 100.0, 10.0);
                session.commit();
                Assertions.assertTrue(id > 0);

                FreeholdContractAuctionEntity entity = wrapper.freeholdContractAuctionMapper()
                        .selectActiveByRegion(regionId, WORLD_ID);
                Assertions.assertNotNull(entity);
                Assertions.assertEquals(100.0, entity.minBid());
                Assertions.assertEquals(10.0, entity.minStep());
            }
        }

        @Test
        @DisplayName("selectActiveByRegion returns null for nonexistent")
        void selectActiveNull() {
            try (SqlSessionWrapper wrapper = database.openSession()) {
                FreeholdContractAuctionEntity entity = wrapper.freeholdContractAuctionMapper()
                        .selectActiveByRegion("nonexistent", WORLD_ID);
                Assertions.assertNull(entity);
            }
        }

        @Test
        @DisplayName("existsByRegion returns true when auction exists")
        void existsTrue() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);
            logic.createAuction(regionId, WORLD_ID, ActorContext.player(AUTHORITY, false), 3600, 3600, 100.0, 10.0);

            try (SqlSessionWrapper wrapper = database.openSession()) {
                Assertions.assertTrue(wrapper.freeholdContractAuctionMapper()
                        .existsByRegion(regionId, WORLD_ID));
            }
        }

        @Test
        @DisplayName("existsByRegion returns false when no auction")
        void existsFalse() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);

            try (SqlSessionWrapper wrapper = database.openSession()) {
                Assertions.assertFalse(wrapper.freeholdContractAuctionMapper()
                        .existsByRegion(regionId, WORLD_ID));
            }
        }

        @Test
        @DisplayName("deleteActiveAuctionByRegion removes auction")
        void deleteActive() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);
            logic.createAuction(regionId, WORLD_ID, ActorContext.player(AUTHORITY, false), 3600, 3600, 100.0, 10.0);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int deleted = wrapper.freeholdContractAuctionMapper()
                        .deleteActiveAuctionByRegion(regionId, WORLD_ID);
                session.commit();
                Assertions.assertEquals(1, deleted);

                Assertions.assertFalse(wrapper.freeholdContractAuctionMapper()
                        .existsByRegion(regionId, WORLD_ID));
            }
        }

        @Test
        @DisplayName("markEnded sets ended flag")
        void markEnded() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);
            logic.createAuction(regionId, WORLD_ID, ActorContext.player(AUTHORITY, false), 3600, 3600, 100.0, 10.0);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                FreeholdContractAuctionEntity auction = wrapper.freeholdContractAuctionMapper()
                        .selectActiveByRegion(regionId, WORLD_ID);
                int updated = wrapper.freeholdContractAuctionMapper()
                        .markEnded(auction.freeholdContractAuctionId());
                session.commit();
                Assertions.assertEquals(1, updated);

                FreeholdContractAuctionEntity after = wrapper.freeholdContractAuctionMapper()
                        .selectActiveByRegion(regionId, WORLD_ID);
                Assertions.assertNull(after);
            }
        }

        @Test
        @DisplayName("selectExpiredBiddingAuctions returns auctions past bidding deadline")
        void selectExpiredBidding() throws InterruptedException {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);
            logic.createAuction(regionId, WORLD_ID, ActorContext.player(AUTHORITY, false), 1, 3600, 100.0, 10.0);

            Thread.sleep(1500);

            try (SqlSessionWrapper wrapper = database.openSession()) {
                List<FreeholdContractAuctionEntity> expired = wrapper.freeholdContractAuctionMapper()
                        .selectExpiredBiddingAuctions();
                Assertions.assertNotNull(expired);
                Assertions.assertFalse(expired.isEmpty());
            }
        }

        @Test
        @DisplayName("selectById returns auction by primary key")
        void selectById() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);
            logic.createAuction(regionId, WORLD_ID, ActorContext.player(AUTHORITY, false), 3600, 3600, 100.0, 10.0);

            try (SqlSessionWrapper wrapper = database.openSession()) {
                FreeholdContractAuctionEntity active = wrapper.freeholdContractAuctionMapper()
                        .selectActiveByRegion(regionId, WORLD_ID);
                Assertions.assertNotNull(active);

                FreeholdContractAuctionEntity byId = wrapper.freeholdContractAuctionMapper()
                        .selectById(active.freeholdContractAuctionId());
                Assertions.assertNotNull(byId);
                Assertions.assertEquals(active.freeholdContractAuctionId(), byId.freeholdContractAuctionId());
            }
        }

        @Test
        @DisplayName("deleteAuction removes by id")
        void deleteById() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);
            logic.createAuction(regionId, WORLD_ID, ActorContext.player(AUTHORITY, false), 3600, 3600, 100.0, 10.0);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                FreeholdContractAuctionEntity auction = wrapper.freeholdContractAuctionMapper()
                        .selectActiveByRegion(regionId, WORLD_ID);
                int deleted = wrapper.freeholdContractAuctionMapper()
                        .deleteAuction(auction.freeholdContractAuctionId());
                session.commit();
                Assertions.assertEquals(1, deleted);
            }
        }
    }

    // ==================== FreeholdContractBidMapper ====================

    @Nested
    @DisplayName("FreeholdContractBidMapper")
    class FreeholdContractBidMapperTests {

        @Test
        @DisplayName("performContractBid inserts a bid")
        void performBid() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);
            logic.createAuction(regionId, WORLD_ID, ActorContext.player(AUTHORITY, false), 3600, 3600, 100.0, 10.0);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                FreeholdContractAuctionEntity auction = wrapper.freeholdContractAuctionMapper()
                        .selectActiveByRegion(regionId, WORLD_ID);
                FreeholdContractBid bid = new FreeholdContractBid(
                        auction.freeholdContractAuctionId(), Party.personal(PLAYER_B), PLAYER_B, 150.0, LocalDateTime.now());
                int inserted = wrapper.freeholdContractBidMapper().performContractBid(bid, partyId(wrapper, PLAYER_B));
                session.commit();
                Assertions.assertEquals(1, inserted);
            }
        }

        @Test
        @DisplayName("selectHighestBid returns highest bid")
        void selectHighest() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);
            logic.createAuction(regionId, WORLD_ID, ActorContext.player(AUTHORITY, false), 3600, 3600, 100.0, 10.0);
            logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_C, false), 150.0, false);
            logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 200.0, false);

            try (SqlSessionWrapper wrapper = database.openSession()) {
                FreeholdContractBid highest = wrapper.freeholdContractBidMapper()
                        .selectHighestBid(regionId, WORLD_ID);
                Assertions.assertNotNull(highest);
                Assertions.assertEquals(200.0, highest.bidAmount());
                Assertions.assertEquals(Party.personal(PLAYER_B), highest.bidder());
            }
        }

        @Test
        @DisplayName("selectHighestBid returns null when no bids")
        void selectHighestNull() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);
            logic.createAuction(regionId, WORLD_ID, ActorContext.player(AUTHORITY, false), 3600, 3600, 100.0, 10.0);

            try (SqlSessionWrapper wrapper = database.openSession()) {
                FreeholdContractBid highest = wrapper.freeholdContractBidMapper()
                        .selectHighestBid(regionId, WORLD_ID);
                Assertions.assertNull(highest);
            }
        }

        @Test
        @DisplayName("selectDistinctBidders returns all bidders")
        void selectDistinctBidders() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);
            logic.createAuction(regionId, WORLD_ID, ActorContext.player(AUTHORITY, false), 3600, 3600, 100.0, 10.0);
            logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_C, false), 150.0, false);
            logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 200.0, false);

            try (SqlSessionWrapper wrapper = database.openSession()) {
                List<Party> bidders = wrapper.freeholdContractBidMapper()
                        .selectDistinctBidders(regionId, WORLD_ID).stream()
                        .map(FreeholdContractBid::bidder).toList();
                Assertions.assertEquals(2, bidders.size());
                Assertions.assertTrue(bidders.contains(Party.personal(PLAYER_C)));
                Assertions.assertTrue(bidders.contains(Party.personal(PLAYER_B)));
            }
        }
    }

    // ==================== FreeholdContractOfferMapper ====================

    @Nested
    @DisplayName("FreeholdContractOfferMapper")
    class FreeholdContractOfferMapperTests {

        @Test
        @DisplayName("insertOffer inserts and selectByRegion returns it")
        void insertAndSelect() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int inserted = wrapper.freeholdContractOfferMapper()
                        .insertOffer(regionId, WORLD_ID, partyId(wrapper, PLAYER_B), PLAYER_B, 500.0);
                session.commit();
                Assertions.assertEquals(1, inserted);

                List<FreeholdContractOfferEntity> offers = wrapper.freeholdContractOfferMapper()
                        .selectByRegion(regionId, WORLD_ID);
                Assertions.assertNotNull(offers);
                Assertions.assertEquals(1, offers.size());
                Assertions.assertEquals(Party.personal(PLAYER_B), offers.getFirst().offerer());
                Assertions.assertEquals(500.0, offers.getFirst().offerPrice());
            }
        }

        @Test
        @DisplayName("existsByOfferer returns true when offer exists")
        void existsTrue() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);
            logic.placeOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 500.0, false);

            try (SqlSessionWrapper wrapper = database.openSession()) {
                Assertions.assertTrue(wrapper.freeholdContractOfferMapper()
                        .existsByOfferer(regionId, WORLD_ID, partyId(wrapper, PLAYER_B)));
            }
        }

        @Test
        @DisplayName("existsByOfferer returns false when no offer")
        void existsFalse() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);

            try (SqlSessionWrapper wrapper = database.openSession()) {
                Assertions.assertFalse(wrapper.freeholdContractOfferMapper()
                        .existsByOfferer(regionId, WORLD_ID, partyId(wrapper, PLAYER_B)));
            }
        }

        @Test
        @DisplayName("selectByOfferer returns specific offer")
        void selectByOfferer() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);
            logic.placeOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 500.0, false);

            try (SqlSessionWrapper wrapper = database.openSession()) {
                FreeholdContractOfferEntity offer = wrapper.freeholdContractOfferMapper()
                        .selectByOfferer(regionId, WORLD_ID, partyId(wrapper, PLAYER_B));
                Assertions.assertNotNull(offer);
                Assertions.assertEquals(500.0, offer.offerPrice());
            }
        }

        @Test
        @DisplayName("deleteOfferByOfferer removes one offerer's offer")
        void deleteByOfferer() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);
            logic.placeOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 500.0, false);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int deleted = wrapper.freeholdContractOfferMapper()
                        .deleteOfferByOfferer(regionId, WORLD_ID, partyId(wrapper, PLAYER_B));
                session.commit();
                Assertions.assertEquals(1, deleted);

                Assertions.assertFalse(wrapper.freeholdContractOfferMapper()
                        .existsByOfferer(regionId, WORLD_ID, partyId(wrapper, PLAYER_B)));
            }
        }

        @Test
        @DisplayName("deleteOffers removes all offers on region")
        void deleteAll() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);
            logic.placeOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 500.0, false);
            UUID playerC = UUID.randomUUID();
            logic.placeOffer(regionId, WORLD_ID, ActorContext.player(playerC, false), 600.0, false);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int deleted = wrapper.freeholdContractOfferMapper()
                        .deleteOffers(regionId, WORLD_ID);
                session.commit();
                Assertions.assertEquals(2, deleted);

                List<FreeholdContractOfferEntity> offers = wrapper.freeholdContractOfferMapper()
                        .selectByRegion(regionId, WORLD_ID);
                Assertions.assertTrue(offers == null || offers.isEmpty());
            }
        }

        @Test
        @DisplayName("deleteOtherOffers keeps excluded offerer")
        void deleteOthers() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);
            logic.placeOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 500.0, false);
            UUID playerC = UUID.randomUUID();
            logic.placeOffer(regionId, WORLD_ID, ActorContext.player(playerC, false), 600.0, false);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int deleted = wrapper.freeholdContractOfferMapper()
                        .deleteOtherOffers(regionId, WORLD_ID, partyId(wrapper, PLAYER_B));
                session.commit();
                Assertions.assertEquals(1, deleted);

                Assertions.assertTrue(wrapper.freeholdContractOfferMapper()
                        .existsByOfferer(regionId, WORLD_ID, partyId(wrapper, PLAYER_B)));
                Assertions.assertFalse(wrapper.freeholdContractOfferMapper()
                        .existsByOfferer(regionId, WORLD_ID, partyId(wrapper, playerC)));
            }
        }

        @Test
        @DisplayName("selectAllByOfferer returns outbound offers")
        void selectAllByOfferer() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);
            logic.placeOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 500.0, false);

            try (SqlSessionWrapper wrapper = database.openSession()) {
                List<OutboundOfferView> offers = wrapper.freeholdContractOfferMapper()
                        .selectAllByOfferer(partyId(wrapper, PLAYER_B));
                Assertions.assertFalse(offers.isEmpty());
                Assertions.assertEquals(regionId, offers.getFirst().worldGuardRegionId());
                Assertions.assertEquals(500.0, offers.getFirst().offerPrice());
            }
        }

        @Test
        @DisplayName("selectAllByTitleHolder returns inbound offers")
        void selectAllByTitleHolder() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);
            logic.placeOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 500.0, false);

            try (SqlSessionWrapper wrapper = database.openSession()) {
                List<InboundOfferView> offers = wrapper.freeholdContractOfferMapper()
                        .selectAllByTitleHolder(partyId(wrapper, PLAYER_A));
                Assertions.assertFalse(offers.isEmpty());
                Assertions.assertEquals(regionId, offers.getFirst().worldGuardRegionId());
                Assertions.assertEquals(Party.personal(PLAYER_B), offers.getFirst().offerer());
            }
        }
    }

    // ==================== FreeholdContractOfferPaymentMapper ====================

    @Nested
    @DisplayName("FreeholdContractOfferPaymentMapper")
    class FreeholdContractOfferPaymentMapperTests {

        @Test
        @DisplayName("insertPayment inserts and selectByRegion returns it")
        void insertAndSelect() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);
            logic.placeOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 500.0, false);

            LocalDateTime deadline = LocalDateTime.now().plusDays(1);
            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int inserted = wrapper.freeholdContractOfferPaymentMapper()
                        .insertPayment(regionId, WORLD_ID, partyId(wrapper, PLAYER_B), 0, deadline, 500.0, null);
                session.commit();
                Assertions.assertEquals(1, inserted);

                FreeholdContractOfferPaymentEntity entity = wrapper.freeholdContractOfferPaymentMapper()
                        .selectByRegion(regionId, WORLD_ID);
                Assertions.assertNotNull(entity);
                Assertions.assertEquals(Party.personal(PLAYER_B), entity.offerer());
            }
        }

        @Test
        @DisplayName("selectByRegion returns null when no payment")
        void selectByRegionNull() {
            try (SqlSessionWrapper wrapper = database.openSession()) {
                FreeholdContractOfferPaymentEntity entity = wrapper.freeholdContractOfferPaymentMapper()
                        .selectByRegion("nonexistent", WORLD_ID);
                Assertions.assertNull(entity);
            }
        }

        @Test
        @DisplayName("existsByRegion returns true when payment exists")
        void existsTrue() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);
            logic.placeOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 500.0, false);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                wrapper.freeholdContractOfferPaymentMapper()
                        .insertPayment(regionId, WORLD_ID, partyId(wrapper, PLAYER_B), 0, LocalDateTime.now().plusDays(1), 500.0, null);
                session.commit();

                Assertions.assertTrue(wrapper.freeholdContractOfferPaymentMapper()
                        .existsByRegion(regionId, WORLD_ID));
            }
        }

        @Test
        @DisplayName("existsByRegion returns false when no payment")
        void existsFalse() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);

            try (SqlSessionWrapper wrapper = database.openSession()) {
                Assertions.assertFalse(wrapper.freeholdContractOfferPaymentMapper()
                        .existsByRegion(regionId, WORLD_ID));
            }
        }

        @Test
        @DisplayName("updatePayment updates current payment amount")
        void updatePayment() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);
            logic.placeOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 500.0, false);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                wrapper.freeholdContractOfferPaymentMapper()
                        .insertPayment(regionId, WORLD_ID, partyId(wrapper, PLAYER_B), 0, LocalDateTime.now().plusDays(1), 500.0, null);
                session.commit();

                int updated = wrapper.freeholdContractOfferPaymentMapper()
                        .updatePayment(regionId, WORLD_ID, partyId(wrapper, PLAYER_B), 200.0);
                session.commit();
                Assertions.assertEquals(1, updated);

                FreeholdContractOfferPaymentEntity entity = wrapper.freeholdContractOfferPaymentMapper()
                        .selectByRegion(regionId, WORLD_ID);
                Assertions.assertEquals(200.0, entity.currentPayment());
            }
        }

        @Test
        @DisplayName("deleteByRegion removes payment")
        void deleteByRegion() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);
            logic.placeOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 500.0, false);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                wrapper.freeholdContractOfferPaymentMapper()
                        .insertPayment(regionId, WORLD_ID, partyId(wrapper, PLAYER_B), 0, LocalDateTime.now().plusDays(1), 500.0, null);
                session.commit();

                int deleted = wrapper.freeholdContractOfferPaymentMapper()
                        .deleteByRegion(regionId, WORLD_ID);
                session.commit();
                Assertions.assertEquals(1, deleted);

                Assertions.assertFalse(wrapper.freeholdContractOfferPaymentMapper()
                        .existsByRegion(regionId, WORLD_ID));
            }
        }

        @Test
        @DisplayName("deleteByOfferId removes payment by offer PK")
        void deleteByOfferId() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);
            logic.placeOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 500.0, false);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                wrapper.freeholdContractOfferPaymentMapper()
                        .insertPayment(regionId, WORLD_ID, partyId(wrapper, PLAYER_B), 0, LocalDateTime.now().plusDays(1), 500.0, null);
                session.commit();

                FreeholdContractOfferPaymentEntity entity = wrapper.freeholdContractOfferPaymentMapper()
                        .selectByRegion(regionId, WORLD_ID);
                int deleted = wrapper.freeholdContractOfferPaymentMapper()
                        .deleteByOfferId(entity.offerId());
                session.commit();
                Assertions.assertEquals(1, deleted);
            }
        }

        @Test
        @DisplayName("selectAllExpired returns expired payments")
        void selectExpired() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);
            logic.placeOffer(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 500.0, false);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                wrapper.freeholdContractOfferPaymentMapper()
                        .insertPayment(regionId, WORLD_ID, partyId(wrapper, PLAYER_B), 0, LocalDateTime.now().minusDays(1), 500.0, null);
                session.commit();

                List<FreeholdContractOfferPaymentEntity> expired = wrapper.freeholdContractOfferPaymentMapper()
                        .selectAllExpired();
                Assertions.assertFalse(expired.isEmpty());
            }
        }
    }

    // ==================== FreeholdContractBidPaymentMapper ====================

    @Nested
    @DisplayName("FreeholdContractBidPaymentMapper")
    class FreeholdContractBidPaymentMapperTests {

        @Test
        @DisplayName("insertPayment inserts and selectByRegion returns it")
        void insertAndSelect() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);
            logic.createAuction(regionId, WORLD_ID, ActorContext.player(AUTHORITY, false), 3600, 3600, 100.0, 10.0);
            logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 200.0, false);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int inserted = wrapper.freeholdContractBidPaymentMapper()
                        .insertPayment(regionId, WORLD_ID, partyId(wrapper, PLAYER_B), 0, LocalDateTime.now().plusDays(1), 200.0);
                session.commit();
                Assertions.assertEquals(1, inserted);

                FreeholdContractBidPaymentEntity entity = wrapper.freeholdContractBidPaymentMapper()
                        .selectByRegion(regionId, WORLD_ID);
                Assertions.assertNotNull(entity);
                Assertions.assertEquals(Party.personal(PLAYER_B), entity.bidder());
            }
        }

        @Test
        @DisplayName("selectByRegion returns null when no payment")
        void selectByRegionNull() {
            try (SqlSessionWrapper wrapper = database.openSession()) {
                FreeholdContractBidPaymentEntity entity = wrapper.freeholdContractBidPaymentMapper()
                        .selectByRegion("nonexistent", WORLD_ID);
                Assertions.assertNull(entity);
            }
        }

        @Test
        @DisplayName("existsByRegion returns true when payment exists")
        void existsTrue() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);
            logic.createAuction(regionId, WORLD_ID, ActorContext.player(AUTHORITY, false), 3600, 3600, 100.0, 10.0);
            logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 200.0, false);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                wrapper.freeholdContractBidPaymentMapper()
                        .insertPayment(regionId, WORLD_ID, partyId(wrapper, PLAYER_B), 0, LocalDateTime.now().plusDays(1), 200.0);
                session.commit();

                Assertions.assertTrue(wrapper.freeholdContractBidPaymentMapper()
                        .existsByRegion(regionId, WORLD_ID));
            }
        }

        @Test
        @DisplayName("existsByRegion returns false when no payment")
        void existsFalse() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);

            try (SqlSessionWrapper wrapper = database.openSession()) {
                Assertions.assertFalse(wrapper.freeholdContractBidPaymentMapper()
                        .existsByRegion(regionId, WORLD_ID));
            }
        }

        @Test
        @DisplayName("updatePayment updates current payment")
        void updatePayment() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);
            logic.createAuction(regionId, WORLD_ID, ActorContext.player(AUTHORITY, false), 3600, 3600, 100.0, 10.0);
            logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 200.0, false);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                wrapper.freeholdContractBidPaymentMapper()
                        .insertPayment(regionId, WORLD_ID, partyId(wrapper, PLAYER_B), 0, LocalDateTime.now().plusDays(1), 200.0);
                session.commit();

                int updated = wrapper.freeholdContractBidPaymentMapper()
                        .updatePayment(regionId, WORLD_ID, partyId(wrapper, PLAYER_B), 100.0);
                session.commit();
                Assertions.assertEquals(1, updated);

                FreeholdContractBidPaymentEntity entity = wrapper.freeholdContractBidPaymentMapper()
                        .selectByRegion(regionId, WORLD_ID);
                Assertions.assertEquals(100.0, entity.currentPayment());
            }
        }

        @Test
        @DisplayName("deleteByRegion removes payment")
        void deleteByRegion() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);
            logic.createAuction(regionId, WORLD_ID, ActorContext.player(AUTHORITY, false), 3600, 3600, 100.0, 10.0);
            logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 200.0, false);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                wrapper.freeholdContractBidPaymentMapper()
                        .insertPayment(regionId, WORLD_ID, partyId(wrapper, PLAYER_B), 0, LocalDateTime.now().plusDays(1), 200.0);
                session.commit();

                int deleted = wrapper.freeholdContractBidPaymentMapper()
                        .deleteByRegion(regionId, WORLD_ID);
                session.commit();
                Assertions.assertEquals(1, deleted);
            }
        }

        @Test
        @DisplayName("deleteByBidId removes payment by bid PK")
        void deleteByBidId() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);
            logic.createAuction(regionId, WORLD_ID, ActorContext.player(AUTHORITY, false), 3600, 3600, 100.0, 10.0);
            logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 200.0, false);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                wrapper.freeholdContractBidPaymentMapper()
                        .insertPayment(regionId, WORLD_ID, partyId(wrapper, PLAYER_B), 0, LocalDateTime.now().plusDays(1), 200.0);
                session.commit();

                FreeholdContractBidPaymentEntity entity = wrapper.freeholdContractBidPaymentMapper()
                        .selectByRegion(regionId, WORLD_ID);
                int deleted = wrapper.freeholdContractBidPaymentMapper()
                        .deleteByBidId(entity.bidId());
                session.commit();
                Assertions.assertEquals(1, deleted);
            }
        }

        @Test
        @DisplayName("selectAllExpired returns expired payments")
        void selectExpired() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);
            logic.createAuction(regionId, WORLD_ID, ActorContext.player(AUTHORITY, false), 3600, 3600, 100.0, 10.0);
            logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 200.0, false);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                wrapper.freeholdContractBidPaymentMapper()
                        .insertPayment(regionId, WORLD_ID, partyId(wrapper, PLAYER_B), 0, LocalDateTime.now().minusDays(1), 200.0);
                session.commit();

                List<FreeholdContractBidPaymentEntity> expired = wrapper.freeholdContractBidPaymentMapper()
                        .selectAllExpired();
                Assertions.assertFalse(expired.isEmpty());
            }
        }

        @Test
        @DisplayName("insertNextPayment inserts payment for next highest bidder")
        void insertNextPayment() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);
            logic.createAuction(regionId, WORLD_ID, ActorContext.player(AUTHORITY, false), 3600, 3600, 100.0, 10.0);
            logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_C, false), 150.0, false);
            logic.performBid(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), 200.0, false);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                FreeholdContractAuctionEntity auction = wrapper.freeholdContractAuctionMapper()
                        .selectActiveByRegion(regionId, WORLD_ID);
                int inserted = wrapper.freeholdContractBidPaymentMapper()
                        .insertNextPayment(auction.freeholdContractAuctionId(), 200.0,
                                LocalDateTime.now().plusDays(1));
                session.commit();
                Assertions.assertEquals(1, inserted);

                FreeholdContractBidPaymentEntity entity = wrapper.freeholdContractBidPaymentMapper()
                        .selectByRegion(regionId, WORLD_ID);
                Assertions.assertNotNull(entity);
                Assertions.assertEquals(Party.personal(PLAYER_C), entity.bidder());
                Assertions.assertEquals(150.0, entity.bidPrice());
            }
        }
    }

    // ==================== FreeholdContractSanctionedAuctioneerMapper ====================

    @Nested
    @DisplayName("FreeholdContractSanctionedAuctioneerMapper")
    class SanctionedAuctioneerMapperTests {

        @Test
        @DisplayName("insert and existsByRegionAndAuctioneer")
        void insertAndExists() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int inserted = wrapper.freeholdContractSanctionedAuctioneerMapper()
                        .insert(regionId, WORLD_ID, PLAYER_B);
                session.commit();
                Assertions.assertEquals(1, inserted);

                Assertions.assertTrue(wrapper.freeholdContractSanctionedAuctioneerMapper()
                        .existsByRegionAndAuctioneer(regionId, WORLD_ID, PLAYER_B));
            }
        }

        @Test
        @DisplayName("existsByRegionAndAuctioneer returns false when not inserted")
        void existsFalse() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);

            try (SqlSessionWrapper wrapper = database.openSession()) {
                Assertions.assertFalse(wrapper.freeholdContractSanctionedAuctioneerMapper()
                        .existsByRegionAndAuctioneer(regionId, WORLD_ID, PLAYER_B));
            }
        }

        @Test
        @DisplayName("deleteByRegionAndAuctioneer removes one auctioneer")
        void deleteOne() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                wrapper.freeholdContractSanctionedAuctioneerMapper()
                        .insert(regionId, WORLD_ID, PLAYER_B);
                session.commit();

                int deleted = wrapper.freeholdContractSanctionedAuctioneerMapper()
                        .deleteByRegionAndAuctioneer(regionId, WORLD_ID, PLAYER_B);
                session.commit();
                Assertions.assertEquals(1, deleted);

                Assertions.assertFalse(wrapper.freeholdContractSanctionedAuctioneerMapper()
                        .existsByRegionAndAuctioneer(regionId, WORLD_ID, PLAYER_B));
            }
        }

        @Test
        @DisplayName("deleteAllByRegion removes all auctioneers")
        void deleteAll() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                wrapper.freeholdContractSanctionedAuctioneerMapper()
                        .insert(regionId, WORLD_ID, PLAYER_A);
                wrapper.freeholdContractSanctionedAuctioneerMapper()
                        .insert(regionId, WORLD_ID, PLAYER_B);
                session.commit();

                int deleted = wrapper.freeholdContractSanctionedAuctioneerMapper()
                        .deleteAllByRegion(regionId, WORLD_ID);
                session.commit();
                Assertions.assertEquals(2, deleted);
            }
        }
    }

    // ==================== FreeholdHistoryMapper ====================

    @Nested
    @DisplayName("FreeholdHistoryMapper")
    class FreeholdHistoryMapperTests {

        @Test
        @DisplayName("insert records freehold history")
        void insert() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int authorityPartyId = wrapper.partyMapper().findOrInsert(Party.personal(AUTHORITY));
                int inserted = wrapper.freeholdHistoryMapper()
                        .insert(regionId, WORLD_ID, "BUY", partyId(wrapper, PLAYER_B), authorityPartyId, 1000.0);
                session.commit();
                Assertions.assertEquals(1, inserted);
            }
        }

        @Test
        @DisplayName("selectLastFreeholdPrice returns last freehold price")
        void selectLastPrice() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int authorityPartyId = wrapper.partyMapper().findOrInsert(Party.personal(AUTHORITY));
                wrapper.freeholdHistoryMapper()
                        .insert(regionId, WORLD_ID, "BUY", partyId(wrapper, PLAYER_B), authorityPartyId, 1000.0);
                wrapper.freeholdHistoryMapper()
                        .insert(regionId, WORLD_ID, "BUY", partyId(wrapper, PLAYER_A), authorityPartyId, 2000.0);
                session.commit();

                Double lastPrice = wrapper.freeholdHistoryMapper()
                        .selectLastFreeholdPrice(regionId, WORLD_ID);
                Assertions.assertNotNull(lastPrice);
                Assertions.assertEquals(2000.0, lastPrice);
            }
        }

        @Test
        @DisplayName("selectLastFreeholdPrice ignores a later asking price: listing is not selling")
        void selectLastPriceIgnoresListing() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int authorityPartyId = wrapper.partyMapper().findOrInsert(Party.personal(AUTHORITY));
                wrapper.freeholdHistoryMapper()
                        .insert(regionId, WORLD_ID, "BUY", partyId(wrapper, PLAYER_B), authorityPartyId, 8205.0);
                wrapper.freeholdHistoryMapper()
                        .insert(regionId, WORLD_ID, "SET_TITLEHOLDER", partyId(wrapper, PLAYER_A), authorityPartyId, 0.0);
                wrapper.freeholdHistoryMapper()
                        .insert(regionId, WORLD_ID, "SET_PRICE", partyId(wrapper, AUTHORITY), authorityPartyId, 78000.0);
                session.commit();

                // The holder put the plot up for 78,000; nobody has paid that.
                Double lastPrice = wrapper.freeholdHistoryMapper()
                        .selectLastFreeholdPrice(regionId, WORLD_ID);
                Assertions.assertEquals(8205.0, lastPrice);
            }
        }

        @Test
        @DisplayName("selectLastFreeholdPrice returns null when a plot was listed but never bought")
        void selectLastPriceNullWhenOnlyListed() {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int authorityPartyId = wrapper.partyMapper().findOrInsert(Party.personal(AUTHORITY));
                wrapper.freeholdHistoryMapper()
                        .insert(regionId, WORLD_ID, "SET_PRICE", partyId(wrapper, AUTHORITY), authorityPartyId, 500.0);
                session.commit();

                Assertions.assertNull(wrapper.freeholdHistoryMapper()
                        .selectLastFreeholdPrice(regionId, WORLD_ID));
            }
        }

        @Test
        @DisplayName("selectLastFreeholdPrice returns null for no history")
        void selectLastPriceNull() {
            try (SqlSessionWrapper wrapper = database.openSession()) {
                Double lastPrice = wrapper.freeholdHistoryMapper()
                        .selectLastFreeholdPrice("nonexistent", WORLD_ID);
                Assertions.assertNull(lastPrice);
            }
        }
    }

    // ==================== LeaseholdHistoryMapper ====================

    @Nested
    @DisplayName("LeaseholdHistoryMapper")
    class LeaseholdHistoryMapperTests {

        @Test
        @DisplayName("insert records leasehold history")
        void insert() {
            String regionId = uniqueRegionId();
            createLeaseholdRegion(regionId, AUTHORITY);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int landlordPartyId = wrapper.partyMapper().findOrInsert(Party.personal(AUTHORITY));
                int inserted = wrapper.leaseholdHistoryMapper()
                        .insert(regionId, WORLD_ID, "RENT", PLAYER_A, landlordPartyId,
                                200.0, 86400L, 5);
                session.commit();
                Assertions.assertEquals(1, inserted);
            }
        }

        @Test
        @DisplayName("insert with null optional fields")
        void insertNulls() {
            String regionId = uniqueRegionId();
            createLeaseholdRegion(regionId, AUTHORITY);

            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int landlordPartyId = wrapper.partyMapper().findOrInsert(Party.personal(AUTHORITY));
                int inserted = wrapper.leaseholdHistoryMapper()
                        .insert(regionId, WORLD_ID, "LEASEHOLD_EXPIRY", PLAYER_A, landlordPartyId,
                                null, null, null);
                session.commit();
                Assertions.assertEquals(1, inserted);
            }
        }
    }

    // ==================== Leasehold landlord as a party ====================

    @Nested
    @DisplayName("Leasehold landlord as a party")
    class LeaseLandlordPartyTests {

        private static final String POLICE = "police";

        private static void insertPoliceGroup() throws SQLException {
            try (SqlSessionWrapper wrapper = database.openSession(true)) {
                TestParties.insertGroup(wrapper.session().getConnection(), "police", 42, AccountKind.GOVERNMENT);
            }
        }

        private static int queryInt(String sql) throws SQLException {
            try (SqlSessionWrapper wrapper = database.openSession(true);
                 Statement statement = wrapper.session().getConnection().createStatement();
                 ResultSet resultSet = statement.executeQuery(sql)) {
                resultSet.next();
                return resultSet.getInt(1);
            }
        }

        @Test
        @DisplayName("a lease reads back the landlord it was created with, of every kind")
        void lease_landlordRoundTripsForEachKind() throws SQLException {
            insertPoliceGroup();
            List<Party> landlords = List.of(
                    Party.personal(PLAYER_A),
                    Party.account(42, AccountKind.GOVERNMENT),
                    Party.group(POLICE, 42, AccountKind.GOVERNMENT));
            for (Party landlord : landlords) {
                String regionId = uniqueRegionId();
                Assertions.assertTrue(logic.createLeasehold(regionId, WORLD_ID, 200.0, 86400, 5, landlord));
                try (SqlSessionWrapper wrapper = database.openSession()) {
                    LeaseholdContractEntity lease = wrapper.leaseholdContractMapper()
                            .selectByRegion(regionId, WORLD_ID);
                    Assertions.assertNotNull(lease);
                    Assertions.assertEquals(landlord, lease.landlord());
                }
            }
        }

        @Test
        @DisplayName("two leases with the same landlord share one Party row")
        void lease_twoLeasesShareOnePartyRow() throws SQLException {
            Party.Account landlord = Party.account(7, AccountKind.BUSINESS);
            Assertions.assertTrue(logic.createLeasehold(uniqueRegionId(), WORLD_ID, 200.0, 86400, 5, landlord));
            Assertions.assertTrue(logic.createLeasehold(uniqueRegionId(), WORLD_ID, 300.0, 86400, 5, landlord));
            Assertions.assertEquals(1, queryInt("SELECT COUNT(*) FROM Party"));
        }

        @Test
        @DisplayName("a history row of a vacant lease stores no tenant")
        void history_withoutTenantStoresNull() throws SQLException {
            String regionId = uniqueRegionId();
            createLeaseholdRegion(regionId, AUTHORITY);
            Assertions.assertInstanceOf(RealtyBackend.SetDurationResult.Success.class,
                    logic.setDuration(regionId, WORLD_ID, 3600));

            try (SqlSessionWrapper wrapper = database.openSession(true);
                 Statement statement = wrapper.session().getConnection().createStatement();
                 ResultSet resultSet = statement.executeQuery("""
                         SELECT tenantId, eventType
                         FROM LeaseholdHistory
                         ORDER BY historyId DESC
                         LIMIT 1
                         """)) {
                Assertions.assertTrue(resultSet.next());
                Assertions.assertEquals("SET_DURATION", resultSet.getString("eventType"));
                Assertions.assertNull(resultSet.getObject("tenantId"));
            }
        }

        @Test
        @DisplayName("a landlord with no Party row owns nothing, and asking does not create the row")
        void countByLandlord_unknownPartyIsZeroAndInsertsNothing() throws SQLException {
            createLeaseholdRegion(uniqueRegionId(), AUTHORITY);
            int partiesBefore = queryInt("SELECT COUNT(*) FROM Party");

            Party.Account stranger = Party.account(99, AccountKind.BUSINESS);
            Assertions.assertEquals(0, logic.countRegionsByLandlord(stranger));
            Assertions.assertEquals(0, logic.countOccupiedLeaseholdsByLandlord(stranger));
            Assertions.assertEquals(List.of(), logic.listRegionNamesByLandlord(stranger));
            Assertions.assertEquals(List.of(), logic.listModificationsAwaitingLandlord(Set.of(stranger)));

            Assertions.assertEquals(partiesBefore, queryInt("SELECT COUNT(*) FROM Party"));
        }
    }

    // ==================== Freehold authority as a party ====================

    @Nested
    @DisplayName("Freehold authority as a party")
    class FreeholdAuthorityPartyTests {

        @Test
        @DisplayName("a freehold reads back the authority it was created with, of every kind")
        void freehold_authorityRoundTripsForEachKind() throws SQLException {
            try (SqlSessionWrapper wrapper = database.openSession(true)) {
                TestParties.insertGroup(wrapper.session().getConnection(), "police", 42, AccountKind.GOVERNMENT);
            }
            List<Party> authorities = List.of(
                    Party.personal(PLAYER_A),
                    Party.account(42, AccountKind.GOVERNMENT),
                    Party.group("police", 42, AccountKind.GOVERNMENT));
            for (Party authority : authorities) {
                String regionId = uniqueRegionId();
                Assertions.assertTrue(logic.createFreehold(regionId, WORLD_ID, 1000.0, authority, (Party) null));
                try (SqlSessionWrapper wrapper = database.openSession()) {
                    FreeholdContractEntity freehold = wrapper.freeholdContractMapper()
                            .selectByRegion(regionId, WORLD_ID);
                    Assertions.assertNotNull(freehold);
                    Assertions.assertEquals(authority, freehold.authority());
                    FreeholdContractEntity locked = wrapper.freeholdContractMapper()
                            .selectByRegionForUpdate(regionId, WORLD_ID);
                    Assertions.assertNotNull(locked);
                    Assertions.assertEquals(authority, locked.authority());
                }
            }
        }

        @Test
        @DisplayName("the history of a sale keeps the authority party")
        void freeholdHistory_keepsTheAuthorityParty() {
            Party.Account authority = Party.account(42, AccountKind.GOVERNMENT);
            String regionId = uniqueRegionId();
            Assertions.assertTrue(logic.createFreehold(regionId, WORLD_ID, 1000.0, authority, (Party) null));

            Assertions.assertInstanceOf(RealtyBackend.BuyResult.Success.class,
                    logic.executeBuy(regionId, WORLD_ID, ActorContext.player(PLAYER_B, false), false));

            try (SqlSessionWrapper wrapper = database.openSession()) {
                List<FreeholdHistoryEntity> sales = wrapper.freeholdHistoryMapper()
                        .searchHistory(regionId, WORLD_ID, "BUY", null, null, 10, 0);
                Assertions.assertEquals(1, sales.size());
                Assertions.assertEquals(authority, sales.getFirst().authority());
            }
        }

        private static ResultSet newestFreeholdHistory(Statement statement) throws SQLException {
            return statement.executeQuery("""
                    SELECT p.playerUuid AS buyerId, h.eventType
                    FROM FreeholdHistory h
                    LEFT JOIN PersonalParty p ON p.partyId = h.buyerPartyId
                    ORDER BY historyId DESC
                    LIMIT 1
                    """);
        }

        @Test
        @DisplayName("a history row of a freehold with no title holder names no buyer")
        void freeholdHistory_withoutTitleholderStoresNullBuyer() throws SQLException {
            String regionId = uniqueRegionId();
            Assertions.assertTrue(logic.createFreehold(regionId, WORLD_ID, 1000.0,
                    Party.personal(AUTHORITY), (Party) null));
            Assertions.assertInstanceOf(RealtyBackend.SetPriceResult.Success.class,
                    logic.setPrice(regionId, WORLD_ID, 1500.0));

            try (SqlSessionWrapper wrapper = database.openSession(true);
                 Statement statement = wrapper.session().getConnection().createStatement();
                 ResultSet resultSet = newestFreeholdHistory(statement)) {
                Assertions.assertTrue(resultSet.next());
                Assertions.assertEquals("SET_PRICE", resultSet.getString("eventType"));
                Assertions.assertNull(resultSet.getObject("buyerId"));
            }
        }

        @Test
        @DisplayName("the price of a freehold whose authority is an account can be set and unset")
        void setPrice_onAFreeholdOfAnAccountAuthority_succeeds() {
            String regionId = uniqueRegionId();
            Assertions.assertTrue(logic.createFreehold(regionId, WORLD_ID, 1000.0,
                    Party.account(42, AccountKind.GOVERNMENT), (Party) null));
            Assertions.assertInstanceOf(RealtyBackend.SetPriceResult.Success.class,
                    logic.setPrice(regionId, WORLD_ID, 1500.0));
            Assertions.assertInstanceOf(RealtyBackend.UnsetPriceResult.Success.class,
                    logic.unsetPrice(regionId, WORLD_ID));
        }

        @Test
        @DisplayName("a history row of a freehold with a title holder names the title holder as buyer")
        void freeholdHistory_withTitleholderKeepsTheBuyer() throws SQLException {
            String regionId = uniqueRegionId();
            createFreeholdRegion(regionId, AUTHORITY, PLAYER_A);
            Assertions.assertInstanceOf(RealtyBackend.SetPriceResult.Success.class,
                    logic.setPrice(regionId, WORLD_ID, 1500.0));

            try (SqlSessionWrapper wrapper = database.openSession(true);
                 Statement statement = wrapper.session().getConnection().createStatement();
                 ResultSet resultSet = newestFreeholdHistory(statement)) {
                Assertions.assertTrue(resultSet.next());
                Assertions.assertEquals("SET_PRICE", resultSet.getString("eventType"));
                Assertions.assertEquals(PLAYER_A, resultSet.getObject("buyerId", UUID.class));
            }
        }
    }

    // ==================== Sale fee mappers ====================

    @Nested
    @DisplayName("Sale fee mappers")
    class SaleFeeMapperTests {

        private int registerRegion(String regionId) {
            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int id = wrapper.realtyRegionMapper().registerWorldGuardRegion(regionId, WORLD_ID);
                session.commit();
                return id;
            }
        }

        private int personalParty(UUID player) {
            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int id = wrapper.partyMapper().findOrInsert(Party.personal(player));
                session.commit();
                return id;
            }
        }

        private SaleFeeEntity lockedLine(int realtyRegionId, String regionName, int saleRef, int recipientPartyId) {
            return new SaleFeeEntity(0, "bid", saleRef, realtyRegionId, regionName, WORLD_ID, partyId(PLAYER_B),
                    PLAYER_B,
                    "fee", "levy:stamp-duty", recipientPartyId, FeeSide.BUYER, 5.0, 50.0,
                    "locked", null, 0, null, null);
        }

        @Test
        @DisplayName("upsert of the same recipient replaces its fee")
        void regionFee_upsertReplacesSameRecipient() {
            int regionId = registerRegion(uniqueRegionId());
            int recipient = personalParty(PLAYER_A);
            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                wrapper.regionFeeMapper().upsert(regionId, recipient, FeeSide.SELLER, 3.0, "titleholder", PLAYER_A, true);
                wrapper.regionFeeMapper().upsert(regionId, recipient, FeeSide.BUYER, 7.5, "agent", PLAYER_C, false);
                session.commit();

                List<RegionFeeEntity> fees = wrapper.regionFeeMapper().selectByRegion(regionId);
                Assertions.assertEquals(1, fees.size());
                RegionFeeEntity fee = fees.getFirst();
                Assertions.assertEquals(recipient, fee.recipientPartyId());
                Assertions.assertEquals(FeeSide.BUYER, fee.side());
                Assertions.assertEquals(7.5, fee.percent(), 0.0001);
                Assertions.assertEquals("agent", fee.role());
                Assertions.assertEquals(PLAYER_C, fee.setBy());
                Assertions.assertFalse(fee.approved());
            }
        }

        @Test
        @DisplayName("a line is claimed only once")
        void saleFee_claimOnlyOnce() {
            String regionName = uniqueRegionId();
            int regionId = registerRegion(regionName);
            int recipient = personalParty(PLAYER_A);
            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int saleFeeId = wrapper.saleFeeMapper().insert(lockedLine(regionId, regionName, 11, recipient));
                session.commit();
                Assertions.assertTrue(saleFeeId > 0);

                Assertions.assertEquals(0, wrapper.saleFeeMapper().claim(saleFeeId, 60, 24),
                        "a line of an uncompleted sale is not claimable");
                Assertions.assertEquals(1, wrapper.saleFeeMapper().markCompleted("bid", 11));
                Assertions.assertEquals(1, wrapper.saleFeeMapper().claim(saleFeeId, 60, 24));
                Assertions.assertEquals(0, wrapper.saleFeeMapper().claim(saleFeeId, 60, 24));
                session.commit();
            }
        }

        @Test
        @DisplayName("selectDue skips locked lines of a sale that has not completed")
        void saleFee_selectDue_skipsUncompletedLocked() {
            String regionName = uniqueRegionId();
            int regionId = registerRegion(regionName);
            int recipient = personalParty(PLAYER_A);
            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int pending = wrapper.saleFeeMapper().insert(lockedLine(regionId, regionName, 21, recipient));
                int completed = wrapper.saleFeeMapper().insert(lockedLine(regionId, regionName, 22, recipient));
                Assertions.assertEquals(1, wrapper.saleFeeMapper().markCompleted("bid", 22));
                session.commit();

                List<Integer> due = wrapper.saleFeeMapper()
                        .selectDue(60, 5)
                        .stream().map(SaleFeeEntity::saleFeeId).toList();
                Assertions.assertTrue(due.contains(completed), "a completed sale's line is due");
                Assertions.assertFalse(due.contains(pending), "an uncompleted sale's line is not due");
            }
        }

        @Test
        @DisplayName("deleteUnpaidBySale removes locked lines and keeps failed and completed ones")
        void saleFee_deleteUnpaidBySale_keepsFailedAndCompleted() {
            String regionName = uniqueRegionId();
            int regionId = registerRegion(regionName);
            int recipient = personalParty(PLAYER_A);
            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                int locked = wrapper.saleFeeMapper().insert(lockedLine(regionId, regionName, 41, recipient));
                int failed = wrapper.saleFeeMapper().insert(lockedLine(regionId, regionName, 41, recipient));
                Assertions.assertEquals(1, wrapper.saleFeeMapper().markFailed(failed, "archived account"));
                int completed = wrapper.saleFeeMapper().insert(lockedLine(regionId, regionName, 42, recipient));
                Assertions.assertEquals(1, wrapper.saleFeeMapper().markCompleted("bid", 42));
                session.commit();

                Assertions.assertEquals(1, wrapper.saleFeeMapper().deleteUnpaidBySale("bid", 41));
                Assertions.assertEquals(0, wrapper.saleFeeMapper().deleteUnpaidBySale("bid", 42));
                session.commit();

                List<Integer> left41 = wrapper.saleFeeMapper().selectBySale("bid", 41).stream()
                        .map(SaleFeeEntity::saleFeeId).toList();
                Assertions.assertEquals(List.of(failed), left41);
                Assertions.assertFalse(left41.contains(locked));
                Assertions.assertEquals(1, wrapper.saleFeeMapper().selectBySale("bid", 42).size());
                Assertions.assertEquals(completed, wrapper.saleFeeMapper().selectBySale("bid", 42).getFirst().saleFeeId());
            }
        }

        @Test
        @DisplayName("a line outlives its region, with the region id cleared")
        void saleFee_survivesRegionDelete() {
            String regionName = uniqueRegionId();
            int regionId = registerRegion(regionName);
            int recipient = personalParty(PLAYER_A);
            int saleFeeId;
            try (SqlSessionWrapper wrapper = database.openSession();
                 SqlSession session = wrapper.session()) {
                saleFeeId = wrapper.saleFeeMapper().insert(lockedLine(regionId, regionName, 31, recipient));
                session.commit();
            }

            Assertions.assertEquals(1, logic.deleteRegion(regionName, WORLD_ID));

            try (SqlSessionWrapper wrapper = database.openSession()) {
                List<SaleFeeEntity> lines = wrapper.saleFeeMapper().selectBySale("bid", 31);
                Assertions.assertEquals(1, lines.size());
                SaleFeeEntity line = lines.getFirst();
                Assertions.assertEquals(saleFeeId, line.saleFeeId());
                Assertions.assertNull(line.realtyRegionId());
                Assertions.assertEquals(regionName, line.regionName());
            }
        }
    }
}
