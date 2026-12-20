package io.github.md5sha256.realty.api.event;

import io.github.md5sha256.realty.api.FeeQuote;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Called after an accepted offer has been fully paid and ownership of the region
 * has transferred to the offerer.
 */
public class OfferPurchaseCompletedEvent extends RealtyRegionEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Party newTitleHolder;
    private final Party previousTitleHolder;
    private final double amount;
    private final FeeQuote fees;

    /**
     * Creates the event for a sale that carried no fees.
     */
    public OfferPurchaseCompletedEvent(@NotNull WorldGuardRegion region,
                                       @NotNull UUID offererId,
                                       @Nullable UUID previousTitleHolderId,
                                       double amount) {
        this(region, offererId, previousTitleHolderId, amount, FeeQuote.none(amount));
    }

    /**
     * Creates the event for a buyer and a previous title holder who are players.
     */
    public OfferPurchaseCompletedEvent(@NotNull WorldGuardRegion region,
                                       @NotNull UUID offererId,
                                       @Nullable UUID previousTitleHolderId,
                                       double amount,
                                       @NotNull FeeQuote fees) {
        this(region, Party.personal(offererId),
                previousTitleHolderId == null ? null : Party.personal(previousTitleHolderId), amount, fees);
    }

    public OfferPurchaseCompletedEvent(@NotNull WorldGuardRegion region,
                                       @NotNull Party newTitleHolder,
                                       @Nullable Party previousTitleHolder,
                                       double amount,
                                       @NotNull FeeQuote fees) {
        super(region);
        this.newTitleHolder = newTitleHolder;
        this.previousTitleHolder = previousTitleHolder;
        this.amount = amount;
        this.fees = fees;
    }

    /**
     * The party that made the offer and is now the new title holder.
     */
    public @NotNull Party getNewTitleHolder() {
        return this.newTitleHolder;
    }

    /**
     * The party that made the offer and is now the new title holder.
     *
     * @deprecated use {@link #getNewTitleHolder()}; {@code null} when the title holder is not a player.
     * Removed in 3.0.0.
     */
    @Deprecated(forRemoval = true)
    public @Nullable UUID getOffererId() {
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
     * The sale price: the winning bid or the accepted offer, without any fees. The buyer may have
     * paid it in several instalments, and buyer-paid fees on top.
     */
    public double getAmount() {
        return this.amount;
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
