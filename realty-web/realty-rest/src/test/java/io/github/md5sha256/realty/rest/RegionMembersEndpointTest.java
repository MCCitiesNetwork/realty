package io.github.md5sha256.realty.rest;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend.PlotAccessState;
import io.github.md5sha256.realty.database.entity.PlotAccessEntity;
import io.github.md5sha256.realty.database.entity.RealtyWorldEntity;
import io.github.md5sha256.realty.database.entity.RegionStateRow;
import io.github.md5sha256.realty.rest.module.ModuleClient;
import io.github.md5sha256.realty.rest.module.RegionMembers;
import io.javalin.testtools.JavalinTest;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

/** The members endpoint needs no login, so it must never give away who works for an account. */
class RegionMembersEndpointTest {

    private static final UUID WORLD_ID = UUID.fromString("8f4d0000-0000-0000-0000-000000000001");
    private static final UUID BOSS = UUID.fromString("aaaa0000-0000-0000-0000-0000000000a1");
    private static final UUID ARCHITECT = UUID.fromString("bbbb0000-0000-0000-0000-0000000000b2");
    private static final UUID FRIEND = UUID.fromString("cccc0000-0000-0000-0000-0000000000c3");
    private static final Map<UUID, String> NAMES = Map.of(BOSS, "Boss", ARCHITECT, "Architect", FRIEND, "Friend");

    private static final RegionMembers MEMBERS = new RegionMembers(
            new RegionMembers.Party(List.of(BOSS), List.of(), List.of("staff")),
            new RegionMembers.Party(List.of(ARCHITECT, FRIEND), List.of("legacyname"), List.of("helpers")));

    /** Every id the module was asked to name. */
    private final List<Object> asked = new CopyOnWriteArrayList<>();

    private static PlotAccessEntity entry(int accountId, AccountKind kind, String role) {
        return new PlotAccessEntity(1, 1, accountId, kind, role, BOSS, LocalDateTime.of(2026, 12, 20, 0, 0));
    }

    private ModuleClient module() {
        ModuleClient delegate = TestServers.regionQueryModule(NAMES, Map.of(), null, null, MEMBERS);
        return (ModuleClient) Proxy.newProxyInstance(ModuleClient.class.getClassLoader(),
                new Class<?>[]{ModuleClient.class}, (_, method, args) -> {
                    switch (method.getName()) {
                        case "names" -> this.asked.addAll((Collection<?>) args[0]);
                        case "accountNames" -> {
                            return Map.of(42, "Interior", 7, "Acme Corporate Account");
                        }
                        case "firmNames" -> {
                            return Map.of(7, "Acme", 8, "Acme Two");
                        }
                        default -> {
                        }
                    }
                    try {
                        return method.invoke(delegate, args);
                    } catch (InvocationTargetException ex) {
                        throw ex.getCause();
                    }
                });
    }

    private String body(PlotAccessState access) {
        return body(() -> access, false);
    }

    private String body(Supplier<PlotAccessState> access, boolean titleJustMoved) {
        String[] body = new String[1];
        JavalinTest.test(TestServers.withPlotAccess(access, titleJustMoved,
                List.of(new RegionStateRow(1, "plot_a", WORLD_ID, "FOR_SALE")),
                List.of(new RealtyWorldEntity(WORLD_ID, "world")), module()).javalin(), (server, client) ->
                body[0] = client.get("/v1/region/members?world=world&region=plot_a").body().string());
        return body[0];
    }

    @Test
    void accountsPlot_namesNoStaff() {
        String body = body(new PlotAccessState(Party.account(7, AccountKind.BUSINESS), List.of(), Set.of()));

        Assertions.assertFalse(body.contains(BOSS.toString()), body);
        Assertions.assertFalse(body.contains("Boss"), body);
        Assertions.assertTrue(body.startsWith(
                "{\"owners\":{\"players\":[],\"playerNames\":[],\"groups\":[\"staff\"]},"), body);
    }

    @Test
    void aPlayersOrAGroupsPlot_stillNamesItsOwners() {
        for (Party holder : Arrays.asList(Party.personal(BOSS), Party.group("staff", 42, AccountKind.GOVERNMENT), null)) {
            String body = body(new PlotAccessState(holder, List.of(), Set.of()));
            Assertions.assertTrue(body.contains("\"name\":\"Boss\""), body);
        }
    }

    @Test
    void playersAddedByName_areStillReturned() {
        String body = body(new PlotAccessState(Party.account(7, AccountKind.BUSINESS),
                List.of(entry(7, AccountKind.BUSINESS, "Architect")), Set.of(ARCHITECT)));

        Assertions.assertTrue(body.contains("\"members\":{\"players\":[{\"kind\":\"personal\",\"id\":\"" + FRIEND
                + "\",\"name\":\"Friend\"}],\"playerNames\":[\"legacyname\"],\"groups\":[\"helpers\"]}"), body);
        Assertions.assertFalse(body.contains(ARCHITECT.toString()), body);
    }

    @Test
    void whileATitleMovesFromAnAccountToAPlayer_nobodyIsNamed() {
        // The database already names the buyer; WorldGuard still has the firm's people.
        String body = body(new PlotAccessState(Party.personal(FRIEND), List.of(), Set.of()));

        for (UUID person : List.of(BOSS, ARCHITECT)) {
            Assertions.assertFalse(body.contains(person.toString()), body);
        }
        Assertions.assertEquals(List.of(), this.asked);
    }

    @Test
    void whenATitleHasJustPassedToOneOfTheFirmsOwnPeople_nobodyIsNamed() {
        // BOSS is a WorldGuard owner either way, so WorldGuard looks up to date though it may not be.
        PlotAccessState bosss = new PlotAccessState(Party.personal(BOSS), List.of(), Set.of());

        String body = body(() -> bosss, true);

        for (UUID person : NAMES.keySet()) {
            Assertions.assertFalse(body.contains(person.toString()), body);
        }
        Assertions.assertEquals(List.of(), this.asked);
    }

    @Test
    void whatIsHiddenBeforeOrAfterReadingWorldGuard_staysHidden() {
        PlotAccessState firms = new PlotAccessState(Party.account(7, AccountKind.BUSINESS), List.of(), Set.of(ARCHITECT));
        PlotAccessState nobodys = new PlotAccessState(null, List.of(), Set.of());
        for (List<PlotAccessState> reads : List.of(List.of(firms, nobodys), List.of(nobodys, firms))) {
            String body = body(new ArrayDeque<>(reads)::remove, false);
            Assertions.assertFalse(body.contains(BOSS.toString()), body);
            Assertions.assertFalse(body.contains(ARCHITECT.toString()), body);
            Assertions.assertTrue(body.contains(FRIEND.toString()), body);
        }
    }

    @Test
    void entries_areListedAsTyped() {
        String body = body(new PlotAccessState(null, List.of(
                entry(7, AccountKind.BUSINESS, "Architect"),
                entry(8, AccountKind.BUSINESS, "Lead Architect"),
                entry(8, AccountKind.BUSINESS, ""),
                entry(9, AccountKind.BUSINESS, "Architect"),
                entry(9, AccountKind.BUSINESS, ""),
                entry(42, AccountKind.GOVERNMENT, ""),
                entry(43, AccountKind.GOVERNMENT, "")), Set.of()));

        Assertions.assertTrue(body.endsWith("\"access\":[\"bus:Acme/Architect\",\"bus:\\\"Acme Two/Lead Architect\\\"\","
                + "\"bus:\\\"Acme Two\\\"\",\"bus:#9/Architect\",\"bus:#9\",\"gov:Interior\",\"gov:#43\"]}"), body);
    }

    @Test
    void staff_neverReachTheNameLookup() {
        body(new PlotAccessState(Party.account(7, AccountKind.BUSINESS), List.of(), Set.of(ARCHITECT)));

        Assertions.assertEquals(List.of(FRIEND), this.asked);
    }
}
