package io.github.md5sha256.realty.access;

import com.sk89q.worldguard.domains.DefaultDomain;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.RealtyBackend.PlotAccessState;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.function.BiFunction;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Keeps WorldGuard in step with Treasury and Business, which announce no change of membership: the
 * owners of a plot held by an account or group, and the members let in by a plot's access entries.
 */
public final class PlotAccessSync {

    /**
     * @param checked  how many plots were compared with WorldGuard
     * @param changed  how many were changed
     * @param problems why anything could not be read or written, each reason once
     */
    public record SyncReport(int checked, int changed, @NotNull Set<String> problems) {
    }

    /** How many regions are changed at once, so that players' commands keep half of the database threads. */
    private static final int CHANGED_AT_ONCE = 2;

    /** What a region should have; an empty part could not be read, or is not Realty's to set. */
    private record Wanted(@NotNull Optional<TitleOwners.Owners.Known> owners,
                          @NotNull Optional<Set<UUID>> members, @NotNull Set<UUID> recorded) {

        boolean differsFrom(@NotNull ProtectedRegion region) {
            return ownersDiffer(region) || !memberChanges(region).isEmpty();
        }

        boolean ownersDiffer(@NotNull ProtectedRegion region) {
            DefaultDomain current = region.getOwners();
            return this.owners.isPresent() && !(current.getPlayers().isEmpty()
                    && current.getUniqueIds().equals(this.owners.get().players())
                    && current.getGroups().equals(this.owners.get().groups()));
        }

        @NotNull AccessChanges memberChanges(@NotNull ProtectedRegion region) {
            return this.members.map(wanted -> AccessChanges.members(wanted, region.getMembers().getUniqueIds(),
                    this.recorded)).orElseGet(() -> new AccessChanges(Set.of(), Set.of(), Set.of()));
        }
    }

    private record Plot(@NotNull String regionId, @NotNull UUID worldId, @NotNull Wanted wanted) {
    }

    /** One run's progress. Only the main thread writes to it. */
    private static final class Comparison {
        private final List<WorldGuardRegion> differing = new ArrayList<>();
        private int checked;
    }

    private final RealtyBackend backend;
    private final Supplier<CompletableFuture<Void>> closedFirms;
    private final Supplier<AccessSources> sources;
    private final BiFunction<UUID, String, @Nullable WorldGuardRegion> worldGuard;
    private final RegionQueue queue;
    private final Executor dbExecutor;
    private final Executor mainThreadExecutor;
    private final IntSupplier regionsPerTick;
    private final Logger logger;

    /** The run in progress, and the one that starts after it. Guarded by {@code this}. */
    private @Nullable CompletableFuture<SyncReport> running;
    private @Nullable CompletableFuture<SyncReport> next;
    /** What the last run reported, so that a lasting problem is logged once. Guarded by {@code this}. */
    private Set<String> lastProblems = Set.of();

    /**
     * @param closedFirms        passes on the plots of closed firms, before each run reads who holds what
     * @param sources            gives the reader for one run
     * @param worldGuard         finds a region by world and id on the main thread, or gives {@code null}
     * @param mainThreadExecutor runs each task on a later tick, so that one run is spread over several
     * @param regionsPerTick     how many regions to compare in one tick
     */
    public PlotAccessSync(@NotNull RealtyBackend backend, @NotNull Supplier<CompletableFuture<Void>> closedFirms,
                          @NotNull Supplier<AccessSources> sources,
                          @NotNull BiFunction<UUID, String, @Nullable WorldGuardRegion> worldGuard,
                          @NotNull RegionQueue queue, @NotNull Executor dbExecutor,
                          @NotNull Executor mainThreadExecutor, @NotNull IntSupplier regionsPerTick,
                          @NotNull Logger logger) {
        this.backend = backend;
        this.closedFirms = closedFirms;
        this.sources = sources;
        this.worldGuard = worldGuard;
        this.queue = queue;
        this.dbExecutor = dbExecutor;
        this.mainThreadExecutor = mainThreadExecutor;
        this.regionsPerTick = regionsPerTick;
        this.logger = logger;
    }

    /**
     * Syncs every plot that needs it. Only one run is active at a time: a request made during a run
     * starts one more after it, which every such caller shares, as the run may already have read what
     * the caller changed. Call it on any thread.
     */
    public @NotNull CompletableFuture<SyncReport> run() {
        CompletableFuture<SyncReport> started;
        synchronized (this) {
            if (this.running != null) {
                if (this.next == null) {
                    this.next = new CompletableFuture<>();
                }
                return this.next;
            }
            started = new CompletableFuture<>();
            this.running = started;
        }
        start(started);
        return started;
    }

    private void start(@NotNull CompletableFuture<SyncReport> run) {
        CompletableFuture<SyncReport> work;
        try {
            work = this.closedFirms.get().exceptionally(ex -> {
                this.logger.log(Level.WARNING, "Could not pass on the plots of closed firms; it will be tried again",
                        ex);
                return null;
            }).thenCompose(ignored -> syncAll());
        } catch (RuntimeException ex) {
            work = CompletableFuture.failedFuture(ex);
        }
        work.whenComplete((report, ex) -> {
            CompletableFuture<SyncReport> following;
            synchronized (this) {
                following = this.next;
                this.next = null;
                this.running = following;
            }
            if (ex != null) {
                run.completeExceptionally(ex);
            } else {
                logNewProblems(report.problems());
                run.complete(report);
            }
            if (following != null) {
                start(following);
            }
        });
    }

    private void logNewProblems(@NotNull Set<String> problems) {
        Set<String> fresh = new HashSet<>(problems);
        synchronized (this) {
            fresh.removeAll(this.lastProblems);
            this.lastProblems = problems;
        }
        fresh.forEach(problem -> this.logger.warning("Plot access: " + problem
                + ". Where people could not be read, nobody is added or removed."));
    }

    private @NotNull CompletableFuture<SyncReport> syncAll() {
        AccessSources read = this.sources.get();
        Comparison comparison = new Comparison();
        return CompletableFuture.supplyAsync(() -> this.backend.listSyncedPlots().stream()
                        .map(plot -> new Plot(plot.regionId(), plot.worldId(), wanted(plot.access(), read)))
                        .toList(), this.dbExecutor)
                .thenCompose(plots -> compare(plots, 0, comparison))
                .thenCompose(ignored -> syncEach(comparison, read));
    }

    /** Compares a tick's worth of plots from {@code from} on, then the rest on later ticks. */
    private @NotNull CompletableFuture<Void> compare(@NotNull List<Plot> plots, int from,
                                                     @NotNull Comparison comparison) {
        if (from >= plots.size()) {
            return CompletableFuture.completedFuture(null);
        }
        int to = Math.min(plots.size(), from + Math.max(1, this.regionsPerTick.getAsInt()));
        return CompletableFuture.runAsync(() -> {
            for (Plot plot : plots.subList(from, to)) {
                WorldGuardRegion region = this.worldGuard.apply(plot.worldId(), plot.regionId());
                if (region == null) {
                    continue;
                }
                comparison.checked++;
                if (plot.wanted().differsFrom(region.region())) {
                    comparison.differing.add(region);
                }
            }
        }, this.mainThreadExecutor).thenCompose(ignored -> compare(plots, to, comparison));
    }

    private @NotNull CompletableFuture<SyncReport> syncEach(@NotNull Comparison comparison,
                                                            @NotNull AccessSources read) {
        Set<String> failures = ConcurrentHashMap.newKeySet();
        List<WorldGuardRegion> differing = comparison.differing;
        CompletableFuture<Integer> syncing = CompletableFuture.completedFuture(0);
        for (int from = 0; from < differing.size(); from += CHANGED_AT_ONCE) {
            List<WorldGuardRegion> batch = differing.subList(from, Math.min(differing.size(), from + CHANGED_AT_ONCE));
            syncing = syncing.thenCompose(before -> syncBatch(batch, read, failures).thenApply(now -> before + now));
        }
        return syncing.thenApply(changed -> {
            Set<String> problems = new HashSet<>(read.problems());
            problems.addAll(failures);
            return new SyncReport(comparison.checked, changed, Set.copyOf(problems));
        });
    }

    /** Syncs the regions at once and gives how many changed. One that fails does not stop the others. */
    private @NotNull CompletableFuture<Integer> syncBatch(@NotNull List<WorldGuardRegion> regions,
                                                          @NotNull AccessSources read,
                                                          @NotNull Set<String> failures) {
        List<CompletableFuture<Boolean>> each = regions.stream()
                .map(region -> syncInTurn(region, read).exceptionally(ex -> {
                    String regionId = region.region().getId();
                    this.logger.log(Level.WARNING, "Could not sync the access of " + regionId, ex);
                    failures.add("Region " + regionId + " could not be synced: " + rootMessage(ex));
                    return false;
                }))
                .toList();
        return CompletableFuture.allOf(each.toArray(CompletableFuture[]::new))
                .thenApply(ignored -> (int) each.stream().filter(CompletableFuture::join).count());
    }

    private static @NotNull String rootMessage(@NotNull Throwable ex) {
        Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
        return String.valueOf(cause.getMessage());
    }

    /** Syncs one region now, as after its entries changed. Call it on any thread. */
    public @NotNull CompletableFuture<Void> region(@NotNull String regionId, @NotNull UUID worldId) {
        return CompletableFuture.supplyAsync(() -> Optional.ofNullable(this.worldGuard.apply(worldId, regionId)),
                        this.mainThreadExecutor)
                .thenCompose(region -> region.isEmpty() ? CompletableFuture.completedFuture(null)
                        : syncInTurn(region.get(), this.sources.get()).thenApply(ignored -> null));
    }

    /**
     * Brings one region into step in its turn, and gives whether anything changed. The titleholder
     * and entries are read again: a sale since the first read must not give the old owner's staff the
     * new owner's plot.
     */
    private @NotNull CompletableFuture<Boolean> syncInTurn(@NotNull WorldGuardRegion region,
                                                           @NotNull AccessSources read) {
        String regionId = region.region().getId();
        UUID worldId = region.world().getUID();
        return this.queue.inTurn(region, () -> false, current -> CompletableFuture
                .supplyAsync(() -> wanted(this.backend.plotAccess(regionId, worldId), read), this.dbExecutor)
                .thenCompose(wanted -> CompletableFuture
                        .supplyAsync(() -> wanted.memberChanges(current.region()), this.mainThreadExecutor)
                        // An addition is recorded before it is made and a removal is forgotten after it: after
                        // a crash in between, a record without a member is put right by the next run, while a
                        // member without a record could never be taken out.
                        .thenApplyAsync(changes -> {
                            if (!changes.add().isEmpty()) {
                                this.backend.recordAccessMembers(regionId, worldId, changes.add(), Set.of());
                            }
                            return changes;
                        }, this.dbExecutor)
                        .thenCompose(changes -> CompletableFuture
                                .supplyAsync(() -> apply(current.region(), wanted, changes), this.mainThreadExecutor)
                                .thenApplyAsync(changed -> {
                                    if (!changes.forget().isEmpty()) {
                                        this.backend.recordAccessMembers(regionId, worldId, Set.of(), changes.forget());
                                    }
                                    return changed;
                                }, this.dbExecutor))));
    }

    private static boolean apply(@NotNull ProtectedRegion region, @NotNull Wanted wanted,
                                 @NotNull AccessChanges changes) {
        boolean ownersDiffer = wanted.ownersDiffer(region);
        if (ownersDiffer) {
            TitleOwners.apply(region, wanted.owners().orElseThrow());
        }
        changes.add().forEach(region.getMembers()::addPlayer);
        changes.remove().forEach(region.getMembers()::removePlayer);
        return ownersDiffer || !changes.isEmpty();
    }

    /** Asks Treasury and Business, so it runs on the database executor. */
    private static @NotNull Wanted wanted(@NotNull PlotAccessState access, @NotNull AccessSources read) {
        // A player titleholder's owners are set when the title moves, and may be edited by hand.
        Optional<TitleOwners.Owners.Known> owners = switch (access.titleHolder()) {
            case null -> Optional.empty();
            case Party.Personal _ -> Optional.empty();
            case Party held -> read.owners(held) instanceof TitleOwners.Owners.Known known
                    ? Optional.of(known) : Optional.empty();
        };
        return new Wanted(owners, read.members(access.entries()), access.recorded());
    }
}
