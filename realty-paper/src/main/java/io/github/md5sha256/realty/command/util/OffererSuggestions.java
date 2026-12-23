package io.github.md5sha256.realty.command.util;

import io.github.md5sha256.realty.api.ExecutorState;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.github.md5sha256.realty.util.ExpiringReads;
import org.bukkit.entity.Player;
import org.incendo.cloud.suggestion.Suggestion;
import org.jetbrains.annotations.NotNull;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Suggests the parties whose offers a player may answer on a plot. Each answer is kept for
 * {@link PartySuggestions#TTL}, because a client asks again at every key typed.
 */
public final class OffererSuggestions {

    private record Asked(@NotNull UUID player, @NotNull UUID world, @NotNull String regionId) {
    }

    private final OffererFinder offerers;
    private final BuyingParty buying;
    private final ExecutorState executorState;
    private final ExpiringReads<Asked, List<Suggestion>> kept;

    public OffererSuggestions(@NotNull OffererFinder offerers, @NotNull BuyingParty buying,
                              @NotNull ExecutorState executorState, @NotNull Clock clock) {
        this.offerers = offerers;
        this.buying = buying;
        this.executorState = executorState;
        this.kept = new ExpiringReads<>(clock, PartySuggestions.TTL);
    }

    /** Empty when there is no offer, when the player may not answer one, and when the read fails. */
    public @NotNull CompletableFuture<List<Suggestion>> on(@NotNull Player player, @NotNull WorldGuardRegion region) {
        Asked asked = new Asked(player.getUniqueId(), region.world().getUID(), region.region().getId());
        return this.kept.get(asked, _ -> this.offerers.offerers(player, region)
                .thenApplyAsync(parties -> parties.stream().map(this.buying::suggestion).toList(),
                        this.executorState.dbExec()), List.of());
    }
}
