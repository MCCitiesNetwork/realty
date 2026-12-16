package io.github.md5sha256.realty.listener;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.ServerLoadEvent;
import org.jetbrains.annotations.NotNull;

/**
 * Runs a task once every plugin has enabled. Business enables after Realty, because it soft-depends
 * on it, so its firm lookup is not yet registered while Realty enables: a party named in
 * settings.yml or fees.yml by a firm's name is only found once the server has loaded.
 */
public final class ServerLoadedListener implements Listener {

    private final Runnable onLoaded;

    public ServerLoadedListener(@NotNull Runnable onLoaded) {
        this.onLoaded = onLoaded;
    }

    @EventHandler
    public void onServerLoad(@NotNull ServerLoadEvent event) {
        onLoaded.run();
    }
}
