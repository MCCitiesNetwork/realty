package io.github.md5sha256.realty.api;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe in-memory cache mapping block positions to their realty region info.
 * Used to avoid DB lookups on sign click events and to track registered signs.
 *
 * <p>Holds the signs of loaded chunks only: a chunk's signs are added when it loads and
 * evicted when it unloads. The database stays the record of which signs exist.</p>
 *
 * <p>Each position's entry is written inside {@link ConcurrentHashMap#compute}, which
 * serialises a put and a remove of the same position, so the region and chunk indexes cannot
 * keep a position the main map has dropped, nor drop one it still holds.</p>
 */
public class SignCache {

    private final ConcurrentHashMap<BlockPosition, SignCacheEntry> cache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<RegionKey, Set<BlockPosition>> regionToSigns = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<ChunkKey, Set<BlockPosition>> chunkToSigns = new ConcurrentHashMap<>();

    /**
     * Adds or updates a sign in the cache.
     */
    public void put(@NotNull UUID worldId, int blockX, int blockY, int blockZ,
                    int realtyRegionId, @NotNull String worldGuardRegionId, @NotNull UUID regionWorldId) {
        BlockPosition pos = new BlockPosition(worldId, blockX, blockY, blockZ);
        SignCacheEntry entry = new SignCacheEntry(realtyRegionId, worldGuardRegionId, regionWorldId);
        cache.compute(pos, (key, previous) -> {
            if (previous != null) {
                unindexRegion(key, previous);
            }
            regionToSigns.computeIfAbsent(entry.regionKey(), k -> ConcurrentHashMap.newKeySet()).add(key);
            chunkToSigns.computeIfAbsent(ChunkKey.of(key), k -> ConcurrentHashMap.newKeySet()).add(key);
            return entry;
        });
    }

    /**
     * Looks up a cached sign entry by block position.
     *
     * @return the cache entry, or null if the position is not a registered sign
     */
    public @Nullable SignCacheEntry get(@NotNull UUID worldId, int blockX, int blockY, int blockZ) {
        return cache.get(new BlockPosition(worldId, blockX, blockY, blockZ));
    }

    /**
     * Removes a sign from the cache.
     *
     * @return the removed entry, or null if it was not cached
     */
    public @Nullable SignCacheEntry remove(@NotNull UUID worldId, int blockX, int blockY, int blockZ) {
        return remove(new BlockPosition(worldId, blockX, blockY, blockZ));
    }

    private @Nullable SignCacheEntry remove(@NotNull BlockPosition pos) {
        SignCacheEntry[] removed = new SignCacheEntry[1];
        cache.computeIfPresent(pos, (key, entry) -> {
            unindexRegion(key, entry);
            Set<BlockPosition> inChunk = chunkToSigns.get(ChunkKey.of(key));
            if (inChunk != null) {
                inChunk.remove(key);
            }
            removed[0] = entry;
            return null;
        });
        return removed[0];
    }

    private void unindexRegion(@NotNull BlockPosition pos, @NotNull SignCacheEntry entry) {
        Set<BlockPosition> positions = regionToSigns.get(entry.regionKey());
        if (positions != null) {
            positions.remove(pos);
        }
    }

    /**
     * Removes every sign of a region, for a region that was deleted: its sign rows went with it.
     */
    public void removeRegion(@NotNull String worldGuardRegionId, @NotNull UUID worldId) {
        RegionKey region = new RegionKey(worldGuardRegionId, worldId);
        Set<BlockPosition> positions = regionToSigns.get(region);
        if (positions == null) {
            return;
        }
        for (BlockPosition pos : List.copyOf(positions)) {
            SignCacheEntry entry = cache.get(pos);
            if (entry != null && entry.regionKey().equals(region)) {
                remove(pos);
            }
        }
    }

    /**
     * Moves a renamed region's signs to its new name.
     */
    public void renameRegion(@NotNull String worldGuardRegionId, @NotNull String newWorldGuardRegionId,
                             @NotNull UUID worldId) {
        Set<BlockPosition> positions = regionToSigns.remove(new RegionKey(worldGuardRegionId, worldId));
        if (positions == null) {
            return;
        }
        for (BlockPosition pos : positions) {
            cache.computeIfPresent(pos, (ignored, entry) ->
                    new SignCacheEntry(entry.realtyRegionId(), newWorldGuardRegionId, worldId));
        }
        regionToSigns.put(new RegionKey(newWorldGuardRegionId, worldId), positions);
    }

    /**
     * Evicts all cached signs within a given chunk.
     */
    public void evictChunk(@NotNull UUID worldId, int chunkX, int chunkZ) {
        Set<BlockPosition> positions = chunkToSigns.remove(new ChunkKey(worldId, chunkX, chunkZ));
        if (positions == null) {
            return;
        }
        for (BlockPosition pos : positions) {
            remove(pos);
        }
    }

    /**
     * Returns an unmodifiable list of cached block positions for the given WorldGuard region.
     *
     * @return the list of sign positions, or an empty list if none are cached
     */
    public @NotNull List<BlockPosition> getSignsByRegion(@NotNull String worldGuardRegionId, @NotNull UUID worldId) {
        Set<BlockPosition> positions = regionToSigns.get(new RegionKey(worldGuardRegionId, worldId));
        if (positions == null || positions.isEmpty()) {
            return Collections.emptyList();
        }
        return List.copyOf(positions);
    }

    /**
     * Block position key for the sign cache.
     */
    public record BlockPosition(@NotNull UUID worldId, int x, int y, int z) {}

    /**
     * Cached sign entry linking a block position to its realty region.
     */
    public record SignCacheEntry(int realtyRegionId,
                                  @NotNull String worldGuardRegionId,
                                  @NotNull UUID regionWorldId) {

        @NotNull RegionKey regionKey() {
            return new RegionKey(worldGuardRegionId, regionWorldId);
        }
    }

    /**
     * Key for the region-to-signs reverse index.
     */
    public record RegionKey(@NotNull String worldGuardRegionId, @NotNull UUID worldId) {}

    /** Key for the chunk-to-signs index, so evicting a chunk does not scan the whole cache. */
    private record ChunkKey(@NotNull UUID worldId, int chunkX, int chunkZ) {

        static @NotNull ChunkKey of(@NotNull BlockPosition pos) {
            return new ChunkKey(pos.worldId(), Math.floorDiv(pos.x(), 16), Math.floorDiv(pos.z(), 16));
        }
    }
}
