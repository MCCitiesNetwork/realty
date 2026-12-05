package io.github.md5sha256.realty.api;

import io.github.md5sha256.realty.database.ChunkBounds;
import io.github.md5sha256.realty.database.Database;
import io.github.md5sha256.realty.database.SqlSessionWrapper;
import io.github.md5sha256.realty.database.entity.RealtySignRegionEntity;
import net.kyori.adventure.text.Component;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.block.sign.SignSide;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.logging.Logger;

/**
 * Utility for resolving sign profiles and applying sign text to blocks.
 * Centralises the resolve-and-apply logic used by {@link ProfileApplicator},
 * {@link io.github.md5sha256.realty.command.SignCommand}, and
 * {@link io.github.md5sha256.realty.listener.SignInteractionListener}.
 */
public class SignTextApplicator {

    /**
     * The most chunks one sign query names. A login or teleport can load hundreds of chunks in a
     * tick; past this many {@code OR}ed ranges the optimiser may give up on the index.
     */
    static final int MAX_CHUNKS_PER_QUERY = 64;

    private final RegionProfileService regionProfileService;
    private final RealtyBackend logic;
    private final Database database;
    private final SignCache signCache;
    private final Logger logger;

    public SignTextApplicator(@NotNull RegionProfileService regionProfileService,
                              @NotNull RealtyBackend logic,
                              @NotNull Database database,
                              @NotNull SignCache signCache,
                              @NotNull Logger logger) {
        this.regionProfileService = regionProfileService;
        this.logic = logic;
        this.database = database;
        this.signCache = signCache;
        this.logger = logger;
    }

    /**
     * Applies the resolved sign profile text to a sign block.
     *
     * @param sign    the sign block state
     * @param profile the resolved sign profile with placeholder-substituted lines
     */
    public static void applyLines(@NotNull Sign sign, @NotNull RegionProfileService.ResolvedSignProfile profile) {
        writeFront(sign, profile.lines());
    }

    /**
     * Clears all text from a sign's front side.
     */
    public static void clearLines(@NotNull Sign sign) {
        writeFront(sign, List.of());
    }

    /**
     * Writes {@code lines} to the sign's front, blank past their end, and updates the block only
     * if a line changed. {@link Sign#update()} marks the chunk unsaved and queues block updates
     * even when the text is the same, so a chunk reloading an unchanged sign would be saved again
     * for nothing.
     */
    private static void writeFront(@NotNull Sign sign, @NotNull List<Component> lines) {
        SignSide front = sign.getSide(Side.FRONT);
        boolean changed = false;
        for (int i = 0; i < 4; i++) {
            Component wanted = i < lines.size() ? lines.get(i) : Component.empty();
            // Compacted, because the sign's copy has been through NBT and back.
            if (!front.line(i).compact().equals(wanted.compact())) {
                front.line(i, wanted);
                changed = true;
            }
        }
        if (changed) {
            sign.update();
        }
    }

    /**
     * Resolves the sign profile for a region, then applies it to the sign block if its chunk is
     * loaded: a sign in an unloaded chunk is left alone, since reading its block would load the
     * chunk synchronously. Must be called on the main thread.
     *
     * @param world      the world containing the sign
     * @param signEntity the sign entity from the database
     * @param regionId   the WorldGuard region ID
     * @param state      the region's current state
     * @param placeholders the resolved placeholders for the region
     * @return false only if the block is loaded and no longer a sign
     */
    public boolean applySignText(@NotNull World world,
                                  int blockX, int blockY, int blockZ,
                                  @NotNull String regionId,
                                  @NotNull RegionState state,
                                  @NotNull Map<String, String> placeholders) {
        return applySignTextIfLoaded(world, blockX, blockY, blockZ, regionId, state, placeholders)
                != ApplyResult.FAILED;
    }

    public enum ApplyResult {
        BLOCK_NOT_LOADED,
        SUCCESS,
        FAILED
    }

    @NotNull
    public ApplyResult applySignTextIfLoaded(@NotNull World world,
                                 int blockX, int blockY, int blockZ,
                                 @NotNull String regionId,
                                 @NotNull RegionState state,
                                 @NotNull Map<String, String> placeholders) {
        if (!world.isChunkLoaded(Math.floorDiv(blockX, 16), Math.floorDiv(blockZ, 16))) {
            return ApplyResult.BLOCK_NOT_LOADED;
        }
        Block block = world.getBlockAt(blockX, blockY, blockZ);
        if (!(block.getState(false) instanceof Sign sign)) {
            return ApplyResult.FAILED;
        }
        RegionProfileService.ResolvedSignProfile profile =
                regionProfileService.resolveSignProfile(regionId, state, placeholders);
        if (profile != null) {
            applyLines(sign, profile);
        }
        return ApplyResult.SUCCESS;
    }

    /**
     * Updates all loaded (cached) signs for a given WorldGuard region.
     * Must be called on the main thread.
     *
     * @param world        the world containing the signs
     * @param regionId     the WorldGuard region ID
     * @param state        the region's current state
     * @param placeholders the resolved placeholders for the region
     */
    public void updateLoadedSigns(@NotNull World world,
                                   @NotNull String regionId,
                                   @NotNull RegionState state,
                                   @NotNull Map<String, String> placeholders) {
        List<SignCache.BlockPosition> positions = signCache.getSignsByRegion(regionId, world.getUID());
        for (SignCache.BlockPosition pos : positions) {
            applySignText(world, pos.x(), pos.y(), pos.z(), regionId, state, placeholders);
        }
    }

    /**
     * Applies an already-resolved sign profile to the sign block if its chunk is loaded.
     * Does no profile resolution or I/O; must be called on the main thread.
     *
     * @param profile the profile resolved off-thread, or null if none is configured
     */
    @NotNull
    public ApplyResult applyResolvedIfLoaded(@NotNull World world,
                                             int blockX, int blockY, int blockZ,
                                             @Nullable RegionProfileService.ResolvedSignProfile profile) {
        if (!world.isChunkLoaded(Math.floorDiv(blockX, 16), Math.floorDiv(blockZ, 16))) {
            return ApplyResult.BLOCK_NOT_LOADED;
        }
        Block block = world.getBlockAt(blockX, blockY, blockZ);
        if (!(block.getState(false) instanceof Sign sign)) {
            return ApplyResult.FAILED;
        }
        if (profile != null) {
            applyLines(sign, profile);
        }
        return ApplyResult.SUCCESS;
    }

    /**
     * Reads the signs of a batch of chunks of one world, resolves each sign's profile (all off the
     * main thread), then on the main thread applies the text and caches each sign whose chunk is
     * still loaded. Each region's state is looked up once, however many of its signs the batch
     * holds. Stale signs (blocks that are no longer signs) are detected on the main thread and
     * deleted from the database on {@code dbExec}. Must be called off the main thread.
     *
     * @param world          the world
     * @param chunks         the chunks that loaded
     * @param mainThreadExec executor for scheduling main-thread work
     * @param dbExec         executor for database writes
     */
    public void loadAndApplyChunkSigns(@NotNull World world,
                                        @NotNull List<ChunkBounds> chunks,
                                        @NotNull Executor mainThreadExec,
                                        @NotNull Executor dbExec) {
        UUID worldId = world.getUID();
        List<RealtySignRegionEntity> signs = new ArrayList<>();
        try (SqlSessionWrapper session = database.openSession(true)) {
            for (int from = 0; from < chunks.size(); from += MAX_CHUNKS_PER_QUERY) {
                List<ChunkBounds> slice = List.copyOf(
                        chunks.subList(from, Math.min(chunks.size(), from + MAX_CHUNKS_PER_QUERY)));
                signs.addAll(session.realtySignMapper().selectByChunks(worldId, slice));
            }
        }
        if (signs.isEmpty()) {
            return;
        }
        Map<SignCache.RegionKey, Optional<RegionProfileService.ResolvedSignProfile>> profiles = new HashMap<>();
        List<SignWithProfile> resolved = new ArrayList<>(signs.size());
        for (RealtySignRegionEntity sign : signs) {
            Optional<RegionProfileService.ResolvedSignProfile> profile = profiles.computeIfAbsent(
                    new SignCache.RegionKey(sign.worldGuardRegionId(), sign.regionWorldId()),
                    this::resolveProfile);
            resolved.add(new SignWithProfile(sign, profile.orElse(null)));
        }
        mainThreadExec.execute(() -> applyLoaded(world, resolved, dbExec));
    }

    /**
     * The profile a region's signs show, or empty if the region has no contract or no profile.
     * Pure in-memory profile layering and MiniMessage parsing after the state lookup: keep it off main.
     */
    private @NotNull Optional<RegionProfileService.ResolvedSignProfile> resolveProfile(
            @NotNull SignCache.RegionKey region) {
        RealtyBackend.RegionWithState rws = logic.getRegionWithState(region.worldGuardRegionId(), region.worldId());
        if (rws == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(regionProfileService.resolveSignProfile(
                region.worldGuardRegionId(), rws.state(), rws.placeholders()));
    }

    /**
     * Main thread. A sign is cached only here, after its chunk is seen loaded: a chunk that
     * unloaded while its signs were read has already been evicted, and caching it now would leave
     * an entry no unload will clear.
     */
    private void applyLoaded(@NotNull World world, @NotNull List<SignWithProfile> resolved, @NotNull Executor dbExec) {
        List<RealtySignRegionEntity> stale = new ArrayList<>();
        for (SignWithProfile swp : resolved) {
            RealtySignRegionEntity sign = swp.sign();
            switch (applyResolvedIfLoaded(world, sign.blockX(), sign.blockY(), sign.blockZ(), swp.profile())) {
                case SUCCESS -> signCache.put(sign.worldId(), sign.blockX(), sign.blockY(), sign.blockZ(),
                        sign.realtyRegionId(), sign.worldGuardRegionId(), sign.regionWorldId());
                case FAILED -> stale.add(sign);
                case BLOCK_NOT_LOADED -> {
                }
            }
        }
        if (!stale.isEmpty()) {
            dbExec.execute(() -> cleanupStaleSigns(stale));
        }
    }

    /**
     * Deletes stale sign entries from the database. Performs blocking I/O, so run it on the
     * database executor, not the main thread.
     */
    public void cleanupStaleSigns(@NotNull List<RealtySignRegionEntity> stale) {
        try (SqlSessionWrapper session = database.openSession(true)) {
            for (RealtySignRegionEntity sign : stale) {
                session.realtySignMapper().deleteByPosition(
                        sign.worldId(), sign.blockX(), sign.blockY(), sign.blockZ());
                signCache.remove(sign.worldId(), sign.blockX(), sign.blockY(), sign.blockZ());
            }
        }
        logger.info("Cleaned up " + stale.size() + " stale sign(s)");
    }

    private record SignWithProfile(@NotNull RealtySignRegionEntity sign,
                                   @Nullable RegionProfileService.ResolvedSignProfile profile) {}
}
