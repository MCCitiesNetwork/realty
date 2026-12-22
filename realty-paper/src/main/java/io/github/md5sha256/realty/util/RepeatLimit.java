package io.github.md5sha256.realty.util;

import org.jetbrains.annotations.NotNull;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Lets something happen only so often for each key: up to a limit within a window, which starts the
 * first time and is not extended by what is turned away. Safe to use from several threads.
 */
public final class RepeatLimit<K> {

    private final ExpiringCache<K, AtomicInteger> counts;
    private final int limit;

    public RepeatLimit(@NotNull Clock clock, @NotNull Duration window, int limit) {
        this.counts = new ExpiringCache<>(clock, window);
        this.limit = limit;
    }

    /** Counts one more for {@code key}, and gives whether it is still within the limit. */
    public boolean allow(@NotNull K key) {
        return this.counts.getOrStart(key, _ -> new AtomicInteger()).incrementAndGet() <= this.limit;
    }
}
