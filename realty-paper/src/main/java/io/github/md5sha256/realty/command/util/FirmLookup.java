package io.github.md5sha256.realty.command.util;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds a firm's default account by the firm's name, through the Business plugin.
 *
 * <p>Realty owns this interface so that {@link PartyResolver} names no Treasury type for it: the
 * implementation that does is built only when Treasury is installed.</p>
 */
public interface FirmLookup {

    /** For a server without Treasury, where no firm can be found. */
    FirmLookup NONE = new FirmLookup() {
        @Override
        public boolean isAvailable() {
            return false;
        }

        @Override
        public @Nullable Integer defaultAccountId(@NotNull String firmName) {
            return null;
        }
    };

    /** Whether the Business plugin is enabled now. It can enable after Realty. */
    boolean isAvailable();

    /** @return the firm's default account id, or {@code null} if no live firm has the name */
    @Nullable Integer defaultAccountId(@NotNull String firmName);
}
