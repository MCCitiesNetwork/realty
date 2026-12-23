package io.github.md5sha256.realty.economy;

import io.github.md5sha256.realty.party.FirmStaff;
import io.paradaux.business.api.BusinessApi;
import io.paradaux.business.model.Firm;
import io.paradaux.business.model.FirmEmployee;
import org.bukkit.Server;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Reads a firm's staff through the {@link BusinessApi} that the Business plugin registers. The
 * service is looked up on each use, because Business enables after Realty and can be reloaded.
 */
public final class BusinessFirmStaff implements FirmStaff {

    private final Server server;

    public BusinessFirmStaff(@NotNull Server server) {
        this.server = server;
    }

    @Override
    public @NotNull Result forAccount(int accountId) {
        // Checked before BusinessApi is named: the JVM remembers a class it failed to find, so
        // naming it while Business is absent would keep failing after Business enables.
        if (!this.server.getPluginManager().isPluginEnabled("Business")) {
            return new Result.Unavailable("the Business plugin is not enabled");
        }
        try {
            return read(accountId);
        } catch (RuntimeException | LinkageError ex) {
            return new Result.Unavailable("Business could not be asked: " + ex);
        }
    }

    private @NotNull Result read(int accountId) {
        BusinessApi business = this.server.getServicesManager().load(BusinessApi.class);
        if (business == null) {
            return new Result.Unavailable("Business has not registered its API");
        }
        Firm firm = business.firms().getFirmByAccountId(accountId);
        if (firm == null) {
            return new Result.NoFirm();
        }
        boolean disbanded = Boolean.TRUE.equals(firm.getArchived());
        Map<UUID, String> roles = new HashMap<>();
        if (!disbanded) {
            for (FirmEmployee employee : business.staff().getEmployees(firm.getFirmId())) {
                if (Boolean.TRUE.equals(employee.getCurrent())) {
                    roles.put(employee.getPlayerUuid(), employee.getRoleName());
                }
            }
        }
        return new Result.Staff(firm.getFirmId(), disbanded, firm.getProprietorUuid(), Map.copyOf(roles));
    }
}
