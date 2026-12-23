package io.github.md5sha256.realty.api.event;

import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Called after a bid has been placed on an auctioned region.
 */
public class AuctionBidPlacedEvent extends RealtyRegionEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Party bidder;
    private final UUID placedBy;
    private final double bidAmount;
    private final RealtyBackend.Placed previousBidder;
    private final Instant biddingEndsAt;

    /**
     * Creates the event for bidders who are players acting for themselves.
     */
    public AuctionBidPlacedEvent(@NotNull WorldGuardRegion region,
                                 @NotNull UUID bidderId,
                                 double bidAmount,
                                 @Nullable UUID previousBidderId,
                                 @NotNull Instant biddingEndsAt) {
        this(region, Party.personal(bidderId), bidderId, bidAmount,
                previousBidderId == null ? null
                        : new RealtyBackend.Placed(Party.personal(previousBidderId), previousBidderId),
                biddingEndsAt);
    }

    public AuctionBidPlacedEvent(@NotNull WorldGuardRegion region,
                                 @NotNull Party bidder,
                                 @NotNull UUID placedBy,
                                 double bidAmount,
                                 @Nullable RealtyBackend.Placed previousBidder,
                                 @NotNull Instant biddingEndsAt) {
        super(region);
        this.bidder = bidder;
        this.placedBy = placedBy;
        this.bidAmount = bidAmount;
        this.previousBidder = previousBidder;
        this.biddingEndsAt = biddingEndsAt;
    }

    /**
     * The party the bid was placed for.
     */
    public @NotNull Party getBidder() {
        return this.bidder;
    }

    /**
     * The party the bid was placed for.
     *
     * @deprecated use {@link #getBidder()}; {@code null} when the bidder is not a player.
     * Removed in 3.0.0.
     */
    @Deprecated(forRemoval = true)
    public @Nullable UUID getBidderId() {
        return Party.playerUuidOf(this.bidder).orElse(null);
    }

    /**
     * The player who placed the bid.
     */
    public @NotNull UUID getPlacedBy() {
        return this.placedBy;
    }

    /**
     * The amount bid.
     */
    public double getBidAmount() {
        return this.bidAmount;
    }

    /**
     * The party that held the highest bid before this one and the player who placed it, or empty if
     * this is the first bid.
     */
    public @NotNull Optional<RealtyBackend.Placed> getPreviousBidder() {
        return Optional.ofNullable(this.previousBidder);
    }

    /**
     * The player who held the highest bid before this one, or empty if this is the first bid.
     *
     * @deprecated use {@link #getPreviousBidder()}; also empty when that bidder is not a player.
     * Removed in 3.0.0.
     */
    @Deprecated(forRemoval = true)
    public @NotNull Optional<UUID> getPreviousBidderId() {
        return getPreviousBidder().map(RealtyBackend.Placed::party).flatMap(Party::playerUuidOf);
    }

    /**
     * When bidding now ends, unless another bid moves it later.
     */
    public @NotNull Instant getBiddingEndsAt() {
        return this.biddingEndsAt;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static @NotNull HandlerList getHandlerList() {
        return HANDLERS;
    }
}
