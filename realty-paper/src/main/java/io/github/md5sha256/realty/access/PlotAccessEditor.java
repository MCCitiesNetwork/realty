package io.github.md5sha256.realty.access;

import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.RealtyBackend.PlotAccessState;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.github.md5sha256.realty.database.entity.PlotAccessEntity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Lets people build on a region, and stops them. A player or a permission group is a WorldGuard
 * member; an account's or a firm's people are a stored entry, which {@link PlotAccessSync} turns into
 * members. Each change waits its turn on the region.
 */
public final class PlotAccessEditor {

    public sealed interface AddResult {
        record Added() implements AddResult {}

        record AlreadyAdded() implements AddResult {}

        /** An entry is stored against the region, so it needs one that Realty has registered. */
        record NotRegistered() implements AddResult {}
    }

    public sealed interface RemoveResult {
        record Removed() implements RemoveResult {}

        record NotFound() implements RemoveResult {}

        /** The player is still let in by an entry, so removing them would last until the next sync. */
        record HeldThroughEntry(@NotNull PlotAccessEntity entry) implements RemoveResult {}
    }

    private final RealtyBackend backend;
    private final PlotAccessSync sync;
    private final Supplier<AccessSources> sources;
    private final RegionQueue queue;
    private final Executor dbExecutor;
    private final Executor mainThreadExecutor;

    public PlotAccessEditor(@NotNull RealtyBackend backend, @NotNull PlotAccessSync sync,
                            @NotNull Supplier<AccessSources> sources, @NotNull RegionQueue queue,
                            @NotNull Executor dbExecutor, @NotNull Executor mainThreadExecutor) {
        this.backend = backend;
        this.sync = sync;
        this.sources = sources;
        this.queue = queue;
        this.dbExecutor = dbExecutor;
        this.mainThreadExecutor = mainThreadExecutor;
    }

    /** @param addedBy who adds it, or {@code null} for the console */
    public @NotNull CompletableFuture<AddResult> add(@NotNull WorldGuardRegion region, @NotNull AccessTarget target,
                                                     @Nullable UUID addedBy) {
        return switch (target) {
            case AccessTarget.Player player -> inTurn(region, current -> addPlayer(current, player.id()));
            case AccessTarget.Group group -> inTurn(region, current -> onMainThread(() -> addGroup(current, group.name())));
            case AccessTarget.Entry entry -> this.<AddResult>inTurn(region, current -> onDatabase(() ->
                    switch (this.backend.addPlotAccess(id(current), worldId(current), entry.account(), entry.role(),
                            addedBy)) {
                        case ADDED -> new AddResult.Added();
                        case ALREADY_ADDED -> new AddResult.AlreadyAdded();
                        case NOT_REGISTERED -> new AddResult.NotRegistered();
                    })).thenCompose(result -> syncIf(result instanceof AddResult.Added, region, result));
            case AccessTarget.Refused refused -> throw new IllegalArgumentException(refused.refusal().describe());
        };
    }

    public @NotNull CompletableFuture<RemoveResult> remove(@NotNull WorldGuardRegion region,
                                                           @NotNull AccessTarget target) {
        return switch (target) {
            case AccessTarget.Player player -> inTurn(region, current -> removePlayer(current, player.id()));
            case AccessTarget.Group group ->
                    inTurn(region, current -> onMainThread(() -> removeGroup(current, group.name())));
            case AccessTarget.Entry entry -> this.<RemoveResult>inTurn(region, current -> onDatabase(() ->
                    this.backend.removePlotAccess(id(current), worldId(current), entry.account(), entry.role())
                            ? new RemoveResult.Removed() : new RemoveResult.NotFound()))
                    .thenCompose(result -> syncIf(result instanceof RemoveResult.Removed, region, result));
            case AccessTarget.Refused refused -> throw new IllegalArgumentException(refused.refusal().describe());
        };
    }

    // --- Players ---

    private @NotNull CompletableFuture<AddResult> addPlayer(@NotNull WorldGuardRegion region, @NotNull UUID player) {
        return onDatabase(() -> {
            // Forgotten, so that the player stays when the entry that let them in goes.
            boolean recorded = state(region).recorded().contains(player);
            if (recorded) {
                this.backend.recordAccessMembers(id(region), worldId(region), Set.of(), Set.of(player));
            }
            return recorded;
        }).thenApplyAsync(recorded -> {
            boolean member = region.region().getMembers().contains(player);
            region.region().getMembers().addPlayer(player);
            return member && !recorded ? new AddResult.AlreadyAdded() : new AddResult.Added();
        }, this.mainThreadExecutor);
    }

    private @NotNull CompletableFuture<RemoveResult> removePlayer(@NotNull WorldGuardRegion region,
                                                                  @NotNull UUID player) {
        return onMainThread(() -> region.region().getMembers().contains(player)).thenCompose(member -> {
            if (!member) {
                return CompletableFuture.completedFuture(new RemoveResult.NotFound());
            }
            return onDatabase(() -> {
                PlotAccessState state = state(region);
                boolean recorded = state.recorded().contains(player);
                Optional<PlotAccessEntity> entry = entryLettingIn(player, state.entries(), recorded);
                if (entry.isPresent() && !recorded) {
                    // Added by name as well. From now on only the entry lets them in, and losing it removes them.
                    this.backend.recordAccessMembers(id(region), worldId(region), Set.of(player), Set.of());
                } else if (entry.isEmpty() && recorded) {
                    this.backend.recordAccessMembers(id(region), worldId(region), Set.of(), Set.of(player));
                }
                return entry;
            }).thenApplyAsync(entry -> {
                if (entry.isPresent()) {
                    return new RemoveResult.HeldThroughEntry(entry.get());
                }
                region.region().getMembers().removePlayer(player);
                return new RemoveResult.Removed();
            }, this.mainThreadExecutor);
        });
    }

    /**
     * The entry that lets the player in. When none is known to, but the player is recorded as let in by
     * one, it is taken to be one whose people cannot be read now.
     */
    private @NotNull Optional<PlotAccessEntity> entryLettingIn(@NotNull UUID player,
                                                               @NotNull List<PlotAccessEntity> entries,
                                                               boolean recorded) {
        AccessSources read = this.sources.get();
        PlotAccessEntity unread = null;
        for (PlotAccessEntity entry : entries) {
            Optional<Set<UUID>> people = read.members(List.of(entry));
            if (people.isPresent() && people.get().contains(player)) {
                return Optional.of(entry);
            }
            if (people.isEmpty()) {
                unread = entry;
            }
        }
        return recorded ? Optional.ofNullable(unread) : Optional.empty();
    }

    // --- Permission groups, which WorldGuard keeps in lower case ---

    private static @NotNull AddResult addGroup(@NotNull WorldGuardRegion region, @NotNull String group) {
        if (hasGroup(region, group)) {
            return new AddResult.AlreadyAdded();
        }
        region.region().getMembers().addGroup(group);
        return new AddResult.Added();
    }

    private static @NotNull RemoveResult removeGroup(@NotNull WorldGuardRegion region, @NotNull String group) {
        if (!hasGroup(region, group)) {
            return new RemoveResult.NotFound();
        }
        region.region().getMembers().removeGroup(group);
        return new RemoveResult.Removed();
    }

    private static boolean hasGroup(@NotNull WorldGuardRegion region, @NotNull String group) {
        return region.region().getMembers().getGroups().contains(group.toLowerCase(Locale.ROOT));
    }

    // --- Shared ---

    private <T> @NotNull CompletableFuture<T> inTurn(@NotNull WorldGuardRegion region,
            @NotNull Function<WorldGuardRegion, CompletableFuture<T>> operation) {
        return this.queue.inTurn(region, () -> {
            throw new IllegalStateException("WorldGuard no longer has region " + id(region));
        }, operation);
    }

    /** After the turn, as the sync takes a turn of its own. */
    private <T> @NotNull CompletableFuture<T> syncIf(boolean changed, @NotNull WorldGuardRegion region,
                                                     @NotNull T result) {
        return changed ? this.sync.region(id(region), worldId(region)).thenApply(ignored -> result)
                : CompletableFuture.completedFuture(result);
    }

    private <T> @NotNull CompletableFuture<T> onDatabase(@NotNull Supplier<T> work) {
        return CompletableFuture.supplyAsync(work, this.dbExecutor);
    }

    private <T> @NotNull CompletableFuture<T> onMainThread(@NotNull Supplier<T> work) {
        return CompletableFuture.supplyAsync(work, this.mainThreadExecutor);
    }

    private @NotNull PlotAccessState state(@NotNull WorldGuardRegion region) {
        return this.backend.plotAccess(id(region), worldId(region));
    }

    private static @NotNull String id(@NotNull WorldGuardRegion region) {
        return region.region().getId();
    }

    private static @NotNull UUID worldId(@NotNull WorldGuardRegion region) {
        return region.world().getUID();
    }
}
