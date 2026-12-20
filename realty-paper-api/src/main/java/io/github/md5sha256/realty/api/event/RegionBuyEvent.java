package io.github.md5sha256.realty.api.event;

import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import org.bukkit.event.Cancellable;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Called before a player buys a freehold region at its listed price.
 *
 * <p>Cancelling this event prevents the purchase entirely: no economy transfer
 * or database change occurs.</p>
 */
public class RegionBuyEvent extends RealtyRegionEvent implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Party buyer;
    private final UUID placedBy;
    private boolean cancelled;

    /**
     * Creates the event for a buyer who is a player acting for themselves.
     */
    public RegionBuyEvent(@NotNull WorldGuardRegion region,
                          @NotNull UUID buyerId) {
        this(region, Party.personal(buyerId), buyerId);
    }

    public RegionBuyEvent(@NotNull WorldGuardRegion region, @NotNull Party buyer, @NotNull UUID placedBy) {
        super(region);
        this.buyer = buyer;
        this.placedBy = placedBy;
    }

    /**
     * The party the region is being bought for.
     */
    public @NotNull Party getBuyer() {
        return this.buyer;
    }

    /**
     * The party the region is being bought for.
     *
     * @deprecated use {@link #getBuyer()}; {@code null} when the buyer is not a player.
     * Removed in 3.0.0.
     */
    @Deprecated(forRemoval = true)
    public @Nullable UUID getBuyerId() {
        return Party.playerUuidOf(this.buyer).orElse(null);
    }

    /**
     * The player buying the region.
     */
    public @NotNull UUID getPlacedBy() {
        return this.placedBy;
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
