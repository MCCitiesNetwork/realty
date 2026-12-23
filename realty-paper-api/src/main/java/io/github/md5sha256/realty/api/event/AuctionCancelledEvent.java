package io.github.md5sha256.realty.api.event;

import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Called after an auction on a region has been cancelled.
 */
public class AuctionCancelledEvent extends RealtyRegionEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID actorId;
    private final List<RealtyBackend.Placed> bidders;

    /**
     * Creates the event for bidders who are players acting for themselves.
     */
    public AuctionCancelledEvent(@NotNull WorldGuardRegion region,
                                 @Nullable UUID actorId,
                                 @NotNull List<UUID> bidderIds) {
        this(region, bidderIds.stream()
                .map(id -> new RealtyBackend.Placed(Party.personal(id), id))
                .toList(), actorId);
    }

    public AuctionCancelledEvent(@NotNull WorldGuardRegion region,
                                 @NotNull List<RealtyBackend.Placed> bidders,
                                 @Nullable UUID actorId) {
        super(region);
        this.actorId = actorId;
        this.bidders = List.copyOf(bidders);
    }

    /**
     * The player who cancelled the auction, or empty when the console or a plugin did.
     */
    public @NotNull Optional<UUID> getActorId() {
        return Optional.ofNullable(this.actorId);
    }

    /**
     * Every party that had bid on the auction, each with the player who placed its highest bid.
     */
    public @NotNull List<RealtyBackend.Placed> getBidders() {
        return this.bidders;
    }

    /**
     * Every player who had bid on the auction for themselves.
     *
     * @deprecated use {@link #getBidders()}; leaves out bidders that are not players.
     * Removed in 3.0.0.
     */
    @Deprecated(forRemoval = true)
    public @NotNull List<UUID> getBidderIds() {
        return this.bidders.stream().flatMap(bidder -> Party.playerUuidOf(bidder.party()).stream()).toList();
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static @NotNull HandlerList getHandlerList() {
        return HANDLERS;
    }
}
