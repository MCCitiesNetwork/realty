package io.github.md5sha256.realty.command.util;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds a firm's default account by the firm's name, through the Business plugin.
 *
 * <p>Realty owns this interface so that a server without Treasury can build {@link PartyResolver}
 * with {@link #NONE}: the implementation that names Treasury's {@code BusinessAccountLookup} is
 * built only when Treasury is installed. The resolver's other Treasury calls run only when it was
 * given Treasury, which {@code PartyWithoutTreasuryTest} checks for every path.</p>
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
