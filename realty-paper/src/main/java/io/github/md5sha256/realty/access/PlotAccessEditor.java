package io.github.md5sha256.realty.access;

import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.RealtyBackend.PlotAccessState;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.github.md5sha256.realty.database.entity.PlotAccessEntity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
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

        /** The actor lost the right to change who builds here while the change waited its turn. */
        record NotAllowed() implements AddResult {}
    }

    public sealed interface RemoveResult {
        record Removed() implements RemoveResult {}

        record NotFound() implements RemoveResult {}

        /**
         * The entry is gone, but its own people and those of another entry cannot be read, so some who
         * came through it may keep access until the next sync that can read them.
         */
        record RemovedUnconfirmed() implements RemoveResult {}

        /** As in {@link AddResult.NotAllowed}. */
        record NotAllowed() implements RemoveResult {}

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

    /**
     * @param addedBy who adds it, or {@code null} for the console
     * @param mayAct  whether the actor may, asked in the region's turn: the plot may have been sold since
     *                the command was allowed
     */
    public @NotNull CompletableFuture<AddResult> add(@NotNull WorldGuardRegion region, @NotNull AccessTarget target,
                                                     @Nullable UUID addedBy,
                                                     @NotNull Function<WorldGuardRegion, CompletableFuture<Boolean>> mayAct) {
        AddResult notAllowed = new AddResult.NotAllowed();
        return switch (target) {
            case AccessTarget.Player player ->
                    inTurn(region, mayAct, notAllowed, current -> addPlayer(current, player.id()));
            case AccessTarget.Group group -> inTurn(region, mayAct, notAllowed,
                    current -> onMainThread(() -> addGroup(current, group.name())));
            case AccessTarget.Entry entry -> inTurn(region, mayAct, notAllowed, current -> onDatabase(() ->
                    switch (this.backend.addPlotAccess(id(current), worldId(current), entry.account(), entry.role(),
                            addedBy)) {
                        case ADDED -> new AddResult.Added();
                        case ALREADY_ADDED -> new AddResult.AlreadyAdded();
                        case NOT_REGISTERED -> new AddResult.NotRegistered();
                    })).thenCompose(result -> syncIf(result instanceof AddResult.Added, region, result));
            case AccessTarget.Refused refused -> throw new IllegalArgumentException(refused.refusal().describe());
        };
    }

    /** @param mayAct as in {@link #add} */
    public @NotNull CompletableFuture<RemoveResult> remove(@NotNull WorldGuardRegion region,
                                                           @NotNull AccessTarget target,
                                                           @NotNull Function<WorldGuardRegion, CompletableFuture<Boolean>> mayAct) {
        RemoveResult notAllowed = new RemoveResult.NotAllowed();
        return switch (target) {
            case AccessTarget.Player player ->
                    inTurn(region, mayAct, notAllowed, current -> removePlayer(current, player.id()));
            case AccessTarget.Group group -> inTurn(region, mayAct, notAllowed,
                    current -> onMainThread(() -> removeGroup(current, group.name())));
            case AccessTarget.Entry entry -> inTurn(region, mayAct, notAllowed, current -> removeEntry(current, entry))
                    .thenCompose(result -> syncIf(result instanceof RemoveResult.Removed
                            || result instanceof RemoveResult.RemovedUnconfirmed, region, result));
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
                }
                return new Held(entry, recorded);
            }).thenCompose(held -> held.entry().isPresent()
                    ? CompletableFuture.completedFuture(new RemoveResult.HeldThroughEntry(held.entry().get()))
                    : takeOut(region, Set.of(player), held.recorded() ? Set.of(player) : Set.of())
                            .thenApply(ignored -> new RemoveResult.Removed()));
        });
    }

    /** @param entry the entry that lets a player in, if any */
    private record Held(@NotNull Optional<PlotAccessEntity> entry, boolean recorded) {}

    /**
     * Takes players out of WorldGuard, and only then deletes their records: after a crash in between, the
     * next sync finds the record and finishes, while a member without a record could never be taken out.
     */
    private @NotNull CompletableFuture<Void> takeOut(@NotNull WorldGuardRegion region, @NotNull Set<UUID> players,
                                                     @NotNull Set<UUID> recorded) {
        return CompletableFuture.runAsync(() -> players.forEach(region.region().getMembers()::removePlayer),
                        this.mainThreadExecutor)
                .thenRunAsync(() -> {
                    if (!recorded.isEmpty()) {
                        this.backend.recordAccessMembers(id(region), worldId(region), Set.of(), recorded);
                    }
                }, this.dbExecutor);
    }

    // --- Entries ---

    /** @param leaving recorded members to take out here, as the sync cannot */
    private record EntryRemoval(@NotNull RemoveResult result, @NotNull Set<UUID> leaving) {}

    private @NotNull CompletableFuture<RemoveResult> removeEntry(@NotNull WorldGuardRegion region,
                                                                 @NotNull AccessTarget.Entry entry) {
        return onDatabase(() -> {
            PlotAccessState before = state(region);
            return this.backend.removePlotAccess(id(region), worldId(region), entry.account(), entry.role())
                    ? removal(before, entry) : new EntryRemoval(new RemoveResult.NotFound(), Set.of());
        }).thenCompose(removal -> removal.leaving().isEmpty()
                ? CompletableFuture.completedFuture(removal.result())
                : takeOut(region, removal.leaving(), removal.leaving()).thenApply(ignored -> removal.result()));
    }

    /**
     * Who loses access with the entry. The sync works that out when it can read every other entry. When it
     * cannot, it changes nothing, so the entry's own people leave here, except those a readable entry lets
     * in. One whom the unreadable entry also lets in comes back with the next sync that can read it.
     */
    private @NotNull EntryRemoval removal(@NotNull PlotAccessState before, @NotNull AccessTarget.Entry removed) {
        AccessSources read = this.sources.get();
        List<PlotAccessEntity> mine = new ArrayList<>();
        List<PlotAccessEntity> others = new ArrayList<>();
        for (PlotAccessEntity entry : before.entries()) {
            boolean same = entry.accountId() == removed.account().accountId()
                    && entry.roleName().equalsIgnoreCase(removed.role());
            (same ? mine : others).add(entry);
        }
        if (read.members(others).isPresent()) {
            return new EntryRemoval(new RemoveResult.Removed(), Set.of());
        }
        Set<UUID> inDoubt = new HashSet<>(before.recorded());
        others.forEach(entry -> read.members(List.of(entry)).ifPresent(inDoubt::removeAll));
        Optional<Set<UUID>> people = read.members(mine);
        if (people.isEmpty()) {
            return new EntryRemoval(inDoubt.isEmpty() ? new RemoveResult.Removed()
                    : new RemoveResult.RemovedUnconfirmed(), Set.of());
        }
        inDoubt.retainAll(people.get());
        return new EntryRemoval(new RemoveResult.Removed(), Set.copyOf(inDoubt));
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
            @NotNull Function<WorldGuardRegion, CompletableFuture<Boolean>> mayAct, @NotNull T refused,
            @NotNull Function<WorldGuardRegion, CompletableFuture<T>> operation) {
        return this.queue.inTurn(region, () -> {
            throw new IllegalStateException("WorldGuard no longer has region " + id(region));
        }, current -> mayAct.apply(current).thenCompose(may -> may ? operation.apply(current)
                : CompletableFuture.completedFuture(refused)));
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
