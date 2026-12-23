package io.github.md5sha256.realty.auth;

import com.sk89q.worldguard.LocalPlayer;
import io.github.md5sha256.realty.api.ActorContext;
import io.github.md5sha256.realty.api.ExecutorState;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.github.md5sha256.realty.database.entity.FreeholdContractEntity;
import io.github.md5sha256.realty.database.entity.LeaseholdContractEntity;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Who runs a region. WorldGuard's owner list does not say: the members of an account that holds a
 * freehold are owners there so that they can build, though they may not sell it.
 */
public final class RegionRights {

    /** What the player wants to do with the region. */
    public enum Tier {
        /** Run it: its members, subregions and schematics. */
        MANAGE,
        /** Give it away or appoint who sells it. For an account's land this takes an authorizer. */
        DISPOSE
    }

    private final ActorContexts actors;
    private final RealtyBackend backend;
    private final ExecutorState executorState;

    public RegionRights(@NotNull ActorContexts actors, @NotNull RealtyBackend backend,
                        @NotNull ExecutorState executorState) {
        this.actors = actors;
        this.backend = backend;
        this.executorState = executorState;
    }

    /** Whether WorldGuard lists the player as an owner. Read it on the main thread. */
    public enum Owns {
        /** The region itself lists the player, by name or by a permission group. */
        DIRECTLY,
        /** Only a parent region does. An account's members own its land there, to build on it. */
        THROUGH_PARENT,
        NO;

        public static @NotNull Owns of(@NotNull WorldGuardRegion region, @NotNull LocalPlayer player) {
            if (region.region().getOwners().contains(player)) {
                return DIRECTLY;
            }
            return region.region().isOwner(player) ? THROUGH_PARENT : NO;
        }
    }

    /** Whether the player may act, and for whom they act on this region. */
    public record Decision(boolean may, @NotNull ActorContext actor) {}

    /**
     * Whether the player may act on the region at the given tier. Asks the database and Treasury on the
     * database executor, where the answer also arrives. See {@link #decide}.
     */
    public @NotNull CompletableFuture<Boolean> may(@NotNull Player player, @NotNull WorldGuardRegion region,
                                                   @NotNull Owns owns, @NotNull Tier tier) {
        return CompletableFuture.supplyAsync(() -> decide(player, false, region, owns, tier).may(),
                this.executorState.dbExec());
    }

    /**
     * Decides a freehold by its titleholder, or while it has none by its authority, as in the backend;
     * its direct WorldGuard owners may also manage one without a titleholder. A leasehold is managed by its
     * landlord and, while it is let, by the region's own WorldGuard owners, which is where its tenant is;
     * only its landlord disposes of it. WorldGuard alone decides a region with no contract. Does
     * blocking I/O: call it on the database executor.
     *
     * @param bypass whether the player holds the command's admin permission
     * @param extra  further parties to test the player against, such as a new titleholder
     */
    public @NotNull Decision decide(@NotNull OfflinePlayer player, boolean bypass, @NotNull WorldGuardRegion region,
                                    @NotNull Owns owns, @NotNull Tier tier, @NotNull Party... extra) {
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        FreeholdContractEntity freehold = this.backend.getFreeholdContract(regionId, worldId);
        LeaseholdContractEntity lease = this.backend.getLeaseholdContract(regionId, worldId);
        ActorContext actor = this.actors.forContracts(player, bypass, freehold, lease, extra);
        return new Decision(bypass || may(actor, freehold, lease, owns, tier), actor);
    }

    private static boolean may(@NotNull ActorContext actor, @Nullable FreeholdContractEntity freehold,
                               @Nullable LeaseholdContractEntity lease, @NotNull Owns owns, @NotNull Tier tier) {
        if (freehold != null) {
            Party titleHolder = freehold.titleHolderParty();
            return switch (tier) {
                case MANAGE -> titleHolder != null ? actor.mayManage(titleHolder)
                        : owns == Owns.DIRECTLY || actor.mayDispose(freehold);
                case DISPOSE -> actor.mayDispose(freehold);
            };
        }
        if (lease != null) {
            return switch (tier) {
                // Without a tenant a direct owner is left over from someone who had the region before.
                case MANAGE -> lease.tenantId() != null && owns == Owns.DIRECTLY || actor.mayManage(lease.landlord());
                case DISPOSE -> actor.mayReassign(lease.landlord());
            };
        }
        return owns != Owns.NO;
    }
}
