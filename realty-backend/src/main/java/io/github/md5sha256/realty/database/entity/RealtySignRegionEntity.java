package io.github.md5sha256.realty.database.entity;

import org.jetbrains.annotations.NotNull;

import java.util.UUID;

/**
 * A {@code RealtySign} row joined to the {@code RealtyRegion} it belongs to, so a reader of
 * signs need not look each region up again.
 *
 * @param worldId            the world UUID of the sign
 * @param blockX             block X coordinate
 * @param blockY             block Y coordinate
 * @param blockZ             block Z coordinate
 * @param realtyRegionId     FK to the RealtyRegion table
 * @param worldGuardRegionId the region's WorldGuard id
 * @param regionWorldId      the world UUID of the region, which need not be the sign's
 */
public record RealtySignRegionEntity(
        @NotNull UUID worldId,
        int blockX,
        int blockY,
        int blockZ,
        int realtyRegionId,
        @NotNull String worldGuardRegionId,
        @NotNull UUID regionWorldId
) {
}
