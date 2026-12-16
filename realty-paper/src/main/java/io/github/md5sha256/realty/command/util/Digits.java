package io.github.md5sha256.realty.command.util;

import org.jetbrains.annotations.NotNull;

import java.util.OptionalInt;

/** Reads a count or an id that a sender or a permission node writes as plain digits. */
public final class Digits {

    private Digits() {}

    /**
     * Digits only, so that {@code +5} and {@code -5} are not counts.
     *
     * @return the number; empty when {@code text} is not digits only, or too large for an {@code int}
     */
    public static @NotNull OptionalInt parse(@NotNull String text) {
        if (text.isEmpty() || !text.chars().allMatch(c -> c >= '0' && c <= '9')) {
            return OptionalInt.empty();
        }
        try {
            return OptionalInt.of(Integer.parseInt(text));
        } catch (NumberFormatException tooLarge) {
            return OptionalInt.empty();
        }
    }
}
