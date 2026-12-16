package io.github.md5sha256.realty.util;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

class ExpiringCacheTest {

    private final MutableClock clock = new MutableClock();
    private final ExpiringCache<String, String> cache = new ExpiringCache<>(clock, Duration.ofSeconds(5));
    private final AtomicInteger loads = new AtomicInteger();

    private String load(String key) {
        return key + loads.incrementAndGet();
    }

    @Test
    void aValueIsKeptUntilItExpires() {
        Assertions.assertEquals("a1", cache.get("a", this::load));
        clock.advance(Duration.ofMillis(4999));
        Assertions.assertEquals("a1", cache.get("a", this::load));
        clock.advance(Duration.ofMillis(1));
        Assertions.assertEquals("a2", cache.get("a", this::load));
    }

    @Test
    void eachKeyHasItsOwnValue() {
        Assertions.assertEquals("a1", cache.get("a", this::load));
        Assertions.assertEquals("b2", cache.get("b", this::load));
        Assertions.assertEquals("a1", cache.get("a", this::load));
    }

    @Test
    void aNullValueIsKeptToo() {
        Assertions.assertNull(cache.get("a", key -> {
            loads.incrementAndGet();
            return null;
        }));
        Assertions.assertNull(cache.get("a", this::load));
        Assertions.assertEquals(1, loads.get());
    }

    @Test
    void expiredEntriesAreDroppedWhenAnotherIsLoaded() {
        cache.get("a", this::load);
        clock.advance(Duration.ofSeconds(5));
        cache.get("b", this::load);

        Assertions.assertEquals(1, cache.size());
    }

    @Test
    void getOrStart_keepsAValueUntilItExpires() {
        Assertions.assertEquals("a1", cache.getOrStart("a", this::load));
        clock.advance(Duration.ofMillis(4999));
        Assertions.assertEquals("a1", cache.getOrStart("a", this::load));
        clock.advance(Duration.ofMillis(1));
        Assertions.assertEquals("a2", cache.getOrStart("a", this::load));
    }

    @Test
    void getOrStart_twoThreadsMissingAtOnce_shareOneValue() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicReference<String> firstValue = new AtomicReference<>();
        AtomicReference<String> secondValue = new AtomicReference<>();
        Thread first = new Thread(() -> firstValue.set(cache.getOrStart("a", key -> {
            started.countDown();
            awaitQuietly(release);
            return load(key);
        })));
        Thread second = new Thread(() -> secondValue.set(cache.getOrStart("a", this::load)));
        first.start();
        Assertions.assertTrue(started.await(5, TimeUnit.SECONDS));
        second.start();
        // The second thread misses while the first is still making the value. Either it waits for
        // the first, sharing its value, or it makes its own and finishes, which fails below.
        awaitWaitingOrDone(second);
        release.countDown();
        first.join(5000);
        second.join(5000);

        Assertions.assertEquals("a1", firstValue.get());
        Assertions.assertEquals("a1", secondValue.get());
        Assertions.assertEquals(1, loads.get());
    }

    private static void awaitWaitingOrDone(Thread thread) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            Thread.State state = thread.getState();
            if (state == Thread.State.BLOCKED || state == Thread.State.WAITING
                    || state == Thread.State.TIMED_WAITING || state == Thread.State.TERMINATED) {
                return;
            }
            Thread.sleep(1);
        }
        Assertions.fail("the second thread neither waited nor finished");
    }

    @Test
    void remove_dropsOnlyTheValueGiven() {
        String kept = cache.get("a", this::load);

        cache.remove("a", new String("other"));
        Assertions.assertEquals(kept, cache.get("a", this::load));

        cache.remove("a", kept);
        Assertions.assertEquals("a2", cache.get("a", this::load));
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
        Assertions.assertEquals(2, cache.size());

        clock.advance(Duration.ofSeconds(3));
        // "b" has expired, but the last sweep was less than a lifetime ago.
        cache.get("d", this::load);
        Assertions.assertEquals(3, cache.size());
    }
}
