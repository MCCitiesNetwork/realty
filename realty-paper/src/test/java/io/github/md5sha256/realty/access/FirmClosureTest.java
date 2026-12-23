package io.github.md5sha256.realty.access;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldguard.protection.regions.ProtectedCuboidRegion;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.RealtyBackend.RegionRef;
import io.github.md5sha256.realty.api.RealtyBackend.Succession;
import io.github.md5sha256.realty.api.WorldGuardRegion;
import io.github.md5sha256.realty.api.event.RealtyNotificationEvent;
import io.github.md5sha256.realty.localisation.MessageKeys;
import io.github.md5sha256.realty.localisation.PlainText;
import io.github.md5sha256.realty.localisation.ShippedMessages;
import io.github.md5sha256.realty.party.FirmStaff;
import io.paradaux.treasury.api.TreasuryApi;
import io.paradaux.treasury.model.economy.Account;
import io.paradaux.treasury.model.economy.AccountType;
import org.bukkit.World;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.InOrder;
import org.mockito.Mockito;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

class FirmClosureTest {

    private static final UUID WORLD_ID = UUID.randomUUID();
    private static final UUID BOSS = UUID.randomUUID();
    private static final UUID EMPLOYEE = UUID.randomUUID();
    private static final UUID NAMED = UUID.randomUUID();
    private static final Party.Account ACME = new Party.Account(5, AccountKind.BUSINESS);
    private static final Party.Personal PROPRIETOR = new Party.Personal(BOSS);
    private static final Succession TITLE = new Succession(true, false, false, false);

    private final RealtyBackend backend = Mockito.mock(RealtyBackend.class);
    private final TreasuryApi treasury = Mockito.mock(TreasuryApi.class);
    private final World world = Mockito.mock(World.class);
    private final Map<String, ProtectedRegion> regions = new HashMap<>();
    private final List<String> redrawn = new ArrayList<>();
    private final List<RealtyNotificationEvent> notices = new ArrayList<>();
    private final List<String> log = new ArrayList<>();
    private FirmStaff.Result staff = new FirmStaff.Result.NoFirm();
    private int inTurn;
    private int mostInTurn;
    private FirmClosure closure;

    @BeforeEach
    void setUp() {
        Mockito.when(world.getUID()).thenReturn(WORLD_ID);
        Mockito.when(backend.listBusinessAccountsInUse()).thenReturn(List.of(ACME));
        Mockito.when(backend.succeedParty(ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any(),
                ArgumentMatchers.any())).thenReturn(Succession.NOTHING);
        account(true);
        closure = closure(Runnable::run);
    }

    private FirmClosure closure(Executor dbExecutor) {
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                log.add(record.getLevel() + " " + record.getMessage());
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
                inTurn++;
                mostInTurn = Math.max(mostInTurn, inTurn);
                return operation.apply(region).whenComplete((ignored, ex) -> inTurn--);
            }
        };
        return new FirmClosure(backend, treasury, accountId -> staff,
                (worldId, regionId) -> regions.containsKey(regionId)
                        ? new WorldGuardRegion(regions.get(regionId), world) : null,
                queue, (regionId, worldId) -> {
                    redrawn.add(regionId);
                    return CompletableFuture.completedFuture(null);
                }, accountId -> "Acme Corporate Account", ShippedMessages.load(), notices::add, dbExecutor,
                Runnable::run, logger);
    }

    private void account(boolean archived) {
        Mockito.when(treasury.getAccountById(5)).thenReturn(Account.builder().accountId(5)
                .accountType(AccountType.BUSINESS).ownerUuid(BOSS).isArchived(archived).build());
    }

    /** A region the firm is named on, whose succession gives {@code passed}. */
    private ProtectedRegion plot(String id, Succession passed) {
        ProtectedRegion region = new ProtectedCuboidRegion(id, BlockVector3.ZERO, BlockVector3.ONE);
        region.getOwners().addPlayer(EMPLOYEE);
        region.getMembers().addPlayer(NAMED);
        regions.put(id, region);
        Mockito.when(backend.succeedParty(id, WORLD_ID, ACME, PROPRIETOR)).thenReturn(passed, Succession.NOTHING);
        Mockito.when(backend.regionsNaming(ACME))
                .thenReturn(regions.keySet().stream().sorted().map(name -> new RegionRef(name, WORLD_ID)).toList());
        return region;
    }

    private void nothingPasses() {
        closure.passOn().join();
        Mockito.verify(backend, Mockito.never()).succeedParty(ArgumentMatchers.any(), ArgumentMatchers.any(),
                ArgumentMatchers.any(), ArgumentMatchers.any());
        Mockito.verify(backend, Mockito.never()).succeedPartyElsewhere(ArgumentMatchers.any(), ArgumentMatchers.any());
    }

    // --- Whether a firm has closed ---

    @Test
    void archivedAccount_withNoFirm_hasClosed() {
        Assertions.assertEquals(Optional.of(BOSS), closure.successor(5));
    }

    @Test
    void openAccount_hasNot_evenWithNoFirm() {
        account(false);
        Assertions.assertEquals(Optional.empty(), closure.successor(5));
    }

    @Test
    void unknownAccount_hasNot() {
        Assertions.assertEquals(Optional.empty(), closure.successor(6));
    }

    @Test
    void archivedAccount_ofAnOpenFirm_hasNot_andIsWarnedOfOnce() {
        staff = new FirmStaff.Result.Staff(3, false, BOSS, Map.of(), "Acme");
        plot("plot", TITLE);

        nothingPasses();
        nothingPasses();

        Assertions.assertEquals(1, log.size(), log.toString());
        Assertions.assertTrue(log.getFirst().contains("account #5 is archived, but firm #3 is open"), log.toString());
    }

    @Test
    void disbandedFirm_stillLinked_waits() {
        staff = new FirmStaff.Result.Staff(3, true, BOSS, Map.of(), "Acme");
        plot("plot", TITLE);

        nothingPasses();

        Assertions.assertTrue(log.getFirst().contains("run the disband again"), log.toString());
    }

    @Test
    void whileBusinessCannotAnswer_nothingPasses() {
        staff = new FirmStaff.Result.Unavailable("stopped");
        plot("plot", TITLE);

        nothingPasses();

        Assertions.assertEquals(List.of(), log);
    }

    @Test
    void anAccountWithoutAnOwner_isWarnedOf() {
        Mockito.when(treasury.getAccountById(5)).thenReturn(Account.builder().accountId(5)
                .accountType(AccountType.BUSINESS).isArchived(true).build());

        nothingPasses();

        Assertions.assertEquals(1, log.size());
    }

    // --- Passing its plots on ---

    @Test
    void aTitle_givesTheProprietorAloneTheRegion_andKeepsPeopleAddedByName() {
        ProtectedRegion region = plot("plot", TITLE);

        closure.passOn().join();

        Assertions.assertEquals(Set.of(BOSS), region.getOwners().getUniqueIds());
        Assertions.assertEquals(Set.of(NAMED), region.getMembers().getUniqueIds());
        Assertions.assertEquals(List.of("plot"), redrawn);
    }

    @Test
    void aLease_keepsItsOwners() {
        ProtectedRegion region = plot("let", new Succession(false, true, false, false));

        closure.passOn().join();

        Assertions.assertEquals(Set.of(EMPLOYEE), region.getOwners().getUniqueIds(), "the tenant's");
        Assertions.assertEquals(List.of("let"), redrawn);
    }

    @Test
    void theProprietor_getsOneNotice_andTheLogListsThePlots() {
        plot("a", TITLE);
        plot("b", new Succession(false, true, false, false));
        plot("c", new Succession(false, false, false, true));

        closure.passOn().join();
        closure.passOn().join();

        Assertions.assertEquals(1, notices.size());
        RealtyNotificationEvent notice = notices.getFirst();
        Assertions.assertEquals(List.of(BOSS), notice.getTargets());
        Assertions.assertEquals(MessageKeys.NOTIFICATION_FIRM_CLOSED, notice.getMessageKey());
        String text = PlainText.plain(notice.getMessage());
        Assertions.assertTrue(text.contains("Acme Corporate Account has closed. Plots passed to you: 2."), text);
        Assertions.assertTrue(log.stream().anyMatch(line -> line.startsWith("INFO") && line.contains("a, b")),
                log.toString());
    }

    @Test
    void whatNoRegionHolds_passesAfterTheRegions_evenWithoutAny() {
        plot("plot", TITLE);
        closure.passOn().join();
        InOrder order = Mockito.inOrder(backend);
        order.verify(backend).succeedParty("plot", WORLD_ID, ACME, PROPRIETOR);
        order.verify(backend).succeedPartyElsewhere(ACME, PROPRIETOR);

        Mockito.when(backend.regionsNaming(ACME)).thenReturn(List.of());
        closure.passOn().join();

        Mockito.verify(backend, Mockito.times(2)).succeedPartyElsewhere(ACME, PROPRIETOR);
        Assertions.assertEquals(1, notices.size());
    }

    @Test
    void aFailureOnOneRegion_doesNotStopTheOthers() {
        plot("a", TITLE);
        plot("b", TITLE);
        Mockito.when(backend.succeedParty("a", WORLD_ID, ACME, PROPRIETOR))
                .thenThrow(new IllegalStateException("deadlock"));

        closure.passOn().join();

        Assertions.assertEquals(List.of("b"), redrawn);
        Assertions.assertTrue(log.stream().anyMatch(line -> line.startsWith("WARNING") && line.contains(" a")));
    }

    @Test
    void aRegionWorldGuardLacks_keepsItsTitleForNow() {
        plot("plot", TITLE);
        regions.remove("plot");

        closure.passOn().join();

        Mockito.verify(backend, Mockito.never()).succeedParty("plot", WORLD_ID, ACME, PROPRIETOR);
        Assertions.assertEquals(List.of(), log, "its world may only be unloaded");
    }

    /** Two successions at once can each touch a row the other has read, and the database then refuses one. */
    @Test
    void regionsPass_oneAtATime() {
        Deque<Runnable> pending = new ArrayDeque<>();
        closure = closure(pending::add);
        plot("a", TITLE);
        plot("b", TITLE);
        plot("c", TITLE);

        closure.passOn();
        while (!pending.isEmpty()) {
            pending.poll().run();
        }

        Assertions.assertEquals(List.of("a", "b", "c"), redrawn);
        Assertions.assertEquals(1, mostInTurn);
    }

    @Test
    void aRequestDuringARun_sharesIt() {
        Deque<Runnable> pending = new ArrayDeque<>();
        closure = closure(pending::add);

        CompletableFuture<Void> first = closure.passOn();
        CompletableFuture<Void> second = closure.passOn();
        while (!pending.isEmpty()) {
            pending.poll().run();
        }

        Assertions.assertTrue(first.isDone() && second.isDone());
        Mockito.verify(backend, Mockito.times(1)).listBusinessAccountsInUse();
    }

    @Test
    void aRunThatFails_letsTheNextOneStart() {
        Mockito.when(backend.listBusinessAccountsInUse()).thenThrow(new IllegalStateException("down"))
                .thenReturn(List.of(ACME));
        plot("plot", TITLE);

        Assertions.assertTrue(closure.passOn().isCompletedExceptionally());
        closure.passOn().join();

        Assertions.assertEquals(List.of("plot"), redrawn);
    }
}
