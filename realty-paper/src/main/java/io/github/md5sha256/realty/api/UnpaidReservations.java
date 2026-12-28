package io.github.md5sha256.realty.api;

import org.jetbrains.annotations.NotNull;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * What the database has stored ahead of a payment that has not started. The payment runs on the main
 * thread, which takes no more work from a plugin being disabled, so whatever is still here when the
 * server stops was never paid for and is undone.
 *
 * <p>Each reservation is settled once: either its payment starts, or it is undone.</p>
 */
final class UnpaidReservations {

    private final Set<Reservation> unpaid = ConcurrentHashMap.newKeySet();
    private final Logger logger;
    private volatile boolean closed;

    UnpaidReservations(@NotNull Logger logger) {
        this.logger = logger;
    }

    /**
     * Records a reservation just stored. After {@link #undoAll()} it is undone at once, on the calling
     * thread. Database thread.
     *
     * @param what names the reservation in the log
     * @param undo puts the database back as it was; it reads and writes the database
     */
    @NotNull Reservation hold(@NotNull String what, @NotNull Runnable undo) {
        Reservation reservation = new Reservation(what, undo);
        this.unpaid.add(reservation);
        // Read after the add: undoAll closes before it looks, so one of the two sees the reservation.
        if (this.closed) {
            reservation.undo();
        }
        return reservation;
    }

    /** Undoes every reservation whose payment has not started, and any that is still to come. */
    void undoAll() {
        this.closed = true;
        this.unpaid.forEach(Reservation::undo);
    }

    /** One reservation, until its payment starts or it is undone. */
    final class Reservation {

        private final String what;
        private final Runnable undo;
        private final AtomicBoolean settled = new AtomicBoolean();

        private Reservation(@NotNull String what, @NotNull Runnable undo) {
            this.what = what;
            this.undo = undo;
        }

        /**
         * Claims the reservation for its payment, which from here on rolls back its own failures.
         *
         * @return false when it has been undone, so nothing may be paid
         */
        boolean startPayment() {
            return settle();
        }

        /** Undoes the reservation on the calling thread, unless its payment has started. Never throws. */
        void undo() {
            if (!settle()) {
                return;
            }
            try {
                this.undo.run();
                logger.info("Undid " + this.what + ": it was not paid for before Realty stopped.");
            } catch (RuntimeException ex) {
                logger.log(Level.SEVERE, "Could not undo " + this.what + ", which was stored but not paid for."
                        + " No money moved; put it back by hand.", ex);
            }
        }

        private boolean settle() {
            if (!this.settled.compareAndSet(false, true)) {
                return false;
            }
            unpaid.remove(this);
            return true;
        }
    }
}
