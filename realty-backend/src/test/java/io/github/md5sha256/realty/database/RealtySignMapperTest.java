package io.github.md5sha256.realty.database;

import io.github.md5sha256.realty.database.entity.RealtySignRegionEntity;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

class RealtySignMapperTest extends AbstractDatabaseTest {

    private static final UUID WORLD_ID = UUID.fromString("5a1e0000-0000-0000-0000-000000000001");
    private static final UUID OTHER_WORLD_ID = UUID.fromString("5a1e0000-0000-0000-0000-000000000002");

    private int plotId;
    private int shopId;

    @BeforeEach
    void regions() {
        try (SqlSessionWrapper session = database.openSession(true)) {
            session.realtyRegionMapper().registerWorldGuardRegion("plot", WORLD_ID);
            session.realtyRegionMapper().registerWorldGuardRegion("shop", OTHER_WORLD_ID);
            plotId = session.realtyRegionMapper().selectByWorldGuardRegion("plot", WORLD_ID).realtyRegionId();
            shopId = session.realtyRegionMapper().selectByWorldGuardRegion("shop", OTHER_WORLD_ID).realtyRegionId();
        }
    }

    private void sign(UUID worldId, int x, int y, int z, String region, UUID regionWorldId) {
        try (SqlSessionWrapper session = database.openSession(true)) {
            Assertions.assertEquals(1, session.realtySignMapper().insert(worldId, x, y, z, region, regionWorldId));
        }
    }

    private List<RealtySignRegionEntity> select(UUID worldId, ChunkBounds... chunks) {
        try (SqlSessionWrapper session = database.openSession(true)) {
            return session.realtySignMapper().selectByChunks(worldId, List.of(chunks)).stream()
                    .sorted(Comparator.comparingInt(RealtySignRegionEntity::blockX)
                            .thenComparingInt(RealtySignRegionEntity::blockZ))
                    .toList();
        }
    }

    @Test
    void returnsEachSignInTheChunkWithItsRegion() {
        sign(WORLD_ID, 0, 64, 0, "plot", WORLD_ID);
        sign(WORLD_ID, 15, 70, 15, "shop", OTHER_WORLD_ID);

        Assertions.assertEquals(List.of(
                new RealtySignRegionEntity(WORLD_ID, 0, 64, 0, plotId, "plot", WORLD_ID),
                new RealtySignRegionEntity(WORLD_ID, 15, 70, 15, shopId, "shop", OTHER_WORLD_ID)
        ), select(WORLD_ID, ChunkBounds.ofChunk(0, 0)));
    }

    @Test
    void leavesOutSignsJustOutsideTheChunk() {
        sign(WORLD_ID, 16, 64, 0, "plot", WORLD_ID);
        sign(WORLD_ID, 0, 64, 16, "plot", WORLD_ID);
        sign(WORLD_ID, -1, 64, 0, "plot", WORLD_ID);
        sign(WORLD_ID, 0, 64, -1, "plot", WORLD_ID);

        Assertions.assertEquals(List.of(), select(WORLD_ID, ChunkBounds.ofChunk(0, 0)));
    }

    @Test
    void negativeBlocksBelongToNegativeChunks() {
        sign(WORLD_ID, -1, 64, -16, "plot", WORLD_ID);
        sign(WORLD_ID, -16, 64, -1, "plot", WORLD_ID);
        sign(WORLD_ID, -17, 64, -1, "plot", WORLD_ID);

        Assertions.assertEquals(List.of(
                new RealtySignRegionEntity(WORLD_ID, -16, 64, -1, plotId, "plot", WORLD_ID),
                new RealtySignRegionEntity(WORLD_ID, -1, 64, -16, plotId, "plot", WORLD_ID)
        ), select(WORLD_ID, ChunkBounds.ofChunk(-1, -1)));
    }

    @Test
    void oneQueryCoversSeveralChunks() {
        sign(WORLD_ID, 1, 64, 1, "plot", WORLD_ID);       // chunk (0, 0)
        sign(WORLD_ID, 33, 64, 1, "plot", WORLD_ID);      // chunk (2, 0)
        sign(WORLD_ID, 17, 64, 1, "plot", WORLD_ID);      // chunk (1, 0), not asked for
        // Chunk (0, 2): its x is chunk (0, 0)'s and its z is neither's, so the ranges pair per chunk.
        sign(WORLD_ID, 1, 64, 33, "plot", WORLD_ID);

        Assertions.assertEquals(List.of(
                new RealtySignRegionEntity(WORLD_ID, 1, 64, 1, plotId, "plot", WORLD_ID),
                new RealtySignRegionEntity(WORLD_ID, 33, 64, 1, plotId, "plot", WORLD_ID)
        ), select(WORLD_ID, ChunkBounds.ofChunk(0, 0), ChunkBounds.ofChunk(2, 0)));
    }

    @Test
    void leavesOutTheSameChunkInAnotherWorld() {
        sign(OTHER_WORLD_ID, 1, 64, 1, "plot", WORLD_ID);

        Assertions.assertEquals(List.of(), select(WORLD_ID, ChunkBounds.ofChunk(0, 0)));
    }
}
