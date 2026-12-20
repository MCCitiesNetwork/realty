package io.github.md5sha256.realty.api.event;

import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.UUID;

/**
 * Called after a title holder has rejected a pending offer on a region.
 */
public class OfferRejectedEvent extends RealtyRegionEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID rejecterId;
    private final Party offerer;
    private final UUID placedBy;

    /**
     * Creates the event for an offerer who is a player acting for themselves.
     */
    public OfferRejectedEvent(@NotNull WorldGuardRegion region,
                              @Nullable UUID rejecterId,
                              @NotNull UUID offererId) {
        this(region, rejecterId, Party.personal(offererId), offererId);
    }

    public OfferRejectedEvent(@NotNull WorldGuardRegion region,
                              @Nullable UUID rejecterId,
                              @NotNull Party offerer,
                              @NotNull UUID placedBy) {
        super(region);
        this.rejecterId = rejecterId;
        this.offerer = offerer;
        this.placedBy = placedBy;
    }

    /**
     * The player who rejected the offer, or empty when the console or a plugin did.
     */
    public @NotNull Optional<UUID> getRejecterId() {
        return Optional.ofNullable(this.rejecterId);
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

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static @NotNull HandlerList getHandlerList() {
        return HANDLERS;
    }
}
