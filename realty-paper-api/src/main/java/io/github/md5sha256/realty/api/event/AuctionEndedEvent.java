package io.github.md5sha256.realty.api.event;

import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Called after an auction has ended, whether or not a winning bid was placed.
 */
public class AuctionEndedEvent extends RealtyRegionEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Party winner;
    private final UUID placedBy;
    private final UUID auctioneerId;

    /**
     * Creates the event for a winner who is a player acting for themselves, or for no winner.
     */
    public AuctionEndedEvent(@NotNull WorldGuardRegion region,
                             @Nullable UUID winnerId,
                             @NotNull UUID auctioneerId) {
        this(region, winnerId == null ? null : Party.personal(winnerId), winnerId, auctioneerId);
    }

    public AuctionEndedEvent(@NotNull WorldGuardRegion region,
                             @Nullable Party winner,
                             @Nullable UUID placedBy,
                             @NotNull UUID auctioneerId) {
        super(region);
        this.winner = winner;
        this.placedBy = placedBy;
        this.auctioneerId = auctioneerId;
    }

    /**
     * The winning bidder, or {@code null} if the auction ended without a winning bid.
     */
    public @Nullable Party getWinner() {
        return this.winner;
    }

    /**
     * The winning bidder, or {@code null} if the auction ended without a winning bid.
     *
     * @deprecated use {@link #getWinner()}; also {@code null} when the winner is not a player.
     * Removed in 3.0.0.
     */
    @Deprecated(forRemoval = true)
    public @Nullable UUID getWinnerId() {
        return Party.playerUuidOf(this.winner).orElse(null);
    }

    /**
     * The player who placed the winning bid, or {@code null} if there was none.
     */
    public @Nullable UUID getPlacedBy() {
        return this.placedBy;
    }

    /**
     * The player who created the auction.
     */
    public @NotNull UUID getAuctioneerId() {
        return this.auctioneerId;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static @NotNull HandlerList getHandlerList() {
        return HANDLERS;
    }
}
