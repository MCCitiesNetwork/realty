package io.github.md5sha256.realty.access;

import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import io.github.md5sha256.realty.api.Party;
import io.paradaux.treasury.api.TreasuryApi;
import io.paradaux.treasury.model.economy.Account;
import io.paradaux.treasury.model.economy.AccountMember;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Who a freehold's titleholder puts in its WorldGuard owners: a player themselves, a group as an
 * owner group, and an account every player who is its member or authorizer.
 */
public final class TitleOwners {

    /** The owners a titleholder gives its region, or why they could not be read. */
    public sealed interface Owners {
        record Known(@NotNull Set<UUID> players, @NotNull Set<String> groups) implements Owners {
            public Known {
                players = Set.copyOf(players);
                groups = Set.copyOf(groups);
            }
        }

        record Unknown(@NotNull String reason) implements Owners {}

        /** Treasury has the account but has closed it, which no later read will change. */
        record Archived(@NotNull String reason) implements Owners {}
    }

    private final @Nullable TreasuryApi treasury;

    /** @param treasury {@code null} without Treasury, when an account's people cannot be read */
    public TitleOwners(@Nullable TreasuryApi treasury) {
        this.treasury = treasury;
    }

    /** Asks Treasury for an account's members and authorizers, so call it on the database executor. */
    public @NotNull Owners of(@Nullable Party titleHolder) {
        return switch (titleHolder) {
            case null -> new Owners.Known(Set.of(), Set.of());
            case Party.Personal player -> new Owners.Known(Set.of(player.playerUuid()), Set.of());
            case Party.Group group -> new Owners.Known(Set.of(), Set.of(group.groupName()));
            case Party.Account account -> ofAccount(account.accountId());
        };
    }

    private @NotNull Owners ofAccount(int accountId) {
        if (this.treasury == null) {
            return new Owners.Unknown("Treasury is not installed");
        }
        try {
            Account account = this.treasury.getAccountById(accountId);
            if (account == null) {
                return new Owners.Unknown("Treasury has no account #" + accountId);
            }
            if (account.isArchived()) {
                return new Owners.Archived("account #" + accountId + " is archived");
            }
            Set<UUID> players = new HashSet<>();
            for (AccountMember member : this.treasury.getMembers(accountId)) {
                players.add(member.getMemberUuid());
            }
            for (AccountMember authorizer : this.treasury.getAuthorizers(accountId)) {
                players.add(authorizer.getMemberUuid());
            }
            return new Owners.Known(players, Set.of());
        } catch (RuntimeException ex) {
            return new Owners.Unknown(ex.getMessage() != null ? ex.getMessage() : ex.toString());
        }
    }

    /** Replaces the region's owners as a whole; its members are left alone. Call it on the main thread. */
    public static void apply(@NotNull ProtectedRegion region, @NotNull Owners.Known owners) {
        region.getOwners().clear();
        owners.players().forEach(region.getOwners()::addPlayer);
        owners.groups().forEach(region.getOwners()::addGroup);
    }
}
