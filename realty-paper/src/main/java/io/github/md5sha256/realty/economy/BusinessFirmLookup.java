package io.github.md5sha256.realty.economy;

import io.github.md5sha256.realty.command.util.FirmLookup;
import io.paradaux.treasury.api.BusinessAccountLookup;
import org.bukkit.Server;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds firms through the {@link BusinessAccountLookup} that the Business plugin registers. The
 * service is looked up at each call, because Business enables after Realty and can be reloaded.
 * Build it only when Treasury is installed.
 */
public final class BusinessFirmLookup implements FirmLookup {

    private final Server server;

    public BusinessFirmLookup(@NotNull Server server) {
        this.server = server;
    }

    @Override
    public boolean isAvailable() {
        return lookup() != null;
    }

    @Override
    public @Nullable Integer defaultAccountId(@NotNull String firmName) {
        BusinessAccountLookup lookup = lookup();
        return lookup != null ? lookup.findDefaultAccount(firmName) : null;
    }

    private @Nullable BusinessAccountLookup lookup() {
        return server.getServicesManager().load(BusinessAccountLookup.class);
    }
}
