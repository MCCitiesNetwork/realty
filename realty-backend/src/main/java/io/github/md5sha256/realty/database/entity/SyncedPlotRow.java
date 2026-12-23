package io.github.md5sha256.realty.database.entity;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** A region whose WorldGuard owners or members Realty keeps in step, and the party holding its title. */
public record SyncedPlotRow(int realtyRegionId, @NotNull String worldGuardRegionId, @NotNull UUID worldId,
                            @Nullable Integer titleHolderPartyId) {
}
