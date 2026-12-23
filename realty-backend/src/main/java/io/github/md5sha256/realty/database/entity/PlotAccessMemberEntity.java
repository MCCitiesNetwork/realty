package io.github.md5sha256.realty.database.entity;

import org.jetbrains.annotations.NotNull;

import java.util.UUID;

/** A WorldGuard member that Realty added to a region because of a {@link PlotAccessEntity}. */
public record PlotAccessMemberEntity(int realtyRegionId, @NotNull UUID playerUuid) {
}
