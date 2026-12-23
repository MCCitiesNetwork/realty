package io.github.md5sha256.realty.database;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.ActorContext;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.RealtyBackend.AddAccessResult;
import io.github.md5sha256.realty.database.entity.PlotAccessEntity;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Who may build on a plot: its entries, and the members Realty added because of one. */
class PlotAccessTest extends AbstractDatabaseTest {

    private static final UUID WORLD_ID = UUID.randomUUID();
    private static final String REGION = "plot";
    private static final UUID STEVE = UUID.randomUUID();
    private static final UUID ANNA = UUID.randomUUID();
    private static final Party.Account ACME = new Party.Account(42, AccountKind.BUSINESS);
    private static final Party.Account COUNCIL = new Party.Account(7, AccountKind.GOVERNMENT);

    private static void freehold(String region, Party titleHolder) {
        Assertions.assertTrue(logic.createFreehold(region, WORLD_ID, null, COUNCIL, titleHolder));
    }

    private static List<String> roles() {
        return logic.plotAccess(REGION, WORLD_ID).entries().stream().map(PlotAccessEntity::roleName).toList();
    }

    @Test
    void theSameEntryTwice_isAlreadyAdded() {
        freehold(REGION, Party.personal(STEVE));

        Assertions.assertEquals(AddAccessResult.ADDED, logic.addPlotAccess(REGION, WORLD_ID, ACME, "", STEVE));
        Assertions.assertEquals(AddAccessResult.ALREADY_ADDED, logic.addPlotAccess(REGION, WORLD_ID, ACME, "", ANNA));

        PlotAccessEntity entry = logic.plotAccess(REGION, WORLD_ID).entries().getFirst();
        Assertions.assertEquals(42, entry.accountId());
        Assertions.assertEquals(AccountKind.BUSINESS, entry.accountKind());
        Assertions.assertEquals(STEVE, entry.addedBy());
    }

    @Test
    void anUnregisteredRegion_takesNoEntry() {
        Assertions.assertEquals(AddAccessResult.NOT_REGISTERED, logic.addPlotAccess(REGION, WORLD_ID, ACME, "", null));
        RealtyBackend.PlotAccessState state = logic.plotAccess(REGION, WORLD_ID);
        Assertions.assertNull(state.titleHolder());
        Assertions.assertTrue(state.entries().isEmpty());
    }

    @Test
    void aFirmAndOneOfItsRoles_areSeparateEntries() {
        freehold(REGION, Party.personal(STEVE));
        logic.addPlotAccess(REGION, WORLD_ID, ACME, "", null);
        logic.addPlotAccess(REGION, WORLD_ID, ACME, "Architect", null);

        Assertions.assertEquals(List.of("", "Architect"), roles());
        Assertions.assertTrue(logic.removePlotAccess(REGION, WORLD_ID, ACME, ""));
        Assertions.assertEquals(List.of("Architect"), roles());
    }

    @Test
    void roleNames_matchWithoutRegardToCase() {
        freehold(REGION, Party.personal(STEVE));
        logic.addPlotAccess(REGION, WORLD_ID, ACME, "Architect", null);

        Assertions.assertEquals(AddAccessResult.ALREADY_ADDED,
                logic.addPlotAccess(REGION, WORLD_ID, ACME, "architect", null));
        Assertions.assertTrue(logic.removePlotAccess(REGION, WORLD_ID, ACME, "ARCHITECT"));
        Assertions.assertFalse(logic.removePlotAccess(REGION, WORLD_ID, ACME, "Architect"));
    }

    @Test
    void whatTheColumnsCannotHold_isRefusedRatherThanCut() {
        freehold(REGION, Party.personal(STEVE));
        Assertions.assertThrows(IllegalArgumentException.class, () -> logic.addPlotAccess(REGION, WORLD_ID,
                new Party.Account(9, AccountKind.SYSTEM), "", null));
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> logic.addPlotAccess(REGION, WORLD_ID, ACME, "x".repeat(65), null));
    }

    @Test
    void recordedMembers_areAddedAndForgotten() {
        freehold(REGION, Party.personal(STEVE));
        logic.recordAccessMembers(REGION, WORLD_ID, Set.of(STEVE, ANNA), Set.of());
        logic.recordAccessMembers(REGION, WORLD_ID, Set.of(STEVE), Set.of(ANNA));

        Assertions.assertEquals(Set.of(STEVE), logic.plotAccess(REGION, WORLD_ID).recorded());
    }

    @Test
    void clearing_removesEntriesAndRecords() {
        freehold(REGION, ACME);
        logic.addPlotAccess(REGION, WORLD_ID, ACME, "", null);
        logic.recordAccessMembers(REGION, WORLD_ID, Set.of(STEVE), Set.of());

        logic.clearPlotAccess(REGION, WORLD_ID);

        Assertions.assertEquals(new RealtyBackend.PlotAccessState(ACME, List.of(), Set.of()),
                logic.plotAccess(REGION, WORLD_ID));
    }

    private static boolean titleJustMoved() {
        return logic.titleMovedWithin(REGION, WORLD_ID, Duration.ofMinutes(1));
    }

    /** As if everything so far had happened two minutes ago. */
    private static void twoMinutesPass() throws SQLException {
        try (Connection connection = DriverManager.getConnection(CONTAINER.getJdbcUrl(), CONTAINER.getUsername(),
                CONTAINER.getPassword());
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("UPDATE FreeholdHistory SET eventTime = eventTime - INTERVAL 2 MINUTE");
        }
        Assertions.assertFalse(titleJustMoved());
    }

    @Test
    void aTitleHasJustMoved_howeverItMoved() throws SQLException {
        freehold(REGION, ACME);
        Assertions.assertFalse(titleJustMoved());

        logic.succeedParty(REGION, WORLD_ID, ACME, Party.personal(STEVE));
        Assertions.assertTrue(titleJustMoved());
        Assertions.assertFalse(logic.titleMovedWithin("elsewhere", WORLD_ID, Duration.ofMinutes(1)));
        twoMinutesPass();

        logic.setTitleHolder(REGION, WORLD_ID, ACME);
        Assertions.assertTrue(titleJustMoved());
        twoMinutesPass();

        logic.setTitleHolder(REGION, WORLD_ID, (Party) null);
        Assertions.assertTrue(titleJustMoved());
        twoMinutesPass();

        logic.setPrice(REGION, WORLD_ID, 100);
        Assertions.assertFalse(titleJustMoved(), "a new price moves no title");
        RealtyBackend.BuyResult.Success reserved = Assertions.assertInstanceOf(RealtyBackend.BuyResult.Success.class,
                logic.executeBuy(REGION, WORLD_ID, ActorContext.player(ANNA, false), false));
        Assertions.assertTrue(titleJustMoved(), "even before the buyer has paid");
        logic.rollbackBuy(REGION, WORLD_ID, Party.personal(ANNA), reserved);
        Assertions.assertFalse(titleJustMoved());
    }

    @Test
    void deletingARegion_deletesItsRows() throws SQLException {
        freehold(REGION, Party.personal(STEVE));
        logic.addPlotAccess(REGION, WORLD_ID, ACME, "", null);
        logic.recordAccessMembers(REGION, WORLD_ID, Set.of(STEVE), Set.of());

        Assertions.assertTrue(logic.deleteRegion(REGION, WORLD_ID) > 0);

        try (Connection connection = DriverManager.getConnection(CONTAINER.getJdbcUrl(), CONTAINER.getUsername(),
                CONTAINER.getPassword());
             Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("""
                     SELECT (SELECT COUNT(*) FROM PlotAccess) + (SELECT COUNT(*) FROM PlotAccessMember)
                     """)) {
            Assertions.assertTrue(rows.next());
            Assertions.assertEquals(0, rows.getInt(1));
        }
    }

    @Test
    void syncedPlots_areThoseAnAccountHoldsOrThatHaveAnEntryOrARecord() {
        freehold("players", Party.personal(STEVE));
        freehold("untitled", null);
        freehold("firms", ACME);
        logic.mapGroup("builders", ACME);
        freehold("groups", Party.group("builders", 42, AccountKind.BUSINESS));
        freehold("entry", Party.personal(STEVE));
        logic.addPlotAccess("entry", WORLD_ID, COUNCIL, "", null);
        freehold("record", Party.personal(ANNA));
        logic.recordAccessMembers("record", WORLD_ID, Set.of(STEVE), Set.of());
        Assertions.assertTrue(logic.createLeasehold("lease", WORLD_ID, 1, 3600, 1, Party.personal(STEVE)));
        logic.addPlotAccess("lease", WORLD_ID, ACME, "Architect", null);

        List<RealtyBackend.SyncedPlot> plots = logic.listSyncedPlots();

        Assertions.assertEquals(List.of("entry", "firms", "groups", "lease", "record"),
                plots.stream().map(RealtyBackend.SyncedPlot::regionId).sorted().toList());
        for (RealtyBackend.SyncedPlot plot : plots) {
            Assertions.assertEquals(WORLD_ID, plot.worldId());
            Assertions.assertEquals(logic.plotAccess(plot.regionId(), WORLD_ID), plot.access(), plot.regionId());
        }
    }
}
