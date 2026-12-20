package io.github.md5sha256.realty.api.event;

import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import org.bukkit.event.Cancellable;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Called before a bid is placed on an auctioned region.
 */
public class AuctionBidEvent extends RealtyRegionEvent implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Party bidder;
    private final UUID placedBy;
    private final double bidAmount;
    private boolean cancelled;

    /**
     * Creates the event for a bidder who is a player acting for themselves.
     */
    public AuctionBidEvent(@NotNull WorldGuardRegion region,
                           @NotNull UUID bidderId,
                           double bidAmount) {
        this(region, Party.personal(bidderId), bidderId, bidAmount);
    }

    public AuctionBidEvent(@NotNull WorldGuardRegion region,
                           @NotNull Party bidder,
                           @NotNull UUID placedBy,
                           double bidAmount) {
        super(region);
        this.bidder = bidder;
        this.placedBy = placedBy;
        this.bidAmount = bidAmount;
    }

    /**
     * The party the bid is for.
     */
    public @NotNull Party getBidder() {
        return this.bidder;
    }

    /**
     * The party the bid is for.
     *
     * @deprecated use {@link #getBidder()}; {@code null} when the bidder is not a player.
     * Removed in 3.0.0.
     */
    @Deprecated(forRemoval = true)
    public @Nullable UUID getBidderId() {
        return Party.playerUuidOf(this.bidder).orElse(null);
    }

    /**
     * The player placing the bid.
     */
    public @NotNull UUID getPlacedBy() {
        return this.placedBy;
    }

    /**
     * The amount being bid.
     */
    public double getBidAmount() {
        return this.bidAmount;
    }

    @Override
    public boolean isCancelled() {
        return this.cancelled;
    }

    @Override
    public void setCancelled(boolean cancel) {
        this.cancelled = cancel;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static @NotNull HandlerList getHandlerList() {
        return HANDLERS;
    }
}
