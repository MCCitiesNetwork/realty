package io.github.md5sha256.realty.api.event;

import io.github.md5sha256.realty.api.FeeQuote;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Called after a player has successfully bought a freehold region. The economy
 * transfer and ownership change have already been committed.
 */
public class RegionBoughtEvent extends RealtyRegionEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Party newTitleHolder;
    private final UUID placedBy;
    private final Party previousTitleHolder;
    private final double price;
    private final FeeQuote fees;

    /**
     * Creates the event for a sale that carried no fees.
     */
    public RegionBoughtEvent(@NotNull WorldGuardRegion region,
                             @NotNull UUID buyerId,
                             @Nullable UUID previousTitleHolderId,
                             double price) {
        this(region, buyerId, previousTitleHolderId, price, FeeQuote.none(price));
    }

    /**
     * Creates the event for a buyer and a previous title holder who are players.
     */
    public RegionBoughtEvent(@NotNull WorldGuardRegion region,
                             @NotNull UUID buyerId,
                             @Nullable UUID previousTitleHolderId,
                             double price,
                             @NotNull FeeQuote fees) {
        this(region, Party.personal(buyerId), buyerId,
                previousTitleHolderId == null ? null : Party.personal(previousTitleHolderId), price, fees);
    }

    public RegionBoughtEvent(@NotNull WorldGuardRegion region,
                             @NotNull Party newTitleHolder,
                             @NotNull UUID placedBy,
                             @Nullable Party previousTitleHolder,
                             double price,
                             @NotNull FeeQuote fees) {
        super(region);
        this.newTitleHolder = newTitleHolder;
        this.placedBy = placedBy;
        this.previousTitleHolder = previousTitleHolder;
        this.price = price;
        this.fees = fees;
    }

    /**
     * The new title holder.
     */
    public @NotNull Party getNewTitleHolder() {
        return this.newTitleHolder;
    }

    /**
     * The new title holder.
     *
     * @deprecated use {@link #getNewTitleHolder()}; {@code null} when the title holder is not a player.
     * Removed in 3.0.0.
     */
    @Deprecated(forRemoval = true)
    public @Nullable UUID getBuyerId() {
        return Party.playerUuidOf(this.newTitleHolder).orElse(null);
    }

    /**
     * The previous title holder who received the payment, or {@code null} if the
     * region was previously held only by an authority.
     */
    public @Nullable Party getPreviousTitleHolder() {
        return this.previousTitleHolder;
    }

    /**
     * The previous title holder who received the payment, or {@code null} if the
     * region was previously held only by an authority.
     *
     * @deprecated use {@link #getPreviousTitleHolder()}; {@code null} when the title holder is not a player.
     * Removed in 3.0.0.
     */
    @Deprecated(forRemoval = true)
    public @Nullable UUID getPreviousTitleHolderId() {
        return Party.playerUuidOf(this.previousTitleHolder).orElse(null);
    }

    /**
     * The player who bought the region.
     */
    public @NotNull UUID getPlacedBy() {
        return this.placedBy;
    }

    /**
     * The price paid.
     */
    public double getPrice() {
        return this.price;
    }

    /**
     * The fees the sale carried: the fee lines, what the buyer paid in all and what the seller
     * received after fees. {@link FeeQuote#none(double)} when it carried none.
     */
    public @NotNull FeeQuote getFees() {
        return this.fees;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static @NotNull HandlerList getHandlerList() {
        return HANDLERS;
    }
}
