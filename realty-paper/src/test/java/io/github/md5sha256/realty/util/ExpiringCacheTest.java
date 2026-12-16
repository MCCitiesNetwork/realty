package io.github.md5sha256.realty.util;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ExpiringCacheTest {

    private final MutableClock clock = new MutableClock();
    private final ExpiringCache<String, String> cache = new ExpiringCache<>(clock, Duration.ofSeconds(5));
    private final AtomicInteger loads = new AtomicInteger();

    private String load(String key) {
        return key + loads.incrementAndGet();
    }

    @Test
    void aValueIsKeptUntilItExpires() {
        assertEquals("a1", cache.get("a", this::load));
        clock.advance(Duration.ofMillis(4999));
        assertEquals("a1", cache.get("a", this::load));
        clock.advance(Duration.ofMillis(1));
        assertEquals("a2", cache.get("a", this::load));
    }

    @Test
    void eachKeyHasItsOwnValue() {
        assertEquals("a1", cache.get("a", this::load));
        assertEquals("b2", cache.get("b", this::load));
        assertEquals("a1", cache.get("a", this::load));
    }

    @Test
    void aNullValueIsKeptToo() {
        assertNull(cache.get("a", key -> {
            loads.incrementAndGet();
            return null;
        }));
        assertNull(cache.get("a", this::load));
        assertEquals(1, loads.get());
    }

    @Test
    void expiredEntriesAreDroppedWhenAnotherIsLoaded() {
        cache.get("a", this::load);
        clock.advance(Duration.ofSeconds(5));
        cache.get("b", this::load);

        assertEquals(1, cache.size());
    }

    @Test
    void getOrStart_keepsAValueUntilItExpires() {
        assertEquals("a1", cache.getOrStart("a", this::load));
        clock.advance(Duration.ofMillis(4999));
        assertEquals("a1", cache.getOrStart("a", this::load));
        clock.advance(Duration.ofMillis(1));
        assertEquals("a2", cache.getOrStart("a", this::load));
    }

    @Test
    void getOrStart_twoThreadsMissingAtOnce_shareOneValue() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            Future<String> first = threads.submit(() -> cache.getOrStart("a", key -> {
                started.countDown();
                awaitQuietly(release);
                return load(key);
            }));
            started.await();
            Future<String> second = threads.submit(() -> cache.getOrStart("a", this::load));
            release.countDown();

            assertEquals("a1", first.get(5, TimeUnit.SECONDS));
            assertEquals("a1", second.get(5, TimeUnit.SECONDS));
            assertEquals(1, loads.get());
        } finally {
            threads.shutdownNow();
        }
    }

    @Test
    void remove_dropsOnlyTheValueGiven() {
        String kept = cache.get("a", this::load);

        cache.remove("a", new String("other"));
        assertEquals(kept, cache.get("a", this::load));

        cache.remove("a", kept);
        assertEquals("a2", cache.get("a", this::load));
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    void expiredEntriesAreDroppedAtMostOncePerLifetime() {
        cache.get("a", this::load);
        clock.advance(Duration.ofSeconds(3));
        cache.get("b", this::load);
        clock.advance(Duration.ofSeconds(2));
        // "a" has expired, and a lifetime has passed since the last sweep.
        cache.get("c", this::load);
        assertEquals(2, cache.size());

        clock.advance(Duration.ofSeconds(3));
        // "b" has expired, but the last sweep was less than a lifetime ago.
        cache.get("d", this::load);
        assertEquals(3, cache.size());
    }
}
