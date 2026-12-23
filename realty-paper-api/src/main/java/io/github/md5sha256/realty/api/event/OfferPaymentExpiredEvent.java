package io.github.md5sha256.realty.api.event;

import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Called after a player who had an offer accepted missed the payment deadline.
 */
public class OfferPaymentExpiredEvent extends PaymentExpiredEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Party offerer;
    private final UUID placedBy;

    /**
     * Creates the event for an offerer who is a player acting for themselves.
     */
    public OfferPaymentExpiredEvent(@NotNull String regionId,
                                    @Nullable UUID worldId,
                                    @Nullable WorldGuardRegion region,
                                    @NotNull UUID offererId,
                                    double refundAmount,
                                    boolean refundPaid,
                                    boolean oldRules) {
        this(regionId, worldId, region, Party.personal(offererId), offererId, refundAmount, refundPaid, oldRules);
    }

    public OfferPaymentExpiredEvent(@NotNull String regionId,
                                    @Nullable UUID worldId,
                                    @Nullable WorldGuardRegion region,
                                    @NotNull Party offerer,
                                    @NotNull UUID placedBy,
                                    double refundAmount,
                                    boolean refundPaid,
                                    boolean oldRules) {
        super(regionId, worldId, region, refundAmount, refundPaid, oldRules);
        this.offerer = offerer;
        this.placedBy = placedBy;
    }

    /**
     * @deprecated says nothing of whether the refund was paid; use the constructor that does.
     */
    @Deprecated
    public OfferPaymentExpiredEvent(@NotNull String regionId,
                                    @Nullable UUID worldId,
                                    @Nullable WorldGuardRegion region,
                                    @NotNull UUID offererId,
                                    double refundAmount) {
        this(regionId, worldId, region, offererId, refundAmount, false, false);
    }

    /**
     * The party that missed the deadline.
     */
    public @NotNull Party getOfferer() {
        return this.offerer;
    }

    /**
     * The party that missed the deadline.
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
