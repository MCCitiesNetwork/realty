package io.github.md5sha256.realty.api.event;

import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import org.bukkit.event.Cancellable;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Called before a title holder accepts a pending offer on a region.
 */
public class OfferAcceptEvent extends RealtyRegionEvent implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID accepterId;
    private final Party offerer;
    private boolean cancelled;

    /**
     * Creates the event for an offerer who is a player.
     */
    public OfferAcceptEvent(@NotNull WorldGuardRegion region,
                            @NotNull UUID accepterId,
                            @NotNull UUID offererId) {
        this(region, accepterId, Party.personal(offererId));
    }

    public OfferAcceptEvent(@NotNull WorldGuardRegion region,
                            @NotNull UUID accepterId,
                            @NotNull Party offerer) {
        super(region);
        this.accepterId = accepterId;
        this.offerer = offerer;
    }

    /**
     * The player accepting the offer.
     */
    public @NotNull UUID getAccepterId() {
        return this.accepterId;
    }

    /**
     * The party that made the offer.
     */
    public @NotNull Party getOfferer() {
        return this.offerer;
    }

    /**
     * The party that made the offer.
     *
     * @deprecated use {@link #getOfferer()}; {@code null} when the offerer is not a player.
     * Removed in 3.0.0.
     */
    @Deprecated(forRemoval = true)
    public @Nullable UUID getOffererId() {
        return Party.playerUuidOf(this.offerer).orElse(null);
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
