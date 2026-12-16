package io.github.md5sha256.realty.economy;

import io.github.md5sha256.realty.command.util.FirmLookup;
import io.paradaux.treasury.api.BusinessAccountLookup;
import org.bukkit.Server;
import org.jetbrains.annotations.NotNull;

import java.util.Optional;
import java.util.OptionalInt;
import java.util.logging.Logger;

/**
 * Finds firms through the {@link BusinessAccountLookup} that the Business plugin registers. The
 * service is looked up at each {@link #current()}, because Business enables after Realty and can be
 * reloaded. Build it only when Treasury is installed.
 */
public final class BusinessFirmLookup implements FirmLookup {

    private final Server server;

    public BusinessFirmLookup(@NotNull Server server) {
        this.server = server;
    }

    /**
     * Whether the installed Treasury has {@link BusinessAccountLookup}. A Treasury from before it
     * still runs Realty, and a firm is then named by {@code #<id>}; {@code logger} says so.
     */
    public static boolean isSupported(@NotNull Logger logger) {
        try {
            return BusinessAccountLookup.class.getName() != null;
        } catch (NoClassDefFoundError ex) {
            logger.warning("This Treasury cannot find a firm by its name; name a business account by #<id>"
                    + " until Treasury is updated.");
            return false;
        }
    }

    @Override
    public @NotNull Optional<Firms> current() {
        BusinessAccountLookup lookup = server.getServicesManager().load(BusinessAccountLookup.class);
        if (lookup == null) {
            return Optional.empty();
        }
        return Optional.of(firmName -> {
            Integer id = lookup.findDefaultAccount(firmName);
            return id != null ? OptionalInt.of(id) : OptionalInt.empty();
        });
    }
}
