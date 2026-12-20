package io.github.md5sha256.realty.api.event;

import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Called after a title holder has accepted a pending offer on a region.
 */
public class OfferAcceptedEvent extends RealtyRegionEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID accepterId;
    private final Party offerer;
    private final UUID placedBy;
    private final double price;
    private final double totalDue;
    private final @Nullable Instant paymentDeadline;

    /**
     * Creates the event for an offerer who is a player acting for themselves.
     */
    public OfferAcceptedEvent(@NotNull WorldGuardRegion region,
                              @NotNull UUID accepterId,
                              @NotNull UUID offererId,
                              double price,
                              double totalDue,
                              @NotNull Instant paymentDeadline) {
        this(region, accepterId, Party.personal(offererId), offererId, price, totalDue, paymentDeadline);
    }

    /**
     * @param placedBy        the player who made the offer
     * @param price           the offer's price
     * @param totalDue        what the offerer owes: the price plus the buyer's fees, as locked on acceptance
     * @param paymentDeadline when the offerer must have paid by
     */
    public OfferAcceptedEvent(@NotNull WorldGuardRegion region,
                              @NotNull UUID accepterId,
                              @NotNull Party offerer,
                              @NotNull UUID placedBy,
                              double price,
                              double totalDue,
                              @NotNull Instant paymentDeadline) {
        super(region);
        this.accepterId = accepterId;
        this.offerer = offerer;
        this.placedBy = placedBy;
        this.price = price;
        this.totalDue = totalDue;
        this.paymentDeadline = paymentDeadline;
    }

    /**
     * @deprecated says nothing of what the offerer owes; use the constructor that does.
     */
    @Deprecated
    public OfferAcceptedEvent(@NotNull WorldGuardRegion region,
                              @NotNull UUID accepterId,
                              @NotNull UUID offererId) {
        super(region);
        this.accepterId = accepterId;
        this.offerer = Party.personal(offererId);
        this.placedBy = offererId;
        this.price = 0;
        this.totalDue = 0;
        this.paymentDeadline = null;
    }

    /**
     * The player who accepted the offer.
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

    /**
     * The player who made the offer.
     */
    public @NotNull UUID getPlacedBy() {
        return this.placedBy;
    }

    /**
     * The offer's price, or 0 when the event was built without it.
     */
    public double getPrice() {
        return this.price;
    }

    /**
     * What the offerer owes: the price plus the buyer's fees, as locked on acceptance; 0 when the
     * event was built without it.
     */
    public double getTotalDue() {
        return this.totalDue;
    }

    /**
     * When the offerer must have paid by, or empty when the event was built without it.
     */
    public @NotNull Optional<Instant> getPaymentDeadline() {
        return Optional.ofNullable(this.paymentDeadline);
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static @NotNull HandlerList getHandlerList() {
        return HANDLERS;
    }
}
