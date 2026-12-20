package io.github.md5sha256.realty.api.event;

import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Called after a player has withdrawn their pending offer on a region.
 */
public class OfferWithdrawnEvent extends RealtyRegionEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Party offerer;
    private final Party titleHolder;

    /**
     * Creates the event for an offerer and a title holder who are players.
     */
    public OfferWithdrawnEvent(@NotNull WorldGuardRegion region,
                               @NotNull UUID offererId,
                               @Nullable UUID titleHolderId) {
        this(region, Party.personal(offererId),
                titleHolderId == null ? null : Party.personal(titleHolderId));
    }

    public OfferWithdrawnEvent(@NotNull WorldGuardRegion region,
                               @NotNull Party offerer,
                               @Nullable Party titleHolder) {
        super(region);
        this.offerer = offerer;
        this.titleHolder = titleHolder;
    }

    /**
     * The party whose offer was withdrawn.
     */
    public @NotNull Party getOfferer() {
        return this.offerer;
    }

    /**
     * The party whose offer was withdrawn.
     *
     * @deprecated use {@link #getOfferer()}; {@code null} when the offerer is not a player.
     * Removed in 3.0.0.
     */
    @Deprecated(forRemoval = true)
    public @Nullable UUID getOffererId() {
        return Party.playerUuidOf(this.offerer).orElse(null);
    }

    /**
     * The current title holder, or {@code null} if the region was held only by an
     * authority.
     */
    public @Nullable Party getTitleHolder() {
        return this.titleHolder;
    }

    /**
     * The current title holder, or {@code null} if the region was held only by an
     * authority.
     *
     * @deprecated use {@link #getTitleHolder()}; {@code null} when the title holder is not a player.
     * Removed in 3.0.0.
     */
    @Deprecated(forRemoval = true)
    public @Nullable UUID getTitleHolderId() {
        return Party.playerUuidOf(this.titleHolder).orElse(null);
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static @NotNull HandlerList getHandlerList() {
        return HANDLERS;
    }
}
