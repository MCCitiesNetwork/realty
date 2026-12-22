package io.github.md5sha256.realty.access;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldguard.protection.regions.ProtectedCuboidRegion;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.RealtyBackend.AddAccessResult;
import io.github.md5sha256.realty.api.RealtyBackend.PlotAccessState;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.github.md5sha256.realty.database.entity.PlotAccessEntity;
import io.github.md5sha256.realty.party.FirmStaff;
import org.bukkit.World;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.Supplier;

class PlotAccessEditorTest {

    private static final UUID WORLD_ID = UUID.randomUUID();
    private static final UUID BOSS = UUID.randomUUID();
    private static final UUID STEVE = UUID.randomUUID();
    private static final Party.Account ACME = new Party.Account(5, AccountKind.BUSINESS);
    private static final AccessTarget.Player STEVE_BY_NAME = new AccessTarget.Player(STEVE, "Steve");
    private static final AccessTarget.Entry ARCHITECTS = new AccessTarget.Entry(ACME, "Architect", "Acme");
    private static final PlotAccessEntity ENTRY =
            new PlotAccessEntity(1, 1, 5, AccountKind.BUSINESS, "Architect", null, LocalDateTime.now());

    private final RealtyBackend backend = Mockito.mock(RealtyBackend.class);
    private final PlotAccessSync sync = Mockito.mock(PlotAccessSync.class);
    private final ProtectedRegion plot = new ProtectedCuboidRegion("plot", BlockVector3.ZERO, BlockVector3.ONE);
    private FirmStaff.Result staff =
            new FirmStaff.Result.Staff(3, false, BOSS, Map.of(STEVE, "Architect"), "Acme");
    private FirmStaff.Result otherStaff = new FirmStaff.Result.Unavailable("stopped");
    private boolean mayAct = true;
    private WorldGuardRegion region;
    private PlotAccessEditor editor;

    @BeforeEach
    void setUp() {
        World world = Mockito.mock(World.class);
        Mockito.when(world.getUID()).thenReturn(WORLD_ID);
        region = new WorldGuardRegion(plot, world);
        Mockito.when(sync.region("plot", WORLD_ID)).thenReturn(CompletableFuture.completedFuture(null));
        stored(List.of(), Set.of());
        RegionQueue queue = new RegionQueue() {
            @Override
            public <T> @NotNull CompletableFuture<T> inTurn(@NotNull WorldGuardRegion region, @NotNull Supplier<T> gone,
                    @NotNull Function<WorldGuardRegion, CompletableFuture<T>> operation) {
                return operation.apply(region);
            }
        };
        editor = new PlotAccessEditor(backend, sync,
                () -> new AccessSources(new TitleOwners(null), accountId -> accountId == 5 ? staff : otherStaff), queue, Runnable::run, Runnable::run);
    }

    private void stored(List<PlotAccessEntity> entries, Set<UUID> recorded) {
        Mockito.when(backend.plotAccess("plot", WORLD_ID))
                .thenReturn(new PlotAccessState(Party.personal(BOSS), entries, recorded));
    }

    private PlotAccessEditor.AddResult add(AccessTarget target) {
        return editor.add(region, target, BOSS, current -> CompletableFuture.completedFuture(mayAct)).join();
    }

    private PlotAccessEditor.RemoveResult remove(AccessTarget target) {
        return editor.remove(region, target, current -> CompletableFuture.completedFuture(mayAct)).join();
    }

    private void neverRecords() {
        Mockito.verify(backend, Mockito.never()).recordAccessMembers(ArgumentMatchers.any(), ArgumentMatchers.any(),
                ArgumentMatchers.any(), ArgumentMatchers.any());
    }

    @Test
    void addingAPlayer_makesThemAMember_andASecondTimeSaysSo() {
        Assertions.assertEquals(new PlotAccessEditor.AddResult.Added(), add(STEVE_BY_NAME));
        Assertions.assertTrue(plot.getMembers().contains(STEVE));
        Assertions.assertEquals(new PlotAccessEditor.AddResult.AlreadyAdded(), add(STEVE_BY_NAME));
        neverRecords();
    }

    @Test
    void addingAPlayerAnEntryLetIn_forgetsTheRecord_soThatTheyStay() {
        plot.getMembers().addPlayer(STEVE);
        stored(List.of(ENTRY), Set.of(STEVE));

        Assertions.assertEquals(new PlotAccessEditor.AddResult.Added(), add(STEVE_BY_NAME));

        Mockito.verify(backend).recordAccessMembers("plot", WORLD_ID, Set.of(), Set.of(STEVE));
        Assertions.assertTrue(plot.getMembers().contains(STEVE));
    }

    @Test
    void removingAPlayer_takesThemOut_andOneWithoutAccessIsNotFound() {
        plot.getMembers().addPlayer(STEVE);

        Assertions.assertEquals(new PlotAccessEditor.RemoveResult.Removed(), remove(STEVE_BY_NAME));

        Assertions.assertFalse(plot.getMembers().contains(STEVE));
        Assertions.assertEquals(new PlotAccessEditor.RemoveResult.NotFound(), remove(STEVE_BY_NAME));
        neverRecords();
    }

    @Test
    void removingAPlayerAnEntryLetIn_isRefused() {
        plot.getMembers().addPlayer(STEVE);
        stored(List.of(ENTRY), Set.of(STEVE));

        Assertions.assertEquals(new PlotAccessEditor.RemoveResult.HeldThroughEntry(ENTRY), remove(STEVE_BY_NAME));

        Assertions.assertTrue(plot.getMembers().contains(STEVE));
        neverRecords();
    }

    @Test
    void removingAPlayerBothNamedAndInTheRole_leavesOnlyTheEntryLettingThemIn() {
        plot.getMembers().addPlayer(STEVE);
        stored(List.of(ENTRY), Set.of());

        Assertions.assertEquals(new PlotAccessEditor.RemoveResult.HeldThroughEntry(ENTRY), remove(STEVE_BY_NAME));

        Mockito.verify(backend).recordAccessMembers("plot", WORLD_ID, Set.of(STEVE), Set.of());
        Assertions.assertTrue(plot.getMembers().contains(STEVE));
    }

    @Test
    void whileBusinessCannotBeRead_aRecordedPlayerIsHeld_andOneAddedByNameIsRemoved() {
        staff = new FirmStaff.Result.Unavailable("stopped");
        plot.getMembers().addPlayer(STEVE);
        plot.getMembers().addPlayer(BOSS);
        stored(List.of(ENTRY), Set.of(STEVE));

        Assertions.assertEquals(new PlotAccessEditor.RemoveResult.HeldThroughEntry(ENTRY), remove(STEVE_BY_NAME));
        Assertions.assertEquals(new PlotAccessEditor.RemoveResult.Removed(),
                remove(new AccessTarget.Player(BOSS, "Boss")));
        Assertions.assertEquals(Set.of(STEVE), plot.getMembers().getUniqueIds());
    }

    @Test
    void removingAPlayerWhoLeftTheFirm_beforeTheNextSync_forgetsTheRecord() {
        staff = new FirmStaff.Result.Staff(3, false, BOSS, Map.of(), "Acme");
        plot.getMembers().addPlayer(STEVE);
        stored(List.of(ENTRY), Set.of(STEVE));

        Assertions.assertEquals(new PlotAccessEditor.RemoveResult.Removed(), remove(STEVE_BY_NAME));

        Mockito.verify(backend).recordAccessMembers("plot", WORLD_ID, Set.of(), Set.of(STEVE));
        Assertions.assertFalse(plot.getMembers().contains(STEVE));
    }

    @Test
    void aGroup_isFoundWhateverItsCase() {
        AccessTarget group = new AccessTarget.Group("Builders");

        Assertions.assertEquals(new PlotAccessEditor.AddResult.Added(), add(group));
        Assertions.assertEquals(Set.of("builders"), plot.getMembers().getGroups());
        Assertions.assertEquals(new PlotAccessEditor.AddResult.AlreadyAdded(), add(group));
        Assertions.assertEquals(new PlotAccessEditor.RemoveResult.Removed(), remove(group));
        Assertions.assertEquals(Set.of(), plot.getMembers().getGroups());
        Assertions.assertEquals(new PlotAccessEditor.RemoveResult.NotFound(), remove(group));
    }

    @Test
    void addingAnEntry_storesIt_thenSyncs() {
        Mockito.when(backend.addPlotAccess("plot", WORLD_ID, ACME, "Architect", BOSS))
                .thenReturn(AddAccessResult.ADDED);

        Assertions.assertEquals(new PlotAccessEditor.AddResult.Added(), add(ARCHITECTS));

        Mockito.verify(sync).region("plot", WORLD_ID);
    }

    @Test
    void anEntryThatIsNotAdded_syncsNothing() {
        Mockito.when(backend.addPlotAccess("plot", WORLD_ID, ACME, "Architect", BOSS))
                .thenReturn(AddAccessResult.ALREADY_ADDED, AddAccessResult.NOT_REGISTERED);

        Assertions.assertEquals(new PlotAccessEditor.AddResult.AlreadyAdded(), add(ARCHITECTS));
        Assertions.assertEquals(new PlotAccessEditor.AddResult.NotRegistered(), add(ARCHITECTS));

        Mockito.verifyNoInteractions(sync);
    }

    @Test
    void removingAnEntry_syncs_andOneThatIsNotThereIsNotFound() {
        Mockito.when(backend.removePlotAccess("plot", WORLD_ID, ACME, "Architect")).thenReturn(true, false);

        Assertions.assertEquals(new PlotAccessEditor.RemoveResult.Removed(), remove(ARCHITECTS));
        Assertions.assertEquals(new PlotAccessEditor.RemoveResult.NotFound(), remove(ARCHITECTS));

        Mockito.verify(sync, Mockito.times(1)).region("plot", WORLD_ID);
    }

    /** The plot was sold between the command's own check and its turn. */
    @Test
    void whoeverLostTheRightBeforeTheirTurn_changesNothing() {
        mayAct = false;
        plot.getMembers().addPlayer(BOSS);

        Assertions.assertEquals(new PlotAccessEditor.AddResult.NotAllowed(), add(STEVE_BY_NAME));
        Assertions.assertEquals(new PlotAccessEditor.AddResult.NotAllowed(), add(ARCHITECTS));
        Assertions.assertEquals(new PlotAccessEditor.RemoveResult.NotAllowed(),
                remove(new AccessTarget.Player(BOSS, "Boss")));
        Assertions.assertEquals(new PlotAccessEditor.RemoveResult.NotAllowed(), remove(ARCHITECTS));

        Assertions.assertEquals(Set.of(BOSS), plot.getMembers().getUniqueIds());
        Mockito.verifyNoInteractions(backend, sync);
    }

    @Test
    void aRemovedPlayersRecord_isForgottenOnlyOnceTheyAreOut() {
        staff = new FirmStaff.Result.Staff(3, false, BOSS, Map.of(), "Acme");
        plot.getMembers().addPlayer(STEVE);
        stored(List.of(ENTRY), Set.of(STEVE));
        Mockito.doAnswer(call -> {
            Assertions.assertFalse(plot.getMembers().contains(STEVE), "taken out first");
            return null;
        }).when(backend).recordAccessMembers("plot", WORLD_ID, Set.of(), Set.of(STEVE));

        Assertions.assertEquals(new PlotAccessEditor.RemoveResult.Removed(), remove(STEVE_BY_NAME));

        Mockito.verify(backend).recordAccessMembers("plot", WORLD_ID, Set.of(), Set.of(STEVE));
    }

    private static final PlotAccessEntity OTHER_ENTRY =
            new PlotAccessEntity(2, 1, 9, AccountKind.BUSINESS, "", null, LocalDateTime.now());

    /** Both entries are stored, and Steve and Anna came through one or the other. */
    private void besideAnotherEntry(UUID anna) {
        plot.getMembers().addPlayer(STEVE);
        plot.getMembers().addPlayer(anna);
        plot.getMembers().addPlayer(BOSS);
        stored(List.of(ENTRY, OTHER_ENTRY), Set.of(STEVE, anna));
        Mockito.when(backend.removePlotAccess("plot", WORLD_ID, ACME, "Architect")).thenReturn(true);
    }

    @Test
    void removingAnEntryBesideAnUnreadableOne_takesItsOwnPeopleOut() {
        UUID anna = UUID.randomUUID();
        besideAnotherEntry(anna);

        Assertions.assertEquals(new PlotAccessEditor.RemoveResult.Removed(), remove(ARCHITECTS));

        Assertions.assertEquals(Set.of(anna, BOSS), plot.getMembers().getUniqueIds(),
                "the other entry's people stay, and so does whoever was added by name");
        Mockito.verify(backend).recordAccessMembers("plot", WORLD_ID, Set.of(), Set.of(STEVE));
    }

    @Test
    void removingAnEntryBesideAReadableOne_leavesThePeopleToTheSync() {
        otherStaff = new FirmStaff.Result.Staff(4, false, BOSS, Map.of(STEVE, "Cook"), "Bistro");
        besideAnotherEntry(UUID.randomUUID());

        Assertions.assertEquals(new PlotAccessEditor.RemoveResult.Removed(), remove(ARCHITECTS));

        Assertions.assertTrue(plot.getMembers().contains(STEVE));
        Mockito.verify(sync).region("plot", WORLD_ID);
        neverRecords();
    }

    @Test
    void removingAnEntryWhenNeitherCanBeRead_saysThatSomeMayStay() {
        staff = new FirmStaff.Result.Unavailable("stopped");
        UUID anna = UUID.randomUUID();
        besideAnotherEntry(anna);

        Assertions.assertEquals(new PlotAccessEditor.RemoveResult.RemovedUnconfirmed(), remove(ARCHITECTS));

        Assertions.assertEquals(Set.of(STEVE, anna, BOSS), plot.getMembers().getUniqueIds());
        Mockito.verify(sync).region("plot", WORLD_ID);
    }
}
