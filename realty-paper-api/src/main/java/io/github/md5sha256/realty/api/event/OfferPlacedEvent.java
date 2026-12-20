package io.github.md5sha256.realty.api.event;

import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Called after a purchase offer has been recorded on a freehold region.
 */
public class OfferPlacedEvent extends RealtyRegionEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Party offerer;
    private final UUID placedBy;
    private final Party titleHolder;
    private final double price;

    /**
     * Creates the event for an offerer and a title holder who are players.
     */
    public OfferPlacedEvent(@NotNull WorldGuardRegion region,
                            @NotNull UUID offererId,
                            @Nullable UUID titleHolderId,
                            double price) {
        this(region, Party.personal(offererId), offererId,
                titleHolderId == null ? null : Party.personal(titleHolderId), price);
    }

    public OfferPlacedEvent(@NotNull WorldGuardRegion region, @NotNull Party offerer,
                            @NotNull UUID placedBy, @Nullable Party titleHolder, double price) {
        super(region);
        this.offerer = offerer;
        this.placedBy = placedBy;
        this.titleHolder = titleHolder;
        this.price = price;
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

    /**
     * The player who made the offer.
     */
    public @NotNull UUID getPlacedBy() {
        return this.placedBy;
    }

    /**
     * The current title holder who received the offer, or {@code null} if the
     * region is held only by an authority.
     */
    public @Nullable Party getTitleHolder() {
        return this.titleHolder;
    }

    /**
     * The current title holder who received the offer, or {@code null} if the
     * region is held only by an authority.
     *
     * @deprecated use {@link #getTitleHolder()}; {@code null} when the title holder is not a player.
     * Removed in 3.0.0.
     */
    @Deprecated(forRemoval = true)
    public @Nullable UUID getTitleHolderId() {
        return Party.playerUuidOf(this.titleHolder).orElse(null);
    }

    /**
     * The offered price.
     */
    public double getPrice() {
        return this.price;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static @NotNull HandlerList getHandlerList() {
        return HANDLERS;
    }
}
