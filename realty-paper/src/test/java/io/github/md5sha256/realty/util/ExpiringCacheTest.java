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
}
