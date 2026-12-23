package io.github.md5sha256.realty.api.event;

import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import org.bukkit.event.Cancellable;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Called before a purchase offer is placed on a freehold region.
 *
 * <p>Cancelling prevents the offer from being recorded.</p>
 */
public class OfferPlaceEvent extends RealtyRegionEvent implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Party offerer;
    private final UUID placedBy;
    private final double price;
    private boolean cancelled;

    /**
     * Creates the event for an offerer who is a player acting for themselves.
     */
    public OfferPlaceEvent(@NotNull WorldGuardRegion region, @NotNull UUID offererId, double price) {
        this(region, Party.personal(offererId), offererId, price);
    }

    public OfferPlaceEvent(@NotNull WorldGuardRegion region, @NotNull Party offerer, @NotNull UUID placedBy,
                           double price) {
        super(region);
        this.offerer = offerer;
        this.placedBy = placedBy;
        this.price = price;
    }

    /**
     * The party the offer is for.
     */
    public @NotNull Party getOfferer() {
        return this.offerer;
    }

    /**
     * The party the offer is for.
     *
     * @deprecated use {@link #getOfferer()}; {@code null} when the offerer is not a player.
     * Removed in 3.0.0.
     */
    @Deprecated(forRemoval = true)
    public @Nullable UUID getOffererId() {
        return Party.playerUuidOf(this.offerer).orElse(null);
    }

    /**
     * The player making the offer.
     */
    public @NotNull UUID getPlacedBy() {
        return this.placedBy;
    }

    /**
     * The offered price.
     */
    public double getPrice() {
        return this.price;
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
