package io.github.md5sha256.realty.api;

import io.github.md5sha256.realty.database.ChunkBounds;
import org.bukkit.World;
import org.jetbrains.annotations.NotNull;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;

/**
 * Collects the chunks that load in one tick and reads their signs together: one database task
 * per world per tick, rather than one per chunk. Nearly every chunk has no Realty sign, so
 * without this a login or teleport filled the database pool with queries that found nothing.
 *
 * <p>Main thread only: {@link #chunkLoaded} is called from the chunk load event, and the flush
 * runs on {@code mainThreadExec}, which runs a task on a later tick. The pending set is work
 * waiting to be read, not a copy of the sign table.</p>
 */
public final class ChunkSignBatcher {

    private final SignTextApplicator applicator;
    private final Executor mainThreadExec;
    private final Executor dbExec;
    private Map<UUID, PendingWorld> pending = new LinkedHashMap<>();

    public ChunkSignBatcher(@NotNull SignTextApplicator applicator,
                            @NotNull Executor mainThreadExec,
                            @NotNull Executor dbExec) {
        this.applicator = applicator;
        this.mainThreadExec = mainThreadExec;
        this.dbExec = dbExec;
    }

    /** Main thread. Queues the chunk for the next flush, scheduling one if none is due. */
    public void chunkLoaded(@NotNull World world, int chunkX, int chunkZ) {
        boolean flushDue = !pending.isEmpty();
        pending.computeIfAbsent(world.getUID(), id -> new PendingWorld(world, new LinkedHashSet<>()))
                .chunks()
                .add(ChunkBounds.ofChunk(chunkX, chunkZ));
        if (!flushDue) {
            mainThreadExec.execute(this::flush);
        }
    }

    private void flush() {
        Map<UUID, PendingWorld> batch = pending;
        pending = new LinkedHashMap<>();
        for (PendingWorld world : batch.values()) {
            List<ChunkBounds> chunks = List.copyOf(world.chunks());
            dbExec.execute(() -> applicator.loadAndApplyChunkSigns(world.world(), chunks, mainThreadExec, dbExec));
        }
    }

    private record PendingWorld(@NotNull World world, @NotNull Set<ChunkBounds> chunks) {}
}
