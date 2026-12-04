package io.github.md5sha256.realty.api;

import io.github.md5sha256.realty.database.ChunkBounds;
import org.bukkit.World;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.Executor;

/**
 * The chunk loads of one tick share one database task per world.
 */
class ChunkSignBatcherTest {

    private static final class QueueExecutor implements Executor {
        final Queue<Runnable> queue = new ArrayDeque<>();

        @Override
        public void execute(Runnable command) {
            queue.add(command);
        }

        void drain() {
            while (!queue.isEmpty()) {
                queue.poll().run();
            }
        }
    }

    private final QueueExecutor mainExec = new QueueExecutor();
    private final QueueExecutor dbExec = new QueueExecutor();
    private SignTextApplicator applicator;
    private World overworld;
    private World nether;
    private ChunkSignBatcher batcher;

    @BeforeEach
    void setUp() {
        applicator = Mockito.mock(SignTextApplicator.class);
        overworld = Mockito.mock(World.class);
        Mockito.when(overworld.getUID()).thenReturn(UUID.randomUUID());
        nether = Mockito.mock(World.class);
        Mockito.when(nether.getUID()).thenReturn(UUID.randomUUID());
        batcher = new ChunkSignBatcher(applicator, mainExec, dbExec);
    }

    /** Runs the next tick's flush, then the database tasks it submitted. */
    private void nextTick() {
        mainExec.drain();
        dbExec.drain();
    }

    @Test
    void chunksLoadedInOneTickAreReadTogether() {
        batcher.chunkLoaded(overworld, 0, 0);
        batcher.chunkLoaded(overworld, -1, 3);

        Assertions.assertEquals(1, mainExec.queue.size(), "one flush scheduled for the tick");
        Mockito.verifyNoInteractions(applicator);
        nextTick();

        Mockito.verify(applicator).loadAndApplyChunkSigns(overworld,
                List.of(ChunkBounds.ofChunk(0, 0), ChunkBounds.ofChunk(-1, 3)), mainExec, dbExec);
    }

    @Test
    void theFlushRunsOnTheDatabaseExecutor() {
        batcher.chunkLoaded(overworld, 0, 0);
        mainExec.drain();

        Mockito.verifyNoInteractions(applicator);
        Assertions.assertEquals(1, dbExec.queue.size());
    }

    @Test
    void aChunkLoadedTwiceInOneTickIsReadOnce() {
        batcher.chunkLoaded(overworld, 2, 2);
        batcher.chunkLoaded(overworld, 2, 2);
        nextTick();

        Mockito.verify(applicator).loadAndApplyChunkSigns(overworld, List.of(ChunkBounds.ofChunk(2, 2)),
                mainExec, dbExec);
    }

    @Test
    void eachWorldIsReadSeparately() {
        batcher.chunkLoaded(overworld, 0, 0);
        batcher.chunkLoaded(nether, 0, 0);
        nextTick();

        Mockito.verify(applicator).loadAndApplyChunkSigns(overworld, List.of(ChunkBounds.ofChunk(0, 0)),
                mainExec, dbExec);
        Mockito.verify(applicator).loadAndApplyChunkSigns(nether, List.of(ChunkBounds.ofChunk(0, 0)),
                mainExec, dbExec);
    }

    @Test
    void aLaterTickStartsANewBatch() {
        batcher.chunkLoaded(overworld, 0, 0);
        nextTick();
        batcher.chunkLoaded(overworld, 5, 5);

        Assertions.assertEquals(1, mainExec.queue.size(), "a new flush is scheduled");
        nextTick();

        Mockito.verify(applicator).loadAndApplyChunkSigns(overworld, List.of(ChunkBounds.ofChunk(5, 5)),
                mainExec, dbExec);
        Mockito.verify(applicator, Mockito.times(2)).loadAndApplyChunkSigns(ArgumentMatchers.any(),
                ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any());
    }
}
