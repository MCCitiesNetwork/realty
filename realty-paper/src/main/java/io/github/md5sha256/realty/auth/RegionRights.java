package io.github.md5sha256.realty.auth;

import io.github.md5sha256.realty.api.ActorContext;
import io.github.md5sha256.realty.api.ExecutorState;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.github.md5sha256.realty.database.entity.FreeholdContractEntity;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.List;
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

    /**
     * Whether the player may act on the region at the given tier. A freehold with a titleholder is
     * decided by the titleholder; any other region, such as a lease, by WorldGuard. Asks the database
     * and Treasury on the database executor, where the answer also arrives.
     *
     * @param ownsInWorldGuard whether WorldGuard lists the player as an owner, read by the caller on the
     *                         main thread
     */
    public @NotNull CompletableFuture<Boolean> may(@NotNull Player player, @NotNull WorldGuardRegion region,
                                                   boolean ownsInWorldGuard, @NotNull Tier tier) {
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        return CompletableFuture.supplyAsync(() -> {
            FreeholdContractEntity freehold = this.backend.getFreeholdContract(regionId, worldId);
            Party titleHolder = freehold == null ? null : freehold.titleHolderParty();
            if (titleHolder == null) {
                return ownsInWorldGuard;
            }
            ActorContext actor = this.actors.of(player, false, List.of(titleHolder));
            return switch (tier) {
                case MANAGE -> actor.mayManage(titleHolder);
                case DISPOSE -> actor.mayReassign(titleHolder);
            };
        }, this.executorState.dbExec());
    }
}
