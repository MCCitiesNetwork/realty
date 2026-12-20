package io.github.md5sha256.realty.api.event;

import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Called after the title of a region has been transferred to a new holder.
 */
public class TitleTransferredEvent extends RealtyRegionEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Party newTitleHolder;
    private final Party previousTitleHolder;

    /**
     * Creates the event for title holders who are players, or for none.
     */
    public TitleTransferredEvent(@NotNull WorldGuardRegion region,
                                 @Nullable UUID newTitleHolderId,
                                 @Nullable UUID previousTitleHolderId) {
        this(region, newTitleHolderId == null ? null : Party.personal(newTitleHolderId),
                previousTitleHolderId == null ? null : Party.personal(previousTitleHolderId));
    }

    public TitleTransferredEvent(@NotNull WorldGuardRegion region,
                                 @Nullable Party newTitleHolder,
                                 @Nullable Party previousTitleHolder) {
        super(region);
        this.newTitleHolder = newTitleHolder;
        this.previousTitleHolder = previousTitleHolder;
    }

    /**
     * The new title holder, or {@code null} if the title was cleared.
     */
    public @Nullable Party getNewTitleHolder() {
        return this.newTitleHolder;
    }

    /**
     * The previous title holder, or {@code null} if there was none.
     */
    public @Nullable Party getPreviousTitleHolder() {
        return this.previousTitleHolder;
    }

    /**
     * The new title holder, or {@code null} if the title was cleared.
     *
     * @deprecated use {@link #getNewTitleHolder()}; {@code null} when the title holder is not a player.
     * Removed in 3.0.0.
     */
    @Deprecated(forRemoval = true)
    public @Nullable UUID getNewTitleHolderId() {
        return Party.playerUuidOf(this.newTitleHolder).orElse(null);
    }

    /**
     * The previous title holder, or {@code null} if there was none.
     *
     * @deprecated use {@link #getPreviousTitleHolder()}; {@code null} when the title holder is not a player.
     * Removed in 3.0.0.
     */
    @Deprecated(forRemoval = true)
    public @Nullable UUID getPreviousTitleHolderId() {
        return Party.playerUuidOf(this.previousTitleHolder).orElse(null);
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static @NotNull HandlerList getHandlerList() {
        return HANDLERS;
    }
}
