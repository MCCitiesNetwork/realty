package io.github.md5sha256.realty.access;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldguard.protection.regions.ProtectedCuboidRegion;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.RealtyBackend.PlotAccessState;
import io.github.md5sha256.realty.api.RealtyBackend.SyncedPlot;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.github.md5sha256.realty.database.entity.PlotAccessEntity;
import io.github.md5sha256.realty.economy.TestAccounts;
import io.github.md5sha256.realty.party.FirmStaff;
import io.paradaux.treasury.api.TreasuryApi;
import io.paradaux.treasury.model.economy.AccountMember;
import io.paradaux.treasury.model.economy.AccountType;
import org.bukkit.World;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.InOrder;
import org.mockito.Mockito;

import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

class PlotAccessSyncTest {

    private static final UUID WORLD_ID = UUID.randomUUID();
    private static final UUID BOSS = UUID.randomUUID();
    private static final UUID STEVE = UUID.randomUUID();
    private static final UUID ANNA = UUID.randomUUID();
    private static final Party ACME = Party.account(5, AccountKind.BUSINESS);

    private final RealtyBackend backend = Mockito.mock(RealtyBackend.class);
    private final TreasuryApi treasury = Mockito.mock(TreasuryApi.class);
    private final World world = Mockito.mock(World.class);
    private final Map<String, ProtectedRegion> regions = new HashMap<>();
    private final Map<String, PlotAccessState> stored = new HashMap<>();
    private final List<String> warnings = new ArrayList<>();
    private FirmStaff.Result staff = staff(Map.of(STEVE, "Architect"));
    /** Runs when a region's turn comes, before its operation. */
    private Runnable beforeTurn = () -> { };
    private Supplier<CompletableFuture<Void>> closedFirms = () -> CompletableFuture.completedFuture(null);
    private PlotAccessSync sync;

    @BeforeEach
    void setUp() {
        Mockito.when(world.getUID()).thenReturn(WORLD_ID);
        Mockito.when(backend.listSyncedPlots()).thenAnswer(call -> stored.entrySet().stream()
                .map(plot -> new SyncedPlot(plot.getKey(), WORLD_ID, plot.getValue())).toList());
        Mockito.when(backend.plotAccess(ArgumentMatchers.anyString(), ArgumentMatchers.eq(WORLD_ID)))
                .thenAnswer(call -> stored.get(call.<String>getArgument(0)));
        Mockito.when(treasury.getAccountById(5))
                .thenReturn(TestAccounts.account(5, AccountType.BUSINESS, "Acme Corporate Account"));
        accountMembers(BOSS);
        sync = sync(Runnable::run);
    }

    private PlotAccessSync sync(Executor dbExecutor) {
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                warnings.add(record.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        RegionQueue queue = new RegionQueue() {
            @Override
            public <T> @NotNull CompletableFuture<T> inTurn(@NotNull WorldGuardRegion region, @NotNull Supplier<T> gone,
                    @NotNull Function<WorldGuardRegion, CompletableFuture<T>> operation) {
                beforeTurn.run();
                return operation.apply(region);
            }
        };
        return new PlotAccessSync(backend, () -> closedFirms.get(), () -> new AccessSources(new TitleOwners(treasury), accountId -> staff),
                (worldId, regionId) -> regions.containsKey(regionId)
                        ? new WorldGuardRegion(regions.get(regionId), world) : null,
                queue, dbExecutor, Runnable::run, () -> 10, logger);
    }

    private void accountMembers(UUID... players) {
        List<AccountMember> members = new ArrayList<>();
        for (UUID player : players) {
            AccountMember member = Mockito.mock(AccountMember.class);
            Mockito.when(member.getMemberUuid()).thenReturn(player);
            members.add(member);
        }
        Mockito.when(treasury.getMembers(5)).thenReturn(members);
    }

    private static FirmStaff.Result staff(Map<UUID, String> roles) {
        return new FirmStaff.Result.Staff(3, false, BOSS, roles, "Acme");
    }

    private static PlotAccessEntity entry(String role) {
        return new PlotAccessEntity(1, 1, 5, AccountKind.BUSINESS, role, null, LocalDateTime.now());
    }

    private ProtectedRegion plot(String id, Party titleHolder, List<PlotAccessEntity> entries, Set<UUID> recorded) {
        ProtectedRegion region = new ProtectedCuboidRegion(id, BlockVector3.ZERO, BlockVector3.ONE);
        recorded.forEach(region.getMembers()::addPlayer);
        regions.put(id, region);
        stored.put(id, new PlotAccessState(titleHolder, entries, recorded));
        return region;
    }

    private PlotAccessSync.SyncReport run() {
        return sync.run().join();
    }

    @Test
    void nothingDiffers_writesNothing() {
        ProtectedRegion region = plot("plot", ACME, List.of(entry("")), Set.of(BOSS, STEVE));
        region.getOwners().addPlayer(BOSS);
        region.setDirty(false);

        Assertions.assertEquals(new PlotAccessSync.SyncReport(1, 0, Set.of()), run());

        Assertions.assertFalse(region.isDirty());
        Mockito.verify(backend, Mockito.never()).recordAccessMembers(ArgumentMatchers.any(), ArgumentMatchers.any(),
                ArgumentMatchers.any(), ArgumentMatchers.any());
    }

    @Test
    void aNewEmployee_isRecordedBeforeTheyAreLetIn() {
        ProtectedRegion region = plot("plot", Party.personal(ANNA), List.of(entry("")), Set.of());
        region.getMembers().addPlayer(BOSS);
        Mockito.doAnswer(call -> {
            Assertions.assertFalse(region.getMembers().contains(STEVE), "recorded first");
            return null;
        }).when(backend).recordAccessMembers("plot", WORLD_ID, Set.of(STEVE), Set.of());

        Assertions.assertEquals(1, run().changed());

        Assertions.assertEquals(Set.of(BOSS, STEVE), region.getMembers().getUniqueIds());
        Mockito.verify(backend).recordAccessMembers("plot", WORLD_ID, Set.of(STEVE), Set.of());
    }

    @Test
    void aFiredEmployee_losesAccess_andAPlayerAddedByNameKeepsIt() {
        ProtectedRegion region = plot("plot", Party.personal(ANNA), List.of(entry("Architect")), Set.of(STEVE));
        region.getMembers().addPlayer(ANNA);
        staff = staff(Map.of());

        run();

        Assertions.assertEquals(Set.of(ANNA), region.getMembers().getUniqueIds());
        Mockito.verify(backend).recordAccessMembers("plot", WORLD_ID, Set.of(), Set.of(STEVE));
    }

    @Test
    void aFiredEmployee_isForgottenOnlyOnceTheyAreOut() {
        ProtectedRegion region = plot("plot", Party.personal(ANNA), List.of(entry("Architect")), Set.of(STEVE));
        staff = staff(Map.of());
        Mockito.doAnswer(call -> {
            Assertions.assertFalse(region.getMembers().contains(STEVE), "taken out first");
            return null;
        }).when(backend).recordAccessMembers("plot", WORLD_ID, Set.of(), Set.of(STEVE));

        Assertions.assertEquals(new PlotAccessSync.SyncReport(1, 1, Set.of()), run());

        Mockito.verify(backend).recordAccessMembers("plot", WORLD_ID, Set.of(), Set.of(STEVE));
    }

    @Test
    void whenOneIsHiredAndAnotherFired_eachIsRecordedOnItsOwnSideOfTheChange() {
        ProtectedRegion region = plot("plot", Party.personal(BOSS), List.of(entry("Architect")), Set.of(STEVE));
        staff = staff(Map.of(ANNA, "Architect"));
        List<Set<UUID>> membersWhenRecording = new ArrayList<>();
        Mockito.doAnswer(call -> membersWhenRecording.add(Set.copyOf(region.getMembers().getUniqueIds())))
                .when(backend).recordAccessMembers(ArgumentMatchers.any(), ArgumentMatchers.any(),
                        ArgumentMatchers.any(), ArgumentMatchers.any());

        run();

        InOrder order = Mockito.inOrder(backend);
        order.verify(backend).recordAccessMembers("plot", WORLD_ID, Set.of(ANNA), Set.of());
        order.verify(backend).recordAccessMembers("plot", WORLD_ID, Set.of(), Set.of(STEVE));
        Assertions.assertEquals(List.of(Set.of(STEVE), Set.of(ANNA)), membersWhenRecording);
    }

    @Test
    void manyChangedPlots_leaveRoomForOtherDatabaseWork() {
        for (int i = 0; i < 9; i++) {
            plot("plot" + i, Party.personal(ANNA), List.of(entry("Architect")), Set.of());
        }
        Deque<Runnable> pending = new ArrayDeque<>();
        sync = sync(pending::add);

        CompletableFuture<PlotAccessSync.SyncReport> run = sync.run();
        int most = 0;
        while (!pending.isEmpty()) {
            most = Math.max(most, pending.size());
            pending.poll().run();
        }

        Assertions.assertEquals(9, run.join().changed());
        Assertions.assertEquals(2, most);
    }

    @Test
    void anAccountsOwners_areReplacedAsAWhole_andAPlayersAreLeft() {
        ProtectedRegion firms = plot("firms", ACME, List.of(), Set.of());
        firms.getOwners().addPlayer(ANNA);
        firms.getOwners().addPlayer("byname");
        ProtectedRegion players = plot("players", Party.personal(STEVE), List.of(entry("")), Set.of(BOSS, STEVE));
        players.getOwners().addPlayer(ANNA);

        run();

        Assertions.assertEquals(Set.of(BOSS), firms.getOwners().getUniqueIds());
        Assertions.assertEquals(Set.of(), firms.getOwners().getPlayers());
        Assertions.assertEquals(Set.of(ANNA), players.getOwners().getUniqueIds());
    }

    @Test
    void aGroupsPlot_isOwnedByTheGroup() {
        ProtectedRegion region = plot("plot", Party.group("builders", 5, AccountKind.BUSINESS), List.of(), Set.of());
        region.getOwners().addPlayer(ANNA);

        Assertions.assertEquals(1, run().changed());
        Assertions.assertEquals(Set.of("builders"), region.getOwners().getGroups());
        Assertions.assertEquals(Set.of(), region.getOwners().getUniqueIds());
        Assertions.assertEquals(0, run().changed(), "the second run finds nothing to do");
    }

    @Test
    void aSourceThatThrows_changesNeitherOwnersNorMembers() {
        ProtectedRegion region = plot("plot", ACME, List.of(entry("")), Set.of(STEVE));
        region.getOwners().addPlayer(ANNA);
        Mockito.when(treasury.getMembers(5)).thenThrow(new IllegalStateException("database down"));
        staff = new FirmStaff.Result.Unavailable("Business is off");

        PlotAccessSync.SyncReport report = run();

        Assertions.assertEquals(0, report.changed());
        Assertions.assertEquals(2, report.problems().size());
        Assertions.assertEquals(Set.of(ANNA), region.getOwners().getUniqueIds());
        Assertions.assertEquals(Set.of(STEVE), region.getMembers().getUniqueIds());
    }

    @Test
    void aProblem_isLoggedOnceUntilItIsGone() {
        plot("plot", Party.personal(ANNA), List.of(entry("")), Set.of(BOSS, STEVE));
        FirmStaff.Result working = staff;
        FirmStaff.Result broken = new FirmStaff.Result.Unavailable("Business is off");

        staff = broken;
        run();
        Assertions.assertEquals(Set.of("Business is off"), run().problems(), "the report always says it");
        Assertions.assertEquals(1, warnings.size());
        staff = working;
        run();
        staff = broken;
        run();
        Assertions.assertEquals(2, warnings.size());
    }

    @Test
    void aTitleSoldDuringARun_keepsItsNewOwnerAndNoneOfTheOldStaff() {
        ProtectedRegion region = plot("plot", ACME, List.of(entry("")), Set.of());
        beforeTurn = () -> {
            stored.put("plot", new PlotAccessState(Party.personal(ANNA), List.of(), Set.of()));
            region.getOwners().clear();
            region.getOwners().addPlayer(ANNA);
        };

        Assertions.assertEquals(0, run().changed());
        Assertions.assertEquals(Set.of(ANNA), region.getOwners().getUniqueIds());
        Assertions.assertEquals(Set.of(), region.getMembers().getUniqueIds());
    }

    @Test
    void aFailureOnOneRegion_doesNotStopTheOthers() {
        plot("bad", ACME, List.of(), Set.of());
        ProtectedRegion good = plot("good", ACME, List.of(), Set.of());
        Mockito.when(backend.plotAccess("bad", WORLD_ID)).thenThrow(new IllegalStateException("deadlock"));

        PlotAccessSync.SyncReport report = run();

        Assertions.assertEquals(1, report.changed());
        Assertions.assertEquals(1, report.problems().size());
        Assertions.assertEquals(Set.of(BOSS), good.getOwners().getUniqueIds());
    }

    @Test
    void aRegionWorldGuardLacks_isNotCounted() {
        stored.put("gone", new PlotAccessState(ACME, List.of(), Set.of()));

        Assertions.assertEquals(new PlotAccessSync.SyncReport(0, 0, Set.of()), run());
    }

    @Test
    void twoRequestsDuringARun_startOneMore() {
        Deque<Runnable> pending = new ArrayDeque<>();
        sync = sync(pending::add);
        plot("plot", Party.personal(ANNA), List.of(), Set.of());

        CompletableFuture<PlotAccessSync.SyncReport> first = sync.run();
        CompletableFuture<PlotAccessSync.SyncReport> second = sync.run();
        CompletableFuture<PlotAccessSync.SyncReport> third = sync.run();
        Assertions.assertSame(second, third);
        while (!pending.isEmpty()) {
            pending.poll().run();
        }

        Assertions.assertTrue(first.isDone() && second.isDone());
        Mockito.verify(backend, Mockito.times(2)).listSyncedPlots();
    }

    @Test
    void aRunThatFails_letsTheNextOneStart() {
        Mockito.when(backend.listSyncedPlots()).thenThrow(new IllegalStateException("down")).thenReturn(List.of());

        Assertions.assertTrue(sync.run().isCompletedExceptionally());
        Assertions.assertEquals(0, run().checked());
    }

    @Test
    void closedFirmsPassTheirPlotsOn_beforeTheRunReadsThem() {
        ProtectedRegion region = plot("plot", ACME, List.of(), Set.of());
        region.getOwners().addPlayer(ANNA);
        closedFirms = () -> {
            stored.put("plot", new PlotAccessState(Party.personal(ANNA), List.of(), Set.of()));
            return CompletableFuture.completedFuture(null);
        };

        Assertions.assertEquals(0, run().changed());

        Assertions.assertEquals(Set.of(ANNA), region.getOwners().getUniqueIds());
    }

    @Test
    void closedFirmsThatCannotBeRead_doNotStopTheSync() {
        ProtectedRegion region = plot("plot", ACME, List.of(), Set.of());
        closedFirms = () -> CompletableFuture.failedFuture(new IllegalStateException("down"));

        Assertions.assertEquals(1, run().changed());

        Assertions.assertEquals(Set.of(BOSS), region.getOwners().getUniqueIds());
        Assertions.assertEquals(1, warnings.size());
    }

    @Test
    void oneRegion_isSyncedWithoutAWholeRun() {
        ProtectedRegion region = plot("plot", Party.personal(ANNA), List.of(entry("Architect")), Set.of());

        sync.region("plot", WORLD_ID).join();

        Assertions.assertEquals(Set.of(STEVE), region.getMembers().getUniqueIds());
        Mockito.verify(backend, Mockito.never()).listSyncedPlots();
    }
}
