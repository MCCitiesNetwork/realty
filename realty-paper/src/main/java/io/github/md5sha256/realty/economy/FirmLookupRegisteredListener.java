package io.github.md5sha256.realty.economy;

import io.paradaux.treasury.api.BusinessAccountLookup;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.ServiceRegisterEvent;
import org.jetbrains.annotations.NotNull;

/**
 * Runs a task when the Business plugin registers its {@link BusinessAccountLookup}, after which a
 * firm named by its name can be found. Business soft-depends on Realty, so it registers after Realty
 * enables, and again whenever it is reloaded. Register this only when Treasury is installed.
 *
 * <p>Nothing is run when the lookup is unregistered: a party already resolved keeps its account
 * id, which stays valid, and Business unregisters at every shutdown.</p>
 */
public final class FirmLookupRegisteredListener implements Listener {

    private final Runnable onRegistered;

    public FirmLookupRegisteredListener(@NotNull Runnable onRegistered) {
        this.onRegistered = onRegistered;
    }

    @EventHandler
    public void onRegister(@NotNull ServiceRegisterEvent event) {
        if (event.getProvider().getService() == BusinessAccountLookup.class) {
            this.onRegistered.run();
        }
    }
}
