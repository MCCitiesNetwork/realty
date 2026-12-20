package io.github.md5sha256.realty.api.event;

import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Called after a player who won an auction missed the payment deadline.
 */
public class AuctionPaymentExpiredEvent extends PaymentExpiredEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Party bidder;
    private final UUID placedBy;

    /**
     * Creates the event for a bidder who is a player acting for themselves.
     */
    public AuctionPaymentExpiredEvent(@NotNull String regionId,
                                      @Nullable UUID worldId,
                                      @Nullable WorldGuardRegion region,
                                      @NotNull UUID bidderId,
                                      double refundAmount,
                                      boolean refundPaid,
                                      boolean oldRules) {
        this(regionId, worldId, region, Party.personal(bidderId), bidderId, refundAmount, refundPaid, oldRules);
    }

    public AuctionPaymentExpiredEvent(@NotNull String regionId,
                                      @Nullable UUID worldId,
                                      @Nullable WorldGuardRegion region,
                                      @NotNull Party bidder,
                                      @NotNull UUID placedBy,
                                      double refundAmount,
                                      boolean refundPaid,
                                      boolean oldRules) {
        super(regionId, worldId, region, refundAmount, refundPaid, oldRules);
        this.bidder = bidder;
        this.placedBy = placedBy;
    }

    /**
     * @deprecated says nothing of whether the refund was paid; use the constructor that does.
     */
    @Deprecated
    public AuctionPaymentExpiredEvent(@NotNull String regionId,
                                      @Nullable UUID worldId,
                                      @Nullable WorldGuardRegion region,
                                      @NotNull UUID bidderId,
                                      double refundAmount) {
        this(regionId, worldId, region, bidderId, refundAmount, false, false);
    }

    /**
     * The party that missed the deadline.
     */
    public @NotNull Party getBidder() {
        return this.bidder;
    }

    /**
     * The party that missed the deadline.
     *
     * @deprecated use {@link #getBidder()}; {@code null} when the bidder is not a player.
     * Removed in 3.0.0.
     */
    @Deprecated(forRemoval = true)
    public @Nullable UUID getBidderId() {
        return Party.playerUuidOf(this.bidder).orElse(null);
    }

    /**
     * The player who made the bid.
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
