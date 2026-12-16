package io.github.md5sha256.realty.util;

import org.jetbrains.annotations.NotNull;

import java.util.Optional;
import java.util.function.Supplier;

/**
 * Applies the result of only the newest of several runs of the same work, such as resolving the
 * default parties again on a reload. The runs go to an executor with several threads, so an older
 * run can finish after a newer one; its result is then dropped.
 */
public final class NewestWins {

    private long newest;

    /** @return the ticket of a new run, which is the newest until another starts */
    public synchronized long start() {
        return ++newest;
    }

    /**
     * Runs {@code apply} if {@code ticket} is still the newest. No other run starts or applies
     * meanwhile.
     *
     * @return what {@code apply} gave, or empty if a newer run has started
     */
    public synchronized <T> @NotNull Optional<T> applyIfNewest(long ticket, @NotNull Supplier<@NotNull T> apply) {
        return ticket == newest ? Optional.of(apply.get()) : Optional.empty();
    }
}
