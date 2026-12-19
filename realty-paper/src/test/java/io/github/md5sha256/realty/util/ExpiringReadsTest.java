package io.github.md5sha256.realty.util;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

class ExpiringReadsTest {

    private final MutableClock clock = new MutableClock();
    private final ExpiringReads<String, String> reads = new ExpiringReads<>(clock, Duration.ofSeconds(5));
    private final AtomicInteger started = new AtomicInteger();

    @Test
    void aRequestWhileAReadIsInProgress_waitsForIt() {
        CompletableFuture<String> reading = new CompletableFuture<>();
        CompletableFuture<String> first = reads.get("a", key -> {
            started.incrementAndGet();
            return reading;
        }, "none");
        CompletableFuture<String> second = reads.get("a", key -> {
            started.incrementAndGet();
            return CompletableFuture.completedFuture("other");
        }, "none");

        reading.complete("value");
        Assertions.assertEquals("value", first.join());
        Assertions.assertEquals("value", second.join());
        Assertions.assertEquals(1, started.get());
    }

    @Test
    void aFailedRead_givesTheFallback_andIsReadAgainNextTime() {
        CompletableFuture<String> failed = reads.get("a",
                key -> CompletableFuture.failedFuture(new IllegalStateException("down")), "none");
        CompletableFuture<String> next = reads.get("a", key -> CompletableFuture.completedFuture("value"), "none");

        Assertions.assertEquals("none", failed.join());
        Assertions.assertEquals("value", next.join());
    }

    @Test
    void aReadThatFailsLater_isDroppedThen() {
        CompletableFuture<String> reading = new CompletableFuture<>();
        CompletableFuture<String> first = reads.get("a", key -> reading, "none");
        reading.completeExceptionally(new IllegalStateException("down"));

        Assertions.assertEquals("none", first.join());
        Assertions.assertEquals("value",
                reads.get("a", key -> CompletableFuture.completedFuture("value"), "none").join());
    }

    @Test
    void aReadIsKeptUntilItExpires() {
        reads.get("a", key -> CompletableFuture.completedFuture("old"), "none");
        clock.advance(Duration.ofMillis(4999));
        Assertions.assertEquals("old", reads.get("a", key -> CompletableFuture.completedFuture("new"), "none").join());
        clock.advance(Duration.ofMillis(1));

        Assertions.assertEquals("new", reads.get("a", key -> CompletableFuture.completedFuture("new"), "none").join());
    }
}
