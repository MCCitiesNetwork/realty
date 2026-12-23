package io.github.md5sha256.realty.e2e;

import io.paradaux.business.api.BusinessApi;
import org.bukkit.Server;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

/**
 * Calls on Business's API. Kept apart from the plugin class so that the companion still loads on a
 * server without Business: nothing here is named until a spec asks for a firm. Business reads and
 * writes its database in these, so they run off the main thread.
 */
final class BusinessCalls {

    private BusinessCalls() {
    }

    private static @NotNull BusinessApi api(@NotNull Server server) {
        BusinessApi api = server.getServicesManager().load(BusinessApi.class);
        if (api == null) {
            throw new IllegalStateException("Business has not registered its API");
        }
        return api;
    }

    static void createFirm(@NotNull Server server, @NotNull String name, @NotNull UUID owner) {
        api(server).firms().createFirm(name, owner);
    }

    static void hire(@NotNull Server server, int firmId, @NotNull UUID player, @NotNull UUID actor) {
        api(server).staff().hire(firmId, player, actor);
    }

    static void fire(@NotNull Server server, int firmId, @NotNull UUID player, @NotNull UUID actor) {
        api(server).staff().fire(firmId, player, actor);
    }

    static void disbandFirm(@NotNull Server server, int firmId, @NotNull UUID actor) {
        api(server).firms().disbandFirm(firmId, actor);
    }
}
