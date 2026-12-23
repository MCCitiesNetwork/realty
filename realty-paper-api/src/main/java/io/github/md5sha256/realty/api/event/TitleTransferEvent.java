package io.github.md5sha256.realty.api.event;

import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import org.bukkit.event.Cancellable;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Called before the title of a region is transferred to a new holder.
 */
public class TitleTransferEvent extends RealtyRegionEvent implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Party newTitleHolder;
    private boolean cancelled;

    /**
     * Creates the event for a title holder who is a player, or for none.
     */
    public TitleTransferEvent(@NotNull WorldGuardRegion region,
                              @Nullable UUID newTitleHolderId) {
        this(region, newTitleHolderId == null ? null : Party.personal(newTitleHolderId));
    }

    public TitleTransferEvent(@NotNull WorldGuardRegion region, @Nullable Party newTitleHolder) {
        super(region);
        this.newTitleHolder = newTitleHolder;
    }

    /**
     * The new title holder, or {@code null} if the title is being cleared.
     */
    public @Nullable Party getNewTitleHolder() {
        return this.newTitleHolder;
    }

    /**
     * The new title holder, or {@code null} if the title is being cleared.
     *
     * @deprecated use {@link #getNewTitleHolder()}; {@code null} when the title holder is not a player.
     * Removed in 3.0.0.
     */
    @Deprecated(forRemoval = true)
    public @Nullable UUID getNewTitleHolderId() {
        return Party.playerUuidOf(this.newTitleHolder).orElse(null);
    }

    @Override
    public boolean isCancelled() {
        return this.cancelled;
    }

    @Override
    public void setCancelled(boolean cancel) {
        this.cancelled = cancel;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static @NotNull HandlerList getHandlerList() {
        return HANDLERS;
    }
}
