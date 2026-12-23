package io.github.md5sha256.realty.api.event;

import io.github.md5sha256.realty.api.Party;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.UUID;

/**
 * Called after a fee of a completed sale has been paid to its recipient. A fee paid on a retry,
 * after an earlier attempt failed, is announced when it is finally paid.
 *
 * <p>This is not a {@link RealtyRegionEvent}: the region may have been deleted by the time the fee
 * is paid. Realty fires it synchronously on the server main thread.</p>
 */
public class FeePaidEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final String regionId;
    private final UUID worldId;
    private final String source;
    private final Party recipient;
    private final double amount;
    private final Party buyer;
    private final UUID placedBy;

    /**
     * Creates the event for a buyer who is a player acting for themselves.
     */
    public FeePaidEvent(@NotNull String regionId,
                        @Nullable UUID worldId,
                        @NotNull String source,
                        @NotNull Party recipient,
                        double amount,
                        @NotNull UUID buyerId) {
        this(regionId, worldId, source, recipient, amount, Party.personal(buyerId), buyerId);
    }

    public FeePaidEvent(@NotNull String regionId,
                        @Nullable UUID worldId,
                        @NotNull String source,
                        @NotNull Party recipient,
                        double amount,
                        @NotNull Party buyer,
                        @NotNull UUID placedBy) {
        this.regionId = regionId;
        this.worldId = worldId;
        this.source = source;
        this.recipient = recipient;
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
     * What the fee is for: a levy's name or the role of the player who set the fee.
     */
    public @NotNull String getSource() {
        return this.source;
    }

    /**
     * Who was paid the fee.
     */
    public @NotNull Party getRecipient() {
        return this.recipient;
    }

    /**
     * How much was paid.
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
