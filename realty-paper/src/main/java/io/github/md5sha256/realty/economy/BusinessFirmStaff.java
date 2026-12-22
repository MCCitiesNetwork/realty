package io.github.md5sha256.realty.economy;

import io.github.md5sha256.realty.party.FirmStaff;
import io.paradaux.business.api.BusinessApi;
import io.paradaux.business.model.Firm;
import io.paradaux.business.model.FirmEmployee;
import io.paradaux.business.model.FirmRole;
import org.bukkit.Server;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import java.util.stream.Collectors;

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

    /** Reads the firm alone, not its staff. */
    @Override
    public @NotNull Optional<String> name(int accountId) {
        // The same order as in forAccount, for the same reason.
        if (!this.server.getPluginManager().isPluginEnabled("Business")) {
            return Optional.empty();
        }
        try {
            return readName(accountId);
        } catch (RuntimeException | LinkageError ex) {
            this.server.getLogger().log(Level.WARNING, "Business could not be asked for the firm of account #" + accountId, ex);
            return Optional.empty();
        }
    }

    private @NotNull Optional<String> readName(int accountId) {
        BusinessApi business = this.server.getServicesManager().load(BusinessApi.class);
        Firm firm = business == null ? null : business.firms().getFirmByAccountId(accountId);
        return firm == null ? Optional.empty() : Optional.ofNullable(firm.getDisplayName());
    }

    @Override
    public @NotNull Optional<Set<String>> roles(int firmId) {
        // The same order as in forAccount, for the same reason.
        if (!this.server.getPluginManager().isPluginEnabled("Business")) {
            return Optional.empty();
        }
        try {
            return readRoles(firmId);
        } catch (RuntimeException | LinkageError ex) {
            this.server.getLogger().log(Level.WARNING, "Business could not be asked for the roles of firm #" + firmId, ex);
            return Optional.empty();
        }
    }

    private @NotNull Optional<Set<String>> readRoles(int firmId) {
        BusinessApi business = this.server.getServicesManager().load(BusinessApi.class);
        return business == null ? Optional.empty() : Optional.of(business.roles().getRoles(firmId).stream()
                .map(FirmRole::getRoleName).collect(Collectors.toUnmodifiableSet()));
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
        return new Result.Staff(firm.getFirmId(), disbanded, firm.getProprietorUuid(), Map.copyOf(roles),
                Objects.requireNonNullElse(firm.getDisplayName(), "#" + firm.getFirmId()));
    }
}
