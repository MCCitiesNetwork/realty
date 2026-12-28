package io.github.md5sha256.realty.api;

import org.jetbrains.annotations.NotNull;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * The database threads. When the server stops, most queued work must not start: its second half runs
 * on the main thread, which takes no more, and would leave it half done. Work that follows a payment
 * is the exception. The money has moved, so it must be recorded, or its reservation rolled back.
 */
public final class DatabaseExecutor extends ThreadPoolExecutor {

    /** Queued work that {@link #stop} still runs. */
    private record MustFinish(@NotNull Runnable task) implements Runnable {
        @Override
        public void run() {
            this.task.run();
        }
    }

    public DatabaseExecutor(int threads, @NotNull ThreadFactory threadFactory) {
        super(threads, threads, 0L, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(), threadFactory);
    }

    /** {@code database}, for work that {@link #stop} must run even when it is still queued. */
    static @NotNull Executor mustFinish(@NotNull Executor database) {
        return task -> database.execute(new MustFinish(task));
    }

    /**
     * Takes no more work, drops what is queued except the work that must finish, and waits for the
     * rest. What still runs after {@code timeout} is interrupted.
     *
     * @return whether everything finished in time
     */
    public boolean stop(@NotNull Duration timeout) throws InterruptedException {
        shutdown();
        for (Runnable queued : List.copyOf(getQueue())) {
            if (!(queued instanceof MustFinish)) {
                remove(queued);
            }
        }
        if (awaitTermination(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
            return true;
        }
        shutdownNow();
        return false;
    }
}
