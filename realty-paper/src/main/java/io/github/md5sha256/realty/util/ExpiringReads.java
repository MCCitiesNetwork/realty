package io.github.md5sha256.realty.util;

import org.jetbrains.annotations.NotNull;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

/**
 * Background reads kept for a fixed time, for a lookup that is asked for again soon, such as a
 * sender's tab suggestions. A read in progress is kept too, so that a request made while it runs
 * waits for it rather than starting another. A read that fails gives a fallback value and is
 * dropped, so that the next request reads again. Safe to use from several threads.
 */
public final class ExpiringReads<K, V> {

    private final ExpiringCache<K, CompletableFuture<V>> reads;

    public ExpiringReads(@NotNull Clock clock, @NotNull Duration ttl) {
        this.reads = new ExpiringCache<>(clock, ttl);
    }

    /**
     * @param read     starts the read of {@code key}; it must not block
     * @param onFailure what a request is given when the read fails
     * @return the read kept for {@code key}, or one {@code read} starts, which is then kept
     */
    public @NotNull CompletableFuture<V> get(@NotNull K key, @NotNull Function<? super K, CompletableFuture<V>> read,
                                             V onFailure) {
        AtomicReference<CompletableFuture<V>> started = new AtomicReference<>();
        CompletableFuture<V> kept = this.reads.getOrStart(key, k -> {
            CompletableFuture<V> reading = read.apply(k);
            started.set(reading);
            return reading.exceptionally(_ -> onFailure);
        });
        // Only the request that started the read drops it if it fails. This runs after getOrStart
        // returns, because a read that has already failed would otherwise be dropped before it is kept.
        CompletableFuture<V> reading = started.get();
        if (reading != null) {
            reading.whenComplete((_, failure) -> {
                if (failure != null) {
                    this.reads.remove(key, kept);
                }
            });
        }
        return kept;
    }
}
