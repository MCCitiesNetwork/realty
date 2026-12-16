package io.github.md5sha256.realty.util;

import org.junit.jupiter.api.Test;

import java.time.Duration;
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
    void getIfPresent_givesOnlyAFreshValue() {
        assertNull(cache.getIfPresent("a"));
        cache.get("a", this::load);
        assertEquals("a1", cache.getIfPresent("a"));
        clock.advance(Duration.ofSeconds(5));
        assertNull(cache.getIfPresent("a"));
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
