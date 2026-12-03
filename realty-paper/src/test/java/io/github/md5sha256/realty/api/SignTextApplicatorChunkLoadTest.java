package io.github.md5sha256.realty.api;

import io.github.md5sha256.realty.database.Database;
import io.github.md5sha256.realty.database.SqlSessionWrapper;
import io.github.md5sha256.realty.database.entity.RealtyRegionEntity;
import io.github.md5sha256.realty.database.entity.RealtySignEntity;
import io.github.md5sha256.realty.database.mapper.RealtyRegionMapper;
import io.github.md5sha256.realty.database.mapper.RealtySignMapper;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.SignSide;
import org.bukkit.block.sign.Side;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Chunk-load sign work: the profile is resolved on the database executor, the main thread only
 * touches blocks, and stale-sign deletes go back to the database executor.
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

    private final RecordingExecutor mainExec = new RecordingExecutor("main");
    private final RecordingExecutor dbExec = new RecordingExecutor("db");
    private final List<String> resolveThreads = new ArrayList<>();
    private final List<String> deleteThreads = new ArrayList<>();

    private World world;
    private Block block;
    private Sign sign;
    private SignSide side;
    private RealtySignMapper signMapper;
    private SignTextApplicator applicator;
    private final RealtySignEntity signEntity = new RealtySignEntity(WORLD_ID, 1, 64, 2, 7);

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

        RealtyBackend backend = mock(RealtyBackend.class);
        RealtyRegionEntity region = new RealtyRegionEntity(7, "plot", WORLD_ID);
        when(backend.getRegionWithState("plot", WORLD_ID)).thenReturn(
                new RealtyBackend.RegionWithState(region, RegionState.FOR_SALE, Map.of("region", "plot")));

        signMapper = mock(RealtySignMapper.class);
        when(signMapper.selectByChunk(WORLD_ID, 0, 0)).thenReturn(List.of(signEntity));
        when(signMapper.deleteByPosition(any(), anyInt(), anyInt(), anyInt())).thenAnswer(inv -> {
            deleteThreads.add(RecordingExecutor.current);
            return 1;
        });
        RealtyRegionMapper regionMapper = mock(RealtyRegionMapper.class);
        when(regionMapper.selectById(7)).thenReturn(region);
        SqlSessionWrapper session = mock(SqlSessionWrapper.class);
        when(session.realtySignMapper()).thenReturn(signMapper);
        when(session.realtyRegionMapper()).thenReturn(regionMapper);
        Database database = mock(Database.class);
        when(database.openSession(true)).thenReturn(session);

        world = mock(World.class);
        when(world.getUID()).thenReturn(WORLD_ID);
        when(world.isChunkLoaded(0, 0)).thenReturn(true);
        block = mock(Block.class);
        when(world.getBlockAt(1, 64, 2)).thenReturn(block);
        sign = mock(Sign.class);
        side = mock(SignSide.class);
        when(sign.getSide(Side.FRONT)).thenReturn(side);

        applicator = new SignTextApplicator(profiles, backend, database, new SignCache(),
                Logger.getLogger("test"));
    }

    @Test
    void profileIsResolvedOnDbExecutor_andMainOnlyAppliesLines() {
        when(block.getState(false)).thenReturn(sign);

        // Simulates the listener running the load on the db executor.
        dbExec.execute(() -> applicator.loadAndApplyChunkSigns(world, 0, 0, mainExec, dbExec));
        dbExec.drain();

        assertEquals(List.of("db"), resolveThreads, "resolved on the db executor");
        assertEquals(1, mainExec.queue.size(), "main-thread step was scheduled");
        mainExec.drain();
        assertEquals(List.of("db"), resolveThreads, "main step must not resolve again");

        org.mockito.ArgumentCaptor<Component> line = org.mockito.ArgumentCaptor.forClass(Component.class);
        verify(side, org.mockito.Mockito.times(4)).line(anyInt(), line.capture());
        assertEquals("Plot plot", PlainTextComponentSerializer.plainText().serialize(line.getAllValues().get(0)));
        assertEquals("second", PlainTextComponentSerializer.plainText().serialize(line.getAllValues().get(1)));
        assertEquals(Component.empty(), line.getAllValues().get(3));
        verify(sign).update();
        assertTrue(dbExec.queue.isEmpty(), "no stale cleanup for a live sign");
    }

    @Test
    void staleSignDelete_isSubmittedToDbExecutor() {
        when(block.getState(false)).thenReturn(mock(org.bukkit.block.BlockState.class));

        dbExec.execute(() -> applicator.loadAndApplyChunkSigns(world, 0, 0, mainExec, dbExec));
        dbExec.drain();
        mainExec.drain();

        // Detection ran on main, but nothing was written there.
        verify(signMapper, never()).deleteByPosition(any(), anyInt(), anyInt(), anyInt());
        assertEquals(1, dbExec.queue.size(), "delete submitted to db executor");

        dbExec.drain();
        verify(signMapper).deleteByPosition(WORLD_ID, 1, 64, 2);
        assertEquals(List.of("db"), deleteThreads);
    }

    @Test
    void unloadedBlock_isNeitherAppliedNorDeleted() {
        when(world.isChunkLoaded(0, 0)).thenReturn(false);

        dbExec.execute(() -> applicator.loadAndApplyChunkSigns(world, 0, 0, mainExec, dbExec));
        dbExec.drain();
        mainExec.drain();

        assertTrue(dbExec.queue.isEmpty());
        verify(sign, never()).update();
    }
}
