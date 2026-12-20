package io.github.md5sha256.realty.api.event;

import io.github.md5sha256.realty.api.Party;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.UUID;

/**
 * Called after the seller of a completed sale has been paid their proceeds: the price less the
 * fees the seller pays. Proceeds paid on a retry, after an earlier attempt failed, are announced
 * when they are finally paid.
 *
 * <p>This is not a {@link RealtyRegionEvent}: the region may have been deleted by the time the
 * proceeds are paid. Realty fires it synchronously on the server main thread.</p>
 */
public class SaleProceedsPaidEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final String regionId;
    private final UUID worldId;
    private final Party seller;
    private final double price;
    private final double amount;
    private final Party buyer;
    private final UUID placedBy;

    /**
     * Creates the event for a buyer who is a player acting for themselves.
     */
    public SaleProceedsPaidEvent(@NotNull String regionId,
                                 @Nullable UUID worldId,
                                 @NotNull Party seller,
                                 double price,
                                 double amount,
                                 @NotNull UUID buyerId) {
        this(regionId, worldId, seller, price, amount, Party.personal(buyerId), buyerId);
    }

    public SaleProceedsPaidEvent(@NotNull String regionId,
                                 @Nullable UUID worldId,
                                 @NotNull Party seller,
                                 double price,
                                 double amount,
                                 @NotNull Party buyer,
                                 @NotNull UUID placedBy) {
        this.regionId = regionId;
        this.worldId = worldId;
        this.seller = seller;
        this.price = price;
        this.amount = amount;
        this.buyer = buyer;
        this.placedBy = placedBy;
    }

    /**
     * The WorldGuard id of the region sold.
     */
    public @NotNull String getRegionId() {
        return this.regionId;
    }

    /**
     * The world the region was in, or empty when it is not known.
     */
    public @NotNull Optional<UUID> getWorldId() {
        return Optional.ofNullable(this.worldId);
    }

    /**
     * Who was paid: the titleholder who sold, or the authority when nobody held the title.
     */
    public @NotNull Party getSeller() {
        return this.seller;
    }

    /**
     * The price the region sold for.
     */
    public double getPrice() {
        return this.price;
    }

    /**
     * How much the seller was paid: the price less the fees the seller pays.
     */
    public double getAmount() {
        return this.amount;
    }

    /**
     * The party that bought the region.
     */
    public @NotNull Party getBuyer() {
        return this.buyer;
    }

    /**
     * The party that bought the region.
     *
     * @deprecated use {@link #getBuyer()}; {@code null} when the buyer is not a player.
     * Removed in 3.0.0.
     */
    @Deprecated(forRemoval = true)
    public @Nullable UUID getBuyerId() {
        return Party.playerUuidOf(this.buyer).orElse(null);
    }

    /**
     * The player who bought the region for {@link #getBuyer()}.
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
