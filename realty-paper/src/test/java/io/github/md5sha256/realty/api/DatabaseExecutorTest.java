package io.github.md5sha256.realty.api;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

class DatabaseExecutorTest {

    private final DatabaseExecutor executor = new DatabaseExecutor(1, Thread::new);

    @AfterEach
    void tearDown() {
        executor.shutdownNow();
    }

    @Test
    @DisplayName("stop lets running work finish without interrupting it, runs what must finish, drops the rest")
    void stopFinishesWhatMustFinish() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        AtomicBoolean interrupted = new AtomicBoolean();
        AtomicBoolean ordinary = new AtomicBoolean();
        AtomicBoolean mustFinish = new AtomicBoolean();
        executor.execute(() -> {
            started.countDown();
            try {
                Thread.sleep(200);
            } catch (InterruptedException ex) {
                interrupted.set(true);
            }
        });
        Assertions.assertTrue(started.await(5, TimeUnit.SECONDS));
        executor.execute(() -> ordinary.set(true));
        DatabaseExecutor.mustFinish(executor).execute(() -> mustFinish.set(true));

        Assertions.assertTrue(executor.stop(Duration.ofSeconds(5)));

        Assertions.assertFalse(interrupted.get());
        Assertions.assertFalse(ordinary.get());
        Assertions.assertTrue(mustFinish.get());
        Assertions.assertThrows(RejectedExecutionException.class, () -> executor.execute(() -> { }));
    }

    @Test
    @DisplayName("work that outlasts the timeout is interrupted")
    void stopInterruptsAfterTheTimeout() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch interrupted = new CountDownLatch(1);
        executor.execute(() -> {
            started.countDown();
            try {
                Thread.sleep(60_000);
            } catch (InterruptedException ex) {
                interrupted.countDown();
            }
        });
        Assertions.assertTrue(started.await(5, TimeUnit.SECONDS));

        Assertions.assertFalse(executor.stop(Duration.ofMillis(50)));

        Assertions.assertTrue(interrupted.await(5, TimeUnit.SECONDS));
    }
}
