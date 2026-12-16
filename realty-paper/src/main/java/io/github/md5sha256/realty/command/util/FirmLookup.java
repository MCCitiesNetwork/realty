package io.github.md5sha256.realty.command.util;

import org.jetbrains.annotations.NotNull;

import java.util.Optional;
import java.util.OptionalInt;

/**
 * Finds a firm's default account by the firm's name, through the Business plugin.
 *
 * <p>Realty owns this interface so that a server without Treasury can build {@link PartyResolver}
 * with {@link #NONE}: the implementation that names Treasury's {@code BusinessAccountLookup} is
 * built only when Treasury is installed. The resolver's other Treasury calls run only when it was
 * given Treasury, which {@code PartyWithoutTreasuryTest} checks for every path.</p>
 */
@FunctionalInterface
public interface FirmLookup {

    /** For a server without Treasury, where no firm can be found. */
    FirmLookup NONE = Optional::empty;

    /**
     * The firms as the Business plugin has them now; empty while Business is not enabled, which it
     * is not until after Realty. One resolution reads this once and uses the answer throughout, so
     * that every lookup it makes sees Business in the same state.
     */
    @NotNull Optional<Firms> current();

    /** The firms of the Business plugin while it is enabled. */
    @FunctionalInterface
    interface Firms {

        /** @return the firm's default account id; empty if no live firm has the name */
        @NotNull OptionalInt defaultAccountId(@NotNull String firmName);
    }
}
