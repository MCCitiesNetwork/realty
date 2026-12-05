package io.github.md5sha256.realty.api;

import io.github.md5sha256.realty.database.ChunkBounds;
import io.github.md5sha256.realty.database.Database;
import io.github.md5sha256.realty.database.SqlSessionWrapper;
import io.github.md5sha256.realty.database.entity.RealtyRegionEntity;
import io.github.md5sha256.realty.database.entity.RealtySignRegionEntity;
import io.github.md5sha256.realty.database.mapper.RealtySignMapper;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.block.sign.SignSide;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.logging.Logger;
import java.util.stream.IntStream;

/**
 * Chunk-load sign work: the signs of a batch of chunks are read in one query, each region's state
 * is looked up once, profiles resolve on the database executor, and the main thread only touches
 * blocks and the cache. Stale-sign deletes go back to the database executor.
 */
class SignTextApplicatorChunkLoadTest {

    /** Queues tasks; running them marks which executor the task body executes under. */
    private static final class RecordingExecutor implements Executor {
        static String current = "caller";
        final String name;
        final Queue<Runnable> queue = new ArrayDeque<>();

        RecordingExecutor(String name) {
            this.name = name;
        }

        @Override
        public void execute(Runnable command) {
            queue.add(command);
        }

        void drain() {
            while (!queue.isEmpty()) {
                String previous = current;
                current = name;
                try {
                    queue.poll().run();
                } finally {
                    current = previous;
                }
            }
        }
    }

    private static final UUID WORLD_ID = UUID.randomUUID();
    private static final List<ChunkBounds> CHUNK_0_0 = List.of(ChunkBounds.ofChunk(0, 0));

    private final RecordingExecutor mainExec = new RecordingExecutor("main");
    private final RecordingExecutor dbExec = new RecordingExecutor("db");
    private final List<String> resolveThreads = new ArrayList<>();
    private final List<String> deleteThreads = new ArrayList<>();
    private final RealtySignRegionEntity plotSign = new RealtySignRegionEntity(WORLD_ID, 1, 64, 2, 7, "plot", WORLD_ID);

    private World world;
    private Block block;
    private Sign sign;
    private SignSide side;
    private RealtyBackend backend;
    private RealtySignMapper signMapper;
    private SignCache signCache;
    private SignTextApplicator applicator;

    @BeforeEach
    void setUp() {
        RegionProfileService profiles = new RegionProfileService(Logger.getLogger("test")) {
            @Override
            public ResolvedSignProfile resolveSignProfile(String regionId, RegionState state,
                                                          Map<String, String> placeholders) {
                resolveThreads.add(RecordingExecutor.current);
                return super.resolveSignProfile(regionId, state, placeholders);
            }
        };
        profiles.setGlobalSignProfile(RegionState.ALL,
                new SignProfile(List.of("Plot <region>", "second"), List.of(), null));

        backend = Mockito.mock(RealtyBackend.class);
        Mockito.when(backend.getRegionWithState("plot", WORLD_ID)).thenReturn(new RealtyBackend.RegionWithState(
                new RealtyRegionEntity(7, "plot", WORLD_ID), RegionState.FOR_SALE, Map.of("region", "plot")));

        signMapper = Mockito.mock(RealtySignMapper.class);
        Mockito.when(signMapper.selectByChunks(WORLD_ID, CHUNK_0_0)).thenReturn(List.of(plotSign));
        Mockito.when(signMapper.deleteByPosition(ArgumentMatchers.any(), ArgumentMatchers.anyInt(),
                ArgumentMatchers.anyInt(), ArgumentMatchers.anyInt())).thenAnswer(inv -> {
            deleteThreads.add(RecordingExecutor.current);
            return 1;
        });
        SqlSessionWrapper session = Mockito.mock(SqlSessionWrapper.class);
        Mockito.when(session.realtySignMapper()).thenReturn(signMapper);
        Database database = Mockito.mock(Database.class);
        Mockito.when(database.openSession(true)).thenReturn(session);

        world = Mockito.mock(World.class);
        Mockito.when(world.getUID()).thenReturn(WORLD_ID);
        Mockito.when(world.isChunkLoaded(0, 0)).thenReturn(true);
        block = Mockito.mock(Block.class);
        Mockito.when(world.getBlockAt(1, 64, 2)).thenReturn(block);
        sign = Mockito.mock(Sign.class);
        side = Mockito.mock(SignSide.class);
        Mockito.when(sign.getSide(Side.FRONT)).thenReturn(side);
        Mockito.when(side.line(ArgumentMatchers.anyInt())).thenReturn(Component.empty());

        signCache = new SignCache();
        applicator = new SignTextApplicator(profiles, backend, database, signCache, Logger.getLogger("test"));
    }

    private void load(List<ChunkBounds> chunks) {
        dbExec.execute(() -> applicator.loadAndApplyChunkSigns(world, chunks, mainExec, dbExec));
        dbExec.drain();
    }

    @Test
    void profileIsResolvedOnDbExecutor_andMainOnlyAppliesLines() {
        Mockito.when(block.getState(false)).thenReturn(sign);

        load(CHUNK_0_0);

        Assertions.assertEquals(List.of("db"), resolveThreads, "resolved on the db executor");
        Assertions.assertEquals(1, mainExec.queue.size(), "main-thread step was scheduled");
        mainExec.drain();
        Assertions.assertEquals(List.of("db"), resolveThreads, "main step must not resolve again");

        // The blank sign's last two lines already match, so only the first two are written.
        ArgumentCaptor<Component> first = ArgumentCaptor.forClass(Component.class);
        ArgumentCaptor<Component> second = ArgumentCaptor.forClass(Component.class);
        Mockito.verify(side).line(ArgumentMatchers.eq(0), first.capture());
        Mockito.verify(side).line(ArgumentMatchers.eq(1), second.capture());
        Mockito.verify(side, Mockito.never()).line(ArgumentMatchers.eq(3), ArgumentMatchers.any());
        Assertions.assertEquals("Plot plot", PlainTextComponentSerializer.plainText().serialize(first.getValue()));
        Assertions.assertEquals("second", PlainTextComponentSerializer.plainText().serialize(second.getValue()));
        Mockito.verify(sign).update();
        Assertions.assertTrue(dbExec.queue.isEmpty(), "no stale cleanup for a live sign");
    }

    @Test
    void aChunkWithNoSignSchedulesNothing() {
        Mockito.when(signMapper.selectByChunks(WORLD_ID, CHUNK_0_0)).thenReturn(List.of());

        load(CHUNK_0_0);

        Assertions.assertTrue(mainExec.queue.isEmpty());
        Mockito.verifyNoInteractions(backend);
    }

    @Test
    void signsOfOneRegionLookItsStateUpOnce() {
        RealtySignRegionEntity second = new RealtySignRegionEntity(WORLD_ID, 3, 64, 4, 7, "plot", WORLD_ID);
        Mockito.when(signMapper.selectByChunks(WORLD_ID, CHUNK_0_0)).thenReturn(List.of(plotSign, second));

        load(CHUNK_0_0);

        Mockito.verify(backend, Mockito.times(1)).getRegionWithState("plot", WORLD_ID);
    }

    @Test
    void aLargeBatchIsReadInBoundedQueries() {
        List<ChunkBounds> chunks = IntStream.range(0, 65).mapToObj(x -> ChunkBounds.ofChunk(x, 0)).toList();
        Mockito.when(signMapper.selectByChunks(ArgumentMatchers.eq(WORLD_ID), ArgumentMatchers.any()))
                .thenReturn(List.of());

        load(chunks);

        Mockito.verify(signMapper).selectByChunks(WORLD_ID, chunks.subList(0, 64));
        Mockito.verify(signMapper).selectByChunks(WORLD_ID, chunks.subList(64, 65));
    }

    @Test
    void theSignIsCachedOnTheMainThread_onceItsChunkIsSeenLoaded() {
        Mockito.when(block.getState(false)).thenReturn(sign);

        load(CHUNK_0_0);
        Assertions.assertNull(signCache.get(WORLD_ID, 1, 64, 2), "not cached from the db thread");

        mainExec.drain();
        Assertions.assertEquals(new SignCache.SignCacheEntry(7, "plot", WORLD_ID), signCache.get(WORLD_ID, 1, 64, 2));
    }

    @Test
    void aSignWhoseChunkUnloadedBeforeTheQueryReturnedIsNotCached() {
        Mockito.when(block.getState(false)).thenReturn(sign);

        load(CHUNK_0_0);
        Mockito.when(world.isChunkLoaded(0, 0)).thenReturn(false);
        mainExec.drain();

        Assertions.assertNull(signCache.get(WORLD_ID, 1, 64, 2));
    }

    @Test
    void aSignOfARegionWithNoContractIsCachedButNotWritten() {
        Mockito.when(backend.getRegionWithState("plot", WORLD_ID)).thenReturn(null);
        Mockito.when(block.getState(false)).thenReturn(sign);

        load(CHUNK_0_0);
        mainExec.drain();

        Assertions.assertNotNull(signCache.get(WORLD_ID, 1, 64, 2), "still a registered sign for clicks");
        Mockito.verify(sign, Mockito.never()).update();
    }

    @Test
    void staleSignDelete_isSubmittedToDbExecutor() {
        Mockito.when(block.getState(false)).thenReturn(Mockito.mock(BlockState.class));

        load(CHUNK_0_0);
        mainExec.drain();

        // Detection ran on main, but nothing was written there.
        Mockito.verify(signMapper, Mockito.never()).deleteByPosition(ArgumentMatchers.any(),
                ArgumentMatchers.anyInt(), ArgumentMatchers.anyInt(), ArgumentMatchers.anyInt());
        Assertions.assertEquals(1, dbExec.queue.size(), "delete submitted to db executor");

        dbExec.drain();
        Mockito.verify(signMapper).deleteByPosition(WORLD_ID, 1, 64, 2);
        Assertions.assertEquals(List.of("db"), deleteThreads);
        Assertions.assertNull(signCache.get(WORLD_ID, 1, 64, 2));
    }

    @Test
    void unloadedBlock_isNeitherAppliedNorDeleted() {
        Mockito.when(world.isChunkLoaded(0, 0)).thenReturn(false);

        load(CHUNK_0_0);
        mainExec.drain();

        Assertions.assertTrue(dbExec.queue.isEmpty());
        Mockito.verify(sign, Mockito.never()).update();
    }
}
