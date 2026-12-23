package io.github.md5sha256.realty.access;

import io.github.md5sha256.realty.api.WorldGuardRegion;
import org.jetbrains.annotations.NotNull;

import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.Supplier;

/** The queue that keeps one region's operations from overlapping. */
public interface RegionQueue {

    /**
     * Runs {@code operation} once every operation queued before it on the region has settled, with the
     * region as WorldGuard has it then; gives {@code gone} instead when WorldGuard no longer has it.
     */
    <T> @NotNull CompletableFuture<T> inTurn(@NotNull WorldGuardRegion region, @NotNull Supplier<T> gone,
                                             @NotNull Function<WorldGuardRegion, CompletableFuture<T>> operation);
}
