package io.github.md5sha256.realty.access;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.database.entity.PlotAccessEntity;
import io.github.md5sha256.realty.party.FirmStaff;
import org.jetbrains.annotations.NotNull;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What one sync reads from Treasury and Business: each account and firm is asked once, however many
 * plots use it. The reads are I/O, so call {@link #owners} and {@link #members} on the database executor.
 */
public final class AccessSources {

    private final TitleOwners titleOwners;
    private final FirmStaff staff;
    private final Map<Party, TitleOwners.Owners> owners = new ConcurrentHashMap<>();
    private final Map<Integer, FirmStaff.Result> firms = new ConcurrentHashMap<>();
    private final Set<String> problems = ConcurrentHashMap.newKeySet();

    public AccessSources(@NotNull TitleOwners titleOwners, @NotNull FirmStaff staff) {
        this.titleOwners = titleOwners;
        this.staff = staff;
    }

    public @NotNull TitleOwners.Owners owners(@NotNull Party titleHolder) {
        TitleOwners.Owners read = this.owners.computeIfAbsent(titleHolder, this.titleOwners::of);
        String reason = switch (read) {
            case TitleOwners.Owners.Known _ -> null;
            case TitleOwners.Owners.Unknown unknown -> unknown.reason();
            case TitleOwners.Owners.Archived archived -> archived.reason();
        };
        if (reason != null) {
            this.problems.add(Party.accountIdOf(titleHolder).isPresent()
                    ? "The people of account #" + Party.accountIdOf(titleHolder).getAsInt()
                            + " could not be read: " + reason
                    : reason);
        }
        return read;
    }

    /**
     * Everyone the entries let in. Empty when any source cannot be read: an outage must not lock
     * anyone out, so the region's members are then left alone. An account or firm that has closed lets
     * nobody in: that never changes back, so waiting for it would keep everyone on the plot for good.
     */
    public @NotNull Optional<Set<UUID>> members(@NotNull List<PlotAccessEntity> entries) {
        Set<UUID> members = new HashSet<>();
        boolean known = true;
        // Every entry is read even after one fails, so that each problem is reported.
        for (PlotAccessEntity entry : entries) {
            Optional<Set<UUID>> people = people(entry);
            people.ifPresent(members::addAll);
            known &= people.isPresent();
        }
        return known ? Optional.of(members) : Optional.empty();
    }

    private @NotNull Optional<Set<UUID>> people(@NotNull PlotAccessEntity entry) {
        if (entry.accountKind() != AccountKind.BUSINESS) {
            return switch (owners(Party.account(entry.accountId(), entry.accountKind()))) {
                case TitleOwners.Owners.Known known -> Optional.of(known.players());
                case TitleOwners.Owners.Archived _ -> Optional.of(Set.of());
                case TitleOwners.Owners.Unknown _ -> Optional.empty();
            };
        }
        return switch (this.firms.computeIfAbsent(entry.accountId(), this.staff::forAccount)) {
            case FirmStaff.Result.Staff firm when firm.disbanded() ->
                    closed("The firm " + firm.name() + " was disbanded");
            case FirmStaff.Result.Staff firm -> Optional.of(employees(firm, entry.roleName()));
            case FirmStaff.Result.NoFirm _ -> closed("Account #" + entry.accountId() + " belongs to no firm");
            case FirmStaff.Result.Unavailable(String reason) -> unread(reason);
        };
    }

    private static @NotNull Set<UUID> employees(@NotNull FirmStaff.Result.Staff firm, @NotNull String role) {
        Set<UUID> employees = new HashSet<>();
        if (role.isEmpty()) {
            employees.addAll(firm.roles().keySet());
            employees.add(firm.proprietor());
            return employees;
        }
        firm.roles().forEach((player, held) -> {
            if (held.equalsIgnoreCase(role)) {
                employees.add(player);
            }
        });
        return employees;
    }

    private @NotNull Optional<Set<UUID>> closed(@NotNull String problem) {
        this.problems.add(problem + ", so its access entries let nobody in");
        return Optional.of(Set.of());
    }

    private @NotNull Optional<Set<UUID>> unread(@NotNull String problem) {
        this.problems.add(problem);
        return Optional.empty();
    }

    /** Why anything could not be read so far, each reason once. */
    public @NotNull Set<String> problems() {
        return Set.copyOf(this.problems);
    }
}
