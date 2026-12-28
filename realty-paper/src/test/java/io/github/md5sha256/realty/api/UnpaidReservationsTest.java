package io.github.md5sha256.realty.api;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

class UnpaidReservationsTest {

    private final UnpaidReservations reservations = new UnpaidReservations(Logger.getAnonymousLogger());

    @Test
    @DisplayName("a reservation whose payment started is not undone")
    void startedPaymentIsKept() {
        AtomicInteger undone = new AtomicInteger();
        Assertions.assertTrue(reservations.hold("a purchase", undone::incrementAndGet).startPayment());

        reservations.undoAll();

        Assertions.assertEquals(0, undone.get());
    }

    @Test
    @DisplayName("a reservation stored after the stop is undone at once and cannot be paid for")
    void lateReservationIsUndone() {
        AtomicInteger undone = new AtomicInteger();
        reservations.undoAll();

        UnpaidReservations.Reservation late = reservations.hold("a purchase", undone::incrementAndGet);

        Assertions.assertEquals(1, undone.get());
        Assertions.assertFalse(late.startPayment());
    }

    @Test
    @DisplayName("one undo that fails does not stop the others")
    void failedUndoDoesNotStopTheOthers() {
        AtomicInteger undone = new AtomicInteger();
        reservations.hold("a purchase", undone::incrementAndGet);
        reservations.hold("a broken purchase", () -> {
            throw new IllegalStateException("database gone");
        });
        reservations.hold("a tenancy", undone::incrementAndGet);

        Assertions.assertDoesNotThrow(reservations::undoAll);

        Assertions.assertEquals(2, undone.get());
    }

    @Test
    @DisplayName("however a payment, a store and the stop interleave, each reservation is settled once")
    void settledOnceUnderContention() throws Exception {
        try (ExecutorService threads = Executors.newFixedThreadPool(2)) {
            for (int i = 0; i < 5_000; i++) {
                UnpaidReservations round = new UnpaidReservations(quiet());
                AtomicInteger undone = new AtomicInteger();
                AtomicBoolean paid = new AtomicBoolean();
                CyclicBarrier together = new CyclicBarrier(2);
                Future<?> buyer = threads.submit(() -> {
                    together.await();
                    paid.set(round.hold("a purchase", undone::incrementAndGet).startPayment());
                    return null;
                });
                Future<?> stop = threads.submit(() -> {
                    together.await();
                    round.undoAll();
                    return null;
                });
                buyer.get(5, TimeUnit.SECONDS);
                stop.get(5, TimeUnit.SECONDS);
                Assertions.assertEquals(paid.get() ? 0 : 1, undone.get());
            }
        }
    }

    private static Logger quiet() {
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        return logger;
    }
}
