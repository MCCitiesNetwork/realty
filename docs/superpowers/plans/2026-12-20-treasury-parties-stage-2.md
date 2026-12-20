# Treasury Parties, Stage 2: Implementation Plan

**Goal:** Let Treasury accounts and groups hold freehold titles, buy, bid, make offers and pay tax, and let a plot's manager choose which firm staff may build there.
**Spec:** `docs/superpowers/specs/2026-12-20-treasury-parties-stage-2-design.md`

## How this plan is built

One plan, six pull requests in a stack. Each branch starts from the one before it, and each builds and passes its tests alone.

| PR | Branch | Tasks | Delivers |
|---|---|---|---|
| 1 | `feat/parties-1-business` | 1–2 | Realty reads a firm's staff from Business |
| 2 | `feat/parties-2-schema` | 3–6 | V25; titleholders and buyers are parties; no change in behaviour |
| 3 | `feat/parties-3-title` | 7–12 | Who may manage, sell and spend; accounts and groups hold titles |
| 4 | `feat/parties-4-access` | 13–19 | Plot access, sync, closed firms, property tax |
| 5 | `feat/parties-5-buying` | 20–23 | `--as` on buy, offers and auctions |
| 6 | `feat/parties-6-display` | 24–28 | Notices, listings, REST, explorer, help, release notes |

**Release nothing until PR 6 is merged.** Between Task 10 and Task 26, the public members endpoint would publish a firm's staff.

### Conventions

- `paper/`, `paper-test/`, `backend/`, `backend-test/` and `api/` mean, in order, `realty-paper/src/main/java/io/github/md5sha256/realty/`, `realty-paper/src/test/java/io/github/md5sha256/realty/`, `realty-backend/src/main/java/io/github/md5sha256/realty/`, `realty-backend/src/test/java/io/github/md5sha256/realty/` and `realty-backend-api/src/main/java/io/github/md5sha256/realty/`.
- Each task is test-first: write the tests it lists, run its command and see the named failure, implement, see it pass, run `./gradlew build`, commit. `./gradlew build` needs Docker. Tasks 3–6 are the exception: see PR 2.
- A `--tests` run that matches nothing reports success. Check the count in `build/test-results`.
- Live tests also need Node and the economy jars. `LIVE <file>` below means:
  `./gradlew :realty-paper-e2e:plugwrightTestLocal -PtestFiles=<file> -PeconomyDir="$PWD/../hibernia-economy/release"`
- Treasury, Business and database calls run on `executorState.dbExec()`. WorldGuard is touched on the main thread only.
- Every player-facing line is a `MessageKeys` constant and a `messages.yml` entry. Names typed by players go in with `Placeholder.unparsed`.

### Already proven

Run on 2026-12-20 in a scratch worktree, with Paper build 273:

| Code | Result |
|---|---|
| Task 1, `BusinessFirmStaff` | 8 unit tests pass |
| Task 2, live | `firm-staff` 2 of 2, `party-names` 10 of 10, `harness` 3 of 3. Without the `paper-plugin.yml` entry both `firm-staff` tests fail with `NoClassDefFoundError` |
| Task 3, V25 and its test | 4 tests pass on MariaDB 11.7 through `MariaSchemaMigrator` |

Other code in this plan has not been compiled. Tasks 1–3, 7, 14, 15 and 19 carry test code; the other tasks list each test by name and what it must show, and the test is written first when the task is done.

---

# PR 1: Read firm staff from Business

## Task 1: `FirmStaff` and `BusinessFirmStaff`

**Files:** modify `realty-paper/build.gradle.kts`; create `paper/party/FirmStaff.java`, `paper/economy/BusinessFirmStaff.java`; test `paper-test/economy/BusinessFirmStaffTest.java`
**Interfaces:** `FirmStaff.forAccount(int) -> Result` (`Staff`, `NoFirm`, `Unavailable`), `FirmStaff.NONE`

- [ ] Add beside the two `treasury-api` lines:

```kotlin
compileOnly("io.paradaux:business-api:4.0.0-2026.12.129.1-g3a27728cd6a9")
testImplementation("io.paradaux:business-api:4.0.0-2026.12.129.1-g3a27728cd6a9")
```

- [ ] Write `FirmStaff`:

```java
package io.github.md5sha256.realty.party;

import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.UUID;

public interface FirmStaff {
    FirmStaff NONE = accountId -> new Result.Unavailable("the Business plugin is not installed");
    @NotNull Result forAccount(int accountId);          // does I/O: never on the main thread

    sealed interface Result {
        record Staff(int firmId, boolean disbanded, @NotNull UUID proprietor,
                     @NotNull Map<UUID, String> roles) implements Result {}
        record NoFirm() implements Result {}
        record Unavailable(@NotNull String reason) implements Result {}
    }
}
```

- [ ] Write the test:

```java
package io.github.md5sha256.realty.economy;

import io.github.md5sha256.realty.party.FirmStaff;
import io.paradaux.business.api.BusinessApi;
import io.paradaux.business.api.FirmApi;
import io.paradaux.business.api.StaffApi;
import io.paradaux.business.model.Firm;
import io.paradaux.business.model.FirmEmployee;
import org.bukkit.Server;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.ServicesManager;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@ExtendWith(MockitoExtension.class)
class BusinessFirmStaffTest {

    private static final int ACCOUNT = 7;
    private static final int FIRM = 3;
    private static final UUID PROPRIETOR = UUID.randomUUID();
    private static final UUID EMPLOYEE = UUID.randomUUID();

    @Mock
    private Server server;
    @Mock
    private PluginManager plugins;
    @Mock
    private ServicesManager services;
    @Mock
    private BusinessApi business;
    @Mock
    private FirmApi firms;
    @Mock
    private StaffApi staff;

    private FirmStaff firmStaff;

    @BeforeEach
    void setUp() {
        Mockito.lenient().when(server.getPluginManager()).thenReturn(plugins);
        Mockito.lenient().when(server.getServicesManager()).thenReturn(services);
        Mockito.lenient().when(plugins.isPluginEnabled("Business")).thenReturn(true);
        Mockito.lenient().when(services.load(BusinessApi.class)).thenReturn(business);
        Mockito.lenient().when(business.firms()).thenReturn(firms);
        Mockito.lenient().when(business.staff()).thenReturn(staff);
        firmStaff = new BusinessFirmStaff(server);
    }

    @Test
    void aFirmsAccount_givesItsProprietorAndEachEmployeesRole() {
        Mockito.when(firms.getFirmByAccountId(ACCOUNT)).thenReturn(firm(false));
        Mockito.when(staff.getEmployees(FIRM)).thenReturn(List.of(employee(true)));

        Assertions.assertEquals(
                new FirmStaff.Result.Staff(FIRM, false, PROPRIETOR, Map.of(EMPLOYEE, "Architect")),
                firmStaff.forAccount(ACCOUNT));
    }

    @Test
    void aFormerEmployee_isLeftOut() {
        Mockito.when(firms.getFirmByAccountId(ACCOUNT)).thenReturn(firm(false));
        Mockito.when(staff.getEmployees(FIRM)).thenReturn(List.of(employee(false)));

        Assertions.assertEquals(new FirmStaff.Result.Staff(FIRM, false, PROPRIETOR, Map.of()),
                firmStaff.forAccount(ACCOUNT));
    }

    @Test
    void aDisbandedFirmStillLinked_saysSoAndHasNoStaff() {
        Mockito.when(firms.getFirmByAccountId(ACCOUNT)).thenReturn(firm(true));

        Assertions.assertEquals(new FirmStaff.Result.Staff(FIRM, true, PROPRIETOR, Map.of()),
                firmStaff.forAccount(ACCOUNT));
        Mockito.verifyNoInteractions(staff);
    }

    @Test
    void anAccountNoFirmHas_isNoFirm() {
        Assertions.assertEquals(new FirmStaff.Result.NoFirm(), firmStaff.forAccount(ACCOUNT));
    }

    @Test
    void businessNotEnabled_isUnavailableAndNeverNamesItsApi() {
        Mockito.when(plugins.isPluginEnabled("Business")).thenReturn(false);

        Assertions.assertInstanceOf(FirmStaff.Result.Unavailable.class, firmStaff.forAccount(ACCOUNT));
        Mockito.verifyNoInteractions(services);
    }

    @Test
    void businessWithNoApiRegistered_isUnavailable() {
        Mockito.when(services.load(BusinessApi.class)).thenReturn(null);

        Assertions.assertInstanceOf(FirmStaff.Result.Unavailable.class, firmStaff.forAccount(ACCOUNT));
    }

    @Test
    void businessThatThrows_isUnavailableRatherThanNoFirm() {
        Mockito.when(firms.getFirmByAccountId(ACCOUNT)).thenThrow(new IllegalStateException("database down"));

        Assertions.assertInstanceOf(FirmStaff.Result.Unavailable.class, firmStaff.forAccount(ACCOUNT));
    }

    @Test
    void anOlderBusinessWithoutTheMethod_isUnavailable() {
        Mockito.when(firms.getFirmByAccountId(ACCOUNT)).thenThrow(new NoSuchMethodError("getFirmByAccountId"));

        Assertions.assertInstanceOf(FirmStaff.Result.Unavailable.class, firmStaff.forAccount(ACCOUNT));
    }

    private static Firm firm(boolean archived) {
        return new Firm(FIRM, "Acme", PROPRIETOR, null, null, ACCOUNT, archived, null, null);
    }

    private static FirmEmployee employee(boolean current) {
        return new FirmEmployee(FIRM, EMPLOYEE, "Architect", null, null, PROPRIETOR, null, current);
    }
}
```

- [ ] Run `./gradlew :realty-paper:test --tests "*BusinessFirmStaffTest"`. Expect FAIL: `BusinessFirmStaff` does not exist.
- [ ] Implement:

```java
package io.github.md5sha256.realty.economy;

import io.github.md5sha256.realty.party.FirmStaff;
import io.paradaux.business.api.BusinessApi;
import io.paradaux.business.model.Firm;
import io.paradaux.business.model.FirmEmployee;
import org.bukkit.Server;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Reads a firm's staff through the {@link BusinessApi} that the Business plugin registers. The
 * service is looked up on each use, because Business enables after Realty and can be reloaded.
 */
public final class BusinessFirmStaff implements FirmStaff {

    private final Server server;

    public BusinessFirmStaff(@NotNull Server server) {
        this.server = server;
    }

    @Override
    public @NotNull Result forAccount(int accountId) {
        // Checked before BusinessApi is named: the JVM remembers a class it failed to find, so
        // naming it while Business is absent would keep failing after Business enables.
        if (!this.server.getPluginManager().isPluginEnabled("Business")) {
            return new Result.Unavailable("the Business plugin is not enabled");
        }
        try {
            return read(accountId);
        } catch (RuntimeException | LinkageError ex) {
            return new Result.Unavailable("Business could not be asked: " + ex);
        }
    }

    private @NotNull Result read(int accountId) {
        BusinessApi business = this.server.getServicesManager().load(BusinessApi.class);
        if (business == null) {
            return new Result.Unavailable("Business has not registered its API");
        }
        Firm firm = business.firms().getFirmByAccountId(accountId);
        if (firm == null) {
            return new Result.NoFirm();
        }
        boolean disbanded = Boolean.TRUE.equals(firm.getArchived());
        Map<UUID, String> roles = new HashMap<>();
        if (!disbanded) {
            for (FirmEmployee employee : business.staff().getEmployees(firm.getFirmId())) {
                if (Boolean.TRUE.equals(employee.getCurrent())) {
                    roles.put(employee.getPlayerUuid(), employee.getRoleName());
                }
            }
        }
        return new Result.Staff(firm.getFirmId(), disbanded, firm.getProprietorUuid(), Map.copyOf(roles));
    }
}
```

- [ ] Run it again: 8 tests pass. Run `./gradlew build`.
- [ ] Commit `feat: read a firm's staff from the Business plugin`

## Task 2: Prove it on a live server

**Files:** modify `realty-paper-e2e/build.gradle.kts`, `realty-paper-e2e/src/main/java/io/github/md5sha256/realty/e2e/RealtyE2EPlugin.java`, `realty-paper/src/main/resources/paper-plugin.yml`, `CLAUDE.md`; create `realty-paper-e2e/src/test/e2e/tests/firm-staff.spec.ts`
**Interfaces:** `rte hire <firmId> <player> <actor>`, `rte firmstaff <accountId>`, read back with `rte await hire:<player>` and `rte await firmstaff:<accountId>`

- [ ] In the e2e build, add `compileOnly(project(":realty-paper"))`. The companion then creates Realty's own class, loaded by Realty's class loader, so the test shows what Realty can see.
- [ ] Add to the companion's `run` switch:

```java
case "hire" -> hire(Integer.parseInt(args[1]), UUID.fromString(args[2]), UUID.fromString(args[3]));
case "firmstaff" -> firmStaff(Integer.parseInt(args[1]));
```

- [ ] Add the methods beside `createFirm`:

```java
/** Hires through Business's API, by reflection as {@link #createFirm} does, and off the main thread. */
private @NotNull String hire(int firmId, @NotNull UUID player, @NotNull UUID actor) {
    return track("hire:" + player, CompletableFuture.supplyAsync(() -> {
        try {
            Class<?> apiType = getServer().getServicesManager().getKnownServices().stream()
                    .filter(type -> type.getName().equals("io.paradaux.business.api.BusinessApi"))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("Business is not installed"));
            Object api = getServer().getServicesManager().load(apiType);
            Method staff = apiType.getMethod("staff");
            staff.getReturnType().getMethod("hire", int.class, UUID.class, UUID.class)
                    .invoke(staff.invoke(api), firmId, player, actor);
            return "hired";
        } catch (InvocationTargetException ex) {
            return "failed: " + ex.getCause();
        } catch (ReflectiveOperationException ex) {
            return "failed: " + ex;
        }
    }));
}

/** What Realty's own class reads from Business for an account. Business does I/O here. */
private @NotNull String firmStaff(int accountId) {
    return track("firmstaff:" + accountId, CompletableFuture.supplyAsync(() ->
            new BusinessFirmStaff(getServer()).forAccount(accountId).toString()));
}
```

- [ ] Write `firm-staff.spec.ts`:

```ts
import { randomUUID } from 'node:crypto';
import { test, expect, waitUntil } from '@plugwright/runner';
import mysql from 'mysql2/promise';
import { realtyReady, rte, settled } from './support/realty.js';

/*
 * Whether Realty can use the Business plugin's API, although Business enables after it. Needs
 * Treasury and Business:
 *
 *     ./gradlew :realty-paper-e2e:plugwrightTestLocal -PtestFiles=firm-staff -PeconomyDir=<dir>
 */

const RUN = Date.now().toString(36).slice(-5);

async function firmOf(name: string): Promise<{ firmId: number; accountId: number }> {
    const db = await mysql.createConnection(
        { host: '127.0.0.1', port: 3317, user: 'root', password: 'root', database: 'treasury' });
    try {
        let row: any;
        await waitUntil(async () => {
            const [rows] = await db.query<any[]>(
                'SELECT firm_id, default_account_id FROM firm WHERE display_name = ?', [name]);
            row = rows[0];
            return row?.default_account_id != null;
        }, { timeout: 10000, interval: 250, message: `Business never stored the firm ${name}` });
        return { firmId: row.firm_id, accountId: row.default_account_id };
    } finally {
        await db.end();
    }
}

test('Realty reads a firm\'s proprietor and staff from Business', async ({ server, player }) => {
    await realtyReady(server);
    const owner = player.bot.player.uuid;
    const employee = randomUUID();
    const name = `Staff${RUN}`;
    await rte(server, `firm ${owner} ${name}`);
    expect(await settled(server, `firm:${owner}`)).toBe('created');
    const { firmId, accountId } = await firmOf(name);
    await rte(server, `hire ${firmId} ${employee} ${owner}`);
    expect(await settled(server, `hire:${employee}`)).toBe('hired');

    await rte(server, `firmstaff ${accountId}`);
    const read = await settled(server, `firmstaff:${accountId}`);
    console.log(`firmstaff: ${read}`);
    // The map's order is not fixed, so the parts are looked for one by one.
    expect(read).toContain(`Staff[firmId=${firmId}, disbanded=false, proprietor=${owner}, `);
    expect(read).toContain(`${owner}=Proprietor`);
    expect(read).toContain(`${employee}=Employee`);
});

test('an account no firm has is not mistaken for a failure', async ({ server }) => {
    await realtyReady(server);
    await rte(server, 'firmstaff 999999');
    expect(await settled(server, 'firmstaff:999999')).toBe('NoFirm[]');
});
```

- [ ] Run `LIVE firm-staff`. Expect FAIL: `Unavailable[...]` naming `NoClassDefFoundError`.
- [ ] Add to `paper-plugin.yml`, after `Treasury`:

```yaml
    # Business soft-depends on Realty and enables after it, so BEFORE here would be a cycle.
    # OMIT joins its classpath without ordering the two.
    Business:
      load: OMIT
      join-classpath: true
      required: false
```

- [ ] Run `LIVE firm-staff` (2 pass) and `LIVE party-names` (10 pass). Delete the economy jars from `realty-paper-e2e/src/test/e2e/generated/local/run/plugins`, then run `harness` without `-PeconomyDir` (3 pass): Realty still starts without Business.
- [ ] In `CLAUDE.md`, "Key Integrations", add: "**Business** — a firm's staff, read through `FirmStaff`. Business enables after Realty, so its API is looked up on each use and never named before `isPluginEnabled("Business")`: the JVM remembers a class it failed to find."
- [ ] Run `./gradlew build`. Commit `test: prove Realty can read Business's API on a live server`

---

# PR 2: Titleholders and buyers become parties

Nothing a player sees changes. **Tasks 3–6 are one commit.** The types change in `realty-backend-api`, so nothing above it compiles until Task 6. Tasks 3–5 run only the `realty-backend` tests named in them; Task 6 is the first that runs `./gradlew build`.

## Task 3: Migration V25

**Files:** create `realty-backend/src/main/resources/sql/migrations/V25__titleholder_and_buyer_parties.sql`; modify `backend/database/maria/MariaSchemaMigrator.java` (after step 24), `realty-web/realty-rest/src/main/java/io/github/md5sha256/realty/rest/SchemaVersionCheck.java` (`EXPECTED_VERSION = 25`), `backend-test/database/AbstractDatabaseTest.java` (truncate `PlotAccess` and `PlotAccessMember`); test `backend-test/database/TitleholderPartiesMigrationTest.java`

- [ ] Write the test:

```java
package io.github.md5sha256.realty.database;

import io.github.md5sha256.realty.database.maria.MariaSchemaMigrator;
import io.github.md5sha256.realty.database.migration.MigrationStep;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

/**
 * Migration 25 replaces the titleholder's and buyers' UUID columns with party ids. A database
 * stopped at version 24 is seeded with the old shape, then migrated, as in
 * {@link PartiesMigrationTest}. Players are {@code ...01} to {@code ...09}; player 1 already has
 * party 1, and party 2 is an account.
 */
class TitleholderPartiesMigrationTest extends AbstractDatabaseTest {

    private static final String DATABASE = "titleholder_parties_migration";
    private static final String ROOT_PASSWORD = "rootpass";
    private static final String PLAYER = "00000000-0000-0000-0000-00000000000";

    private static String freshUrl;

    @BeforeAll
    static void seedAndMigrate() throws Exception {
        String containerUrl = CONTAINER.getJdbcUrl();
        freshUrl = containerUrl.substring(0, containerUrl.lastIndexOf('/') + 1) + DATABASE;
        try (Connection root = DriverManager.getConnection(containerUrl, "root", ROOT_PASSWORD);
             Statement statement = root.createStatement()) {
            statement.execute("DROP DATABASE IF EXISTS " + DATABASE);
            statement.execute("CREATE DATABASE " + DATABASE);
        }
        List<MigrationStep> all = MariaSchemaMigrator.defaultMigrations();
        migrate(all.stream().filter(step -> step.version() <= 24).toList());
        try (Connection connection = DriverManager.getConnection(freshUrl + "?allowMultiQueries=true", "root", ROOT_PASSWORD);
             Statement statement = connection.createStatement()) {
            statement.execute("""
                    SET @w = '8f4d1c2e-0000-0000-0000-0000000000a1',
                        @p1 = '00000000-0000-0000-0000-000000000001', @p2 = '00000000-0000-0000-0000-000000000002',
                        @p3 = '00000000-0000-0000-0000-000000000003', @p9 = '00000000-0000-0000-0000-000000000009';
                    INSERT INTO Party (partyId, kind) VALUES (1, 'PERSONAL'), (2, 'ACCOUNT');
                    INSERT INTO PersonalParty (partyId, playerUuid) VALUES (1, @p1);
                    INSERT INTO AccountParty (partyId, accountId, accountKind) VALUES (2, 42, 'GOVERNMENT');
                    INSERT INTO RealtyRegion (realtyRegionId, worldGuardRegionId, worldId) VALUES (1, 'a', @w), (2, 'b', @w);
                    INSERT INTO FreeholdContract (realtyRegionId, authorityPartyId, titleHolderId, price)
                    VALUES (1, 2, @p1, 5), (2, 2, NULL, 5);
                    INSERT INTO FreeholdContractAuction (freeholdContractAuctionId, realtyRegionId, auctioneerId, startDate,
                                                         biddingDurationSeconds, paymentDurationSeconds, minBid, minStep)
                    VALUES (1, 1, @p1, NOW(), 60, 60, 1, 1);
                    INSERT INTO FreeholdContractBid (bidId, freeholdContractAuctionId, bidderId, bidPrice)
                    VALUES (1, 1, @p2, 5), (2, 1, @p3, 6);
                    INSERT INTO FreeholdContractBidPayment (bidId, freeholdContractAuctionId, realtyRegionId, bidderId,
                                                            bidPrice, paymentDeadline, currentPayment, totalDue)
                    VALUES (2, 1, 1, @p3, 6, NOW(), 2, 6);
                    INSERT INTO FreeholdContractOffer (offerId, realtyRegionId, offererId, offerPrice) VALUES (1, 2, @p2, 5);
                    INSERT INTO FreeholdContractOfferPayment (offerId, realtyRegionId, offererId, offerPrice, paymentDeadline,
                                                              currentPayment, totalDue, oldRules)
                    VALUES (1, 2, @p2, 5, NOW(), 1, 5, TRUE);
                    INSERT INTO PendingRefund (buyerId, amount, regionName, reason) VALUES (@p9, 3, 'x', 'bid-expired');
                    INSERT INTO SaleFee (saleKind, saleRef, realtyRegionId, regionName, worldId, buyerId, lineKind, source,
                                         recipientPartyId, side, percent, amount, status)
                    VALUES ('bid', 2, 1, 'a', @w, @p3, 'fee', 't', 2, 'BUYER', 1, 1, 'paying');
                    INSERT INTO FreeholdHistory (worldGuardRegionId, worldId, eventType, buyerId, authorityPartyId, price)
                    VALUES ('a', @w, 'BUY', NULL, 2, 5), ('a', @w, 'BUY', @p1, 2, 5);
                    """);
        }
        migrate(all.stream().filter(step -> step.version() <= 25).toList());
    }

    private static void migrate(List<MigrationStep> steps) throws Exception {
        MariaSchemaMigrator.migrate(freshUrl, "root", ROOT_PASSWORD, Path.of("sql/migrations"), steps,
                Logger.getLogger("test"));
    }

    /** The last digit of the player behind each row's party, {@code -} for none, in id order. */
    private static List<String> players(String sql) throws SQLException {
        List<String> found = new ArrayList<>();
        try (Connection connection = DriverManager.getConnection(freshUrl, "root", ROOT_PASSWORD);
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery(sql)) {
            while (rs.next()) {
                String uuid = rs.getString(1);
                found.add(uuid == null ? "-" : uuid.substring(PLAYER.length()));
            }
        }
        return found;
    }

    private static List<String> parties(String table, String column, String order) throws SQLException {
        return players("SELECT p.playerUuid FROM " + table + " t LEFT JOIN PersonalParty p ON p.partyId = t." + column
                + " ORDER BY t." + order);
    }

    @Test
    void everyRowKeepsItsPlayer_asAParty() throws SQLException {
        Assertions.assertEquals(List.of("1", "-"), parties("FreeholdContract", "titleHolderPartyId", "freeholdContractId"));
        Assertions.assertEquals(List.of("-", "1"), parties("FreeholdHistory", "buyerPartyId", "historyId"));
        Assertions.assertEquals(List.of("2", "3"), parties("FreeholdContractBid", "bidderPartyId", "bidId"));
        Assertions.assertEquals(List.of("3"), parties("FreeholdContractBidPayment", "bidderPartyId", "bidId"));
        Assertions.assertEquals(List.of("2"), parties("FreeholdContractOffer", "offererPartyId", "offerId"));
        Assertions.assertEquals(List.of("2"), parties("FreeholdContractOfferPayment", "offererPartyId", "offerId"));
        Assertions.assertEquals(List.of("3"), parties("SaleFee", "buyerPartyId", "saleFeeId"));
        Assertions.assertEquals(List.of("9"), parties("PendingRefund", "buyerPartyId", "pendingRefundId"));
    }

    @Test
    void everyPurchaseRowKeepsWhoPlacedIt() throws SQLException {
        Assertions.assertEquals(List.of("2", "3"), players("SELECT placedBy FROM FreeholdContractBid ORDER BY bidId"));
        Assertions.assertEquals(List.of("3"), players("SELECT placedBy FROM FreeholdContractBidPayment"));
        Assertions.assertEquals(List.of("2"), players("SELECT placedBy FROM FreeholdContractOffer"));
        Assertions.assertEquals(List.of("2"), players("SELECT placedBy FROM FreeholdContractOfferPayment"));
        Assertions.assertEquals(List.of("3"), players("SELECT placedBy FROM SaleFee"));
        Assertions.assertEquals(List.of("9"), players("SELECT placedBy FROM PendingRefund"));
    }

    @Test
    void aPlayerWhoHadAParty_getsNoSecondOne() throws SQLException {
        Assertions.assertEquals(List.of("1", "2", "3", "9"),
                players("SELECT playerUuid FROM PersonalParty ORDER BY playerUuid"));
    }

    @Test
    void eachUniqueKeyStillRefusesADuplicate() {
        assertDuplicate("INSERT INTO FreeholdContractBid (freeholdContractAuctionId, bidderPartyId, placedBy, bidPrice) "
                + "SELECT freeholdContractAuctionId, bidderPartyId, placedBy, bidPrice FROM FreeholdContractBid");
        assertDuplicate("INSERT INTO FreeholdContractOffer (realtyRegionId, offererPartyId, placedBy, offerPrice) "
                + "SELECT realtyRegionId, offererPartyId, placedBy, 9 FROM FreeholdContractOffer");
    }

    private static void assertDuplicate(String sql) {
        SQLException refused = Assertions.assertThrows(SQLException.class, () -> {
            try (Connection connection = DriverManager.getConnection(freshUrl, "root", ROOT_PASSWORD);
                 Statement statement = connection.createStatement()) {
                statement.executeUpdate(sql);
            }
        });
        Assertions.assertEquals(1062, refused.getErrorCode(), refused.getMessage());
    }
}
```

- [ ] Run `./gradlew :realty-backend:test --tests "*TitleholderPartiesMigrationTest"`. Expect FAIL: `titleHolderPartyId` is an unknown column.
- [ ] Write the migration:

```sql
-- Titleholders and buyers become parties, so that an account or a group can hold a title and buy.
-- The player who typed the command is kept beside the buying party, as placedBy.
--
-- MariaDB commits each ALTER as it runs, so a failure part-way is recovered from a backup. Party
-- rows are created first, each new column is filled before the old one is dropped, and each new
-- unique key is made before its old one goes: the old key is what supports the foreign key on its
-- first column, and InnoDB refuses to drop the last index that does.

CREATE TEMPORARY TABLE NewPlayer (playerUuid UUID PRIMARY KEY);
INSERT INTO NewPlayer (playerUuid)
SELECT u FROM (
    SELECT titleHolderId AS u FROM FreeholdContract
    UNION SELECT buyerId FROM FreeholdHistory
    UNION SELECT bidderId FROM FreeholdContractBid
    UNION SELECT bidderId FROM FreeholdContractBidPayment
    UNION SELECT offererId FROM FreeholdContractOffer
    UNION SELECT offererId FROM FreeholdContractOfferPayment
    UNION SELECT buyerId FROM SaleFee
    UNION SELECT buyerId FROM PendingRefund
) AS players
WHERE u IS NOT NULL
AND NOT EXISTS (SELECT 1 FROM PersonalParty p WHERE p.playerUuid = u);

-- Numbered above every party there is, so that the base row and its kind row agree on an id.
CREATE TEMPORARY TABLE NewParty (partyId INT PRIMARY KEY, playerUuid UUID NOT NULL);
INSERT INTO NewParty (partyId, playerUuid)
SELECT (SELECT COALESCE(MAX(partyId), 0) FROM Party) + ROW_NUMBER() OVER (ORDER BY playerUuid), playerUuid
FROM NewPlayer;
INSERT INTO Party (partyId, kind) SELECT partyId, 'PERSONAL' FROM NewParty;
INSERT INTO PersonalParty (partyId, playerUuid) SELECT partyId, playerUuid FROM NewParty;
DROP TEMPORARY TABLE NewParty;
DROP TEMPORARY TABLE NewPlayer;

ALTER TABLE FreeholdContract ADD COLUMN titleHolderPartyId INT NULL;
UPDATE FreeholdContract t JOIN PersonalParty p ON p.playerUuid = t.titleHolderId
    SET t.titleHolderPartyId = p.partyId;
CREATE INDEX idx_freehold_contract_title_holder_party ON FreeholdContract (titleHolderPartyId);
ALTER TABLE FreeholdContract ADD CONSTRAINT fk_freehold_contract_title_holder
    FOREIGN KEY (titleHolderPartyId) REFERENCES Party (partyId);
DROP INDEX IF EXISTS idx_freehold_contract_title_holder ON FreeholdContract;
ALTER TABLE FreeholdContract DROP COLUMN titleHolderId;

ALTER TABLE FreeholdHistory ADD COLUMN buyerPartyId INT NULL;
UPDATE FreeholdHistory t JOIN PersonalParty p ON p.playerUuid = t.buyerId
    SET t.buyerPartyId = p.partyId;
CREATE INDEX idx_freehold_history_buyer_party ON FreeholdHistory (buyerPartyId);
ALTER TABLE FreeholdHistory ADD CONSTRAINT fk_freehold_history_buyer
    FOREIGN KEY (buyerPartyId) REFERENCES Party (partyId);
DROP INDEX IF EXISTS idx_freehold_history_buyer ON FreeholdHistory;
ALTER TABLE FreeholdHistory DROP COLUMN buyerId;

ALTER TABLE FreeholdContractBid ADD COLUMN bidderPartyId INT NULL, ADD COLUMN placedBy UUID NULL;
UPDATE FreeholdContractBid t JOIN PersonalParty p ON p.playerUuid = t.bidderId
    SET t.bidderPartyId = p.partyId, t.placedBy = t.bidderId;
ALTER TABLE FreeholdContractBid MODIFY bidderPartyId INT NOT NULL, MODIFY placedBy UUID NOT NULL;
ALTER TABLE FreeholdContractBid
    ADD CONSTRAINT unique_bid_party UNIQUE (freeholdContractAuctionId, bidderPartyId, bidPrice),
    ADD CONSTRAINT fk_bid_bidder FOREIGN KEY (bidderPartyId) REFERENCES Party (partyId);
ALTER TABLE FreeholdContractBid DROP INDEX unique_freehold_contract;
ALTER TABLE FreeholdContractBid DROP COLUMN bidderId;

ALTER TABLE FreeholdContractBidPayment ADD COLUMN bidderPartyId INT NULL, ADD COLUMN placedBy UUID NULL;
UPDATE FreeholdContractBidPayment t JOIN PersonalParty p ON p.playerUuid = t.bidderId
    SET t.bidderPartyId = p.partyId, t.placedBy = t.bidderId;
ALTER TABLE FreeholdContractBidPayment MODIFY bidderPartyId INT NOT NULL, MODIFY placedBy UUID NOT NULL;
ALTER TABLE FreeholdContractBidPayment
    ADD CONSTRAINT unique_bid_payment_party UNIQUE (freeholdContractAuctionId, bidderPartyId),
    ADD CONSTRAINT fk_bid_payment_bidder FOREIGN KEY (bidderPartyId) REFERENCES Party (partyId);
ALTER TABLE FreeholdContractBidPayment DROP INDEX unique_bid_payment;
ALTER TABLE FreeholdContractBidPayment DROP COLUMN bidderId;

ALTER TABLE FreeholdContractOffer ADD COLUMN offererPartyId INT NULL, ADD COLUMN placedBy UUID NULL;
UPDATE FreeholdContractOffer t JOIN PersonalParty p ON p.playerUuid = t.offererId
    SET t.offererPartyId = p.partyId, t.placedBy = t.offererId;
ALTER TABLE FreeholdContractOffer MODIFY offererPartyId INT NOT NULL, MODIFY placedBy UUID NOT NULL;
ALTER TABLE FreeholdContractOffer
    ADD CONSTRAINT unique_offer_party UNIQUE (realtyRegionId, offererPartyId),
    ADD CONSTRAINT fk_offer_offerer FOREIGN KEY (offererPartyId) REFERENCES Party (partyId);
ALTER TABLE FreeholdContractOffer DROP INDEX unique_offer;
DROP INDEX IF EXISTS idx_offer_offerer ON FreeholdContractOffer;
ALTER TABLE FreeholdContractOffer DROP COLUMN offererId;

ALTER TABLE FreeholdContractOfferPayment ADD COLUMN offererPartyId INT NULL, ADD COLUMN placedBy UUID NULL;
UPDATE FreeholdContractOfferPayment t JOIN PersonalParty p ON p.playerUuid = t.offererId
    SET t.offererPartyId = p.partyId, t.placedBy = t.offererId;
ALTER TABLE FreeholdContractOfferPayment MODIFY offererPartyId INT NOT NULL, MODIFY placedBy UUID NOT NULL;
ALTER TABLE FreeholdContractOfferPayment
    ADD CONSTRAINT unique_offer_payment_party UNIQUE (realtyRegionId, offererPartyId),
    ADD CONSTRAINT fk_offer_payment_offerer FOREIGN KEY (offererPartyId) REFERENCES Party (partyId);
ALTER TABLE FreeholdContractOfferPayment DROP INDEX unique_payment;
ALTER TABLE FreeholdContractOfferPayment DROP COLUMN offererId;

ALTER TABLE SaleFee ADD COLUMN buyerPartyId INT NULL, ADD COLUMN placedBy UUID NULL;
UPDATE SaleFee t JOIN PersonalParty p ON p.playerUuid = t.buyerId
    SET t.buyerPartyId = p.partyId, t.placedBy = t.buyerId;
ALTER TABLE SaleFee MODIFY buyerPartyId INT NOT NULL, MODIFY placedBy UUID NOT NULL;
ALTER TABLE SaleFee ADD CONSTRAINT fk_sale_fee_buyer FOREIGN KEY (buyerPartyId) REFERENCES Party (partyId);
ALTER TABLE SaleFee DROP COLUMN buyerId;

ALTER TABLE PendingRefund ADD COLUMN buyerPartyId INT NULL, ADD COLUMN placedBy UUID NULL;
UPDATE PendingRefund t JOIN PersonalParty p ON p.playerUuid = t.buyerId
    SET t.buyerPartyId = p.partyId, t.placedBy = t.buyerId;
ALTER TABLE PendingRefund MODIFY buyerPartyId INT NOT NULL, MODIFY placedBy UUID NOT NULL;
ALTER TABLE PendingRefund ADD CONSTRAINT fk_pending_refund_buyer FOREIGN KEY (buyerPartyId) REFERENCES Party (partyId);
ALTER TABLE PendingRefund DROP COLUMN buyerId;

-- Who may build on a plot beyond its owner: a firm, one of its roles, or a government account.
-- Players and permission groups stay in WorldGuard's member list, their only record.
CREATE TABLE PlotAccess (
    plotAccessId   INT PRIMARY KEY AUTO_INCREMENT,
    realtyRegionId INT NOT NULL,
    accountId      INT NOT NULL,
    accountKind    ENUM ('BUSINESS','GOVERNMENT') NOT NULL,
    roleName       VARCHAR(64) NOT NULL DEFAULT '',   -- '' means everyone: a unique key treats NULLs as different
    addedBy        UUID NULL,                         -- NULL for the console
    addedAt        DATETIME NOT NULL DEFAULT NOW(),
    UNIQUE (realtyRegionId, accountId, roleName),
    FOREIGN KEY (realtyRegionId) REFERENCES RealtyRegion (realtyRegionId) ON DELETE CASCADE
);

-- The WorldGuard members Realty added because of an entry, so that losing a role removes only them.
CREATE TABLE PlotAccessMember (
    realtyRegionId INT NOT NULL,
    playerUuid     UUID NOT NULL,
    PRIMARY KEY (realtyRegionId, playerUuid),
    FOREIGN KEY (realtyRegionId) REFERENCES RealtyRegion (realtyRegionId) ON DELETE CASCADE
);
```

- [ ] Register `new MigrationStep(25, "titleholder and buyer parties", "V25__titleholder_and_buyer_parties.sql")`.
- [ ] Run it again: 4 tests pass.
- [ ] `SaleFeesMigrationTest`, `OffersOffByDefaultMigrationTest` and `MariaSchemaMigratorTest` migrate with a version filter. Where one runs to the latest version and then reads an old column, stop it at the version it tests.
- [ ] Continue with Task 4. `EXPECTED_VERSION` is checked by `SchemaVersionCheckTest` in Task 6.

## Task 4: Entities and mappers

**Files:** in `api/database/entity/` and `backend/database/entity/`, the entities below; in `backend/database/mapper/` and `backend/database/maria/mapper/`, each mapper below with its Maria pair; `MariaSearchMapper`, `MariaStatisticsMapper`, `MariaFreeholdContractAuctionMapper` for joins only. Test `backend-test/database/MapperTest.java`

**Entities**

| Type | Change |
|---|---|
| `FreeholdContractEntity` | component `@Nullable UUID titleHolderId` becomes `@Nullable Party titleHolderParty`; `titleHolder()` still returns `Optional<Party>`; keep the method below |
| `FreeholdContractBid`, `FreeholdContractBidPaymentEntity` | `UUID bidderId` becomes `Party bidder, UUID placedBy` |
| `FreeholdContractOfferEntity`, `FreeholdContractOfferPaymentEntity` | `UUID offererId` becomes `Party offerer, UUID placedBy` |
| `SaleFeeEntity`, `PendingRefundEntity` | `UUID buyerId` becomes `int buyerPartyId, UUID placedBy` |
| `FreeholdHistoryEntity`, `HistoryEntry.Freehold` | `UUID buyerId` becomes `@Nullable Party buyer` |
| `InboundOfferView`, `OfferListingRow`, `PlotOwnerCount`, `TitleHeldRegionTag`, `RegionStateRow` | each offerer or titleholder UUID becomes a `Party`; `InboundOfferView` also gains `placedBy` |

```java
/**
 * The titleholder's player UUID, or {@code null} when nobody or an account or group holds it.
 * Treasury's web API plugin calls this by reflection and casts the result to UUID: keep the name and type.
 */
public @Nullable UUID titleHolderId() {
    return Party.playerUuidOf(this.titleHolderParty).orElse(null);
}
```

**Mappers**

- A `UUID titleHolder`, `requiredTitleHolderId`, `bidderId`, `offererId` or `buyerId` parameter becomes an `int` or `@Nullable Integer` party id. Inserts also take `UUID placedBy`.
- `selectDistinctBidders` returns `List<FreeholdContractBid>`, the latest bid per party, so a cancelled auction can tell both the party and the person.
- Reads build a `Party` the way `landlord` and `authority` are built today, with a second set of aliased joins to `PersonalParty`, `AccountParty` and `GroupParty`.
- `insertNextPayment` copies `bidderPartyId` and `placedBy` from the next bid. An `INSERT … SELECT` that omits `placedBy` fails on `NOT NULL`.
- `searchHistory` and `countHistory` keep `@Nullable UUID playerId` and match it through `PersonalParty`.
- `RealtyRegionMapper.selectRegionsByTitleHolder` and `countRegionsByTitleHolder` take `int titleHolderPartyId`. `selectRegionNamesByTitleHolder` keeps its UUID, for tab completion.
- `PartyMapper.countContractsNaming` and `countHistoryNaming` also count the new columns, so `/realty group unmap` is refused while a title, bid, offer, payment, fee line, refund or history row names the group.

- [ ] In `MapperTest`, write a round trip for each table with an account, a group and a player as the party: insert, read back, compare `Party` and `placedBy`. Add `titleHolderId_calledByReflection_isAUuidOrNull` (a player gives their UUID, an account gives `null`), and `groupNamedByATitle_countsAsInUse`.
- [ ] Run `./gradlew :realty-backend:test --tests "*MapperTest"`. Expect FAIL to compile.
- [ ] Implement, with SQL in text blocks, then go on to Task 5: the module compiles once both are done.

## Task 5: Backend and results

**Files:** `api/api/RealtyBackend.java`, `backend/database/RealtyBackendImpl.java`, `backend/fees/SaleFeeResolver.java`, `backend/fees/FeeCalculator.java`; tests `backend-test/database/*`

**Interfaces** (old to new; everything else keeps its shape):

```java
record CancelAuctionResult(int deleted, @NotNull List<Placed> bidders) {}
/** A party that bid or made an offer, and the player who did it for them. */
record Placed(@NotNull Party party, @NotNull UUID placedBy) {}

BidResult.Success(@Nullable Placed previousBidder)
SetTitleHolderResult.Success(@Nullable Party previousTitleHolder)
BuyResult.Success(double price, @NotNull Party authority, @Nullable Party titleHolder, @NotNull BuyUndo undo, @NotNull FeeQuote fees)
WithdrawnOffer(@NotNull Party offerer, @NotNull UUID placedBy, double offerPrice, @NotNull LocalDateTime offerTime)
WithdrawOfferResult.Success(@Nullable Party titleHolder)     // also OfferResult.Success
RejectOfferResult.Success(@NotNull Placed offerer)
RejectAllOffersResult.Success(@NotNull List<Placed> offerers)
PayOfferResult.Success / FullyPaid, PayBidResult.Success / FullyPaid   // UUID titleHolderId -> Party titleHolder
ExpiredBiddingAuction(…, @Nullable Placed winner, …)
ExpiredBidPayment(@NotNull Placed bidder, …)                 // ExpiredOfferPayment(@NotNull Placed offerer, …)
DuePayout, DueRefund, PendingFinalize, StuckInstalment       // UUID buyerId -> Party buyer, UUID placedBy

SetTitleHolderResult setTitleHolder(String region, UUID world, @Nullable Party titleHolder, ActorContext ctx);
SetTitleHolderResult transferTitleHolder(String region, UUID world, @Nullable Party titleHolder);
boolean createFreehold(String region, UUID world, @Nullable Double price, Party authority, @Nullable Party titleHolder);
FeeQuote previewFees(String region, UUID world, Party buyer, double price);
void rollbackBuy(String region, UUID world, Party buyer, BuyResult.Success reserved);
void recordBuyFees(String region, UUID world, Party buyer, UUID placedBy, Party seller, FeeQuote quote);
boolean confirmPayBid(String region, UUID world, Party bidder, UUID paidBy, double amount, boolean oldRules);
void rollbackPayBid(String region, UUID world, Party bidder, double amount);
boolean finalizeBidPurchase(String region, UUID world, Party bidder);
boolean confirmPayOffer(String region, UUID world, Party offerer, UUID paidBy, double amount, boolean oldRules);
void rollbackPayOffer(String region, UUID world, Party offerer, double amount);
boolean finalizeOfferPurchase(String region, UUID world, Party offerer);
AcceptOfferResult acceptOffer(String region, UUID world, ActorContext ctx, Party offerer);
RejectOfferResult rejectOffer(String region, UUID world, ActorContext ctx, Party offerer);
int countRegionsByTitleHolder(Party titleHolder);
```

`payBid`, `payOffer` and `withdrawOffer` keep their UUID signatures here. Task 20 adds the party forms together with the spending check, so there is never a public way to pay as a party unchecked.

Keep a `default` method with the old UUID signature where a plugin could call it (`setTitleHolder`, `transferTitleHolder`, `createFreehold`, `previewFees`, `acceptOffer`, `rejectOffer`, `countRegionsByTitleHolder`), passing `Party.personal(id)`. A call with a literal `null` titleholder becomes ambiguous; cast it to `(Party) null`.

`paidBy` on the two confirms is who paid the instalment: when the payment is gone by then, the refund row still needs a player.

Rules for the rewrite:

- `partyIdCreatingIfAbsent(buyer)` runs **before** the transaction opens in `executeBuy`, `performBid`, `placeOffer`, `setTitleHolder`, `transferTitleHolder` and `createFreehold`. Calling it inside would hold the freehold lock on one connection while another inserts.
- `freeholdHolder` returns `freehold.titleHolder().orElse(freehold.authority())`.
- Guarded writes compare `titleHolderPartyId`, and `diagnoseFreeholdRefusal` compares parties.
- `FeeCalculator` takes `Party buyer` and skips a fee whose recipient equals it (Task 7 widens this).
- The plot count behind a levy's brackets counts the titles of the buying party.

- [ ] Change the existing backend tests to the new types without changing an expected value. They are the proof that behaviour is unchanged.
- [ ] Add to `RealtyBackendImplTest`: `runnerUp_keepsItsOwnPlacedBy` (two bids, first expires, the new payment has the second bidder and their `placedBy`) and `oldRulesPayment_stillPaysTheSeller`.
- [ ] Run `./gradlew :realty-backend:test`. Expect FAIL to compile, then implement until every test passes.
- [ ] Continue with Task 6; do not commit yet.

## Task 6: Paper API, events, REST types

**Files:** `realty-paper-api/src/main/java/io/github/md5sha256/realty/api/RealtyPaperApi.java` and `api/event/*`; `paper/api/RealtyPaperApiImpl.java`, `paper/economy/SaleSettlement.java`, `paper/listener/PropertyTaxListener.java`, `paper/Realty.java`, the callers below; `realty-web/realty-rest/…/RegionHandler.java`, `RegionHistoryHandler.java`, `OwnersLeaderboardHandler.java`; tests beside each

- The auction, offer, buy and title events gain constructors and getters that take and return `Party`, plus `getPlacedBy()` on the bid, offer and payment events. Old UUID getters stay, are deprecated for removal in 3.0.0 and return `null` for a party that is not a player. Where such a getter is `@NotNull` today (`getBuyerId`, `getBidderId`, `getOffererId`), change it to `@Nullable` and say so in the Javadoc.
- `SaleSettlement` refunds to `refund.buyer()` with `refund.placedBy()` as the ledger initiator.
- `RealtyPaperApi.payBid` and `payOffer` keep their UUID forms and pass `Party.personal`.
- These call or read a changed signature: `AuctionCommandGroup`, `OfferCommandGroup`, `AgentInviteCommand`, `InfoCommand`, `ListCommand`, `command/util/FeePreview`, `command/util/SetRouting`, `RegionNotificationListener`, and in `realty-rest` also `PartyRegionsListing`. `RealtyDataExtension` (Plan) and `PlayerSummaryHandler` count a player's plots through the UUID forms and need no change.
- `PropertyTaxListener` skips a titleholder that is not a player until Task 19. Nobody can create one before Task 10, and nothing is released in between.
- `ONLY_PLAYERS` still guards `writeTitleHolder` here. Task 10 removes it.

- [ ] In `PartyGettersTest`, add one case per changed event: an account gives the `Party` and a `null` UUID. In `SaleSettlementTest`, add `refund_goesToTheBuyingAccount_startedByWhoPlacedIt`.
- [ ] Run `./gradlew :realty-paper-api:test :realty-paper:test :realty-web:realty-rest:test`. Expect FAIL to compile, then implement.
- [ ] Run `./gradlew build` and `LIVE signs`.
- [ ] Commit Tasks 3–6: `feat!: store titleholders and buyers as parties (V25)`

---

# PR 3: Permissions and holding a title

## Task 7: `sharesWallet` and `maySpend`

**Files:** `api/api/Party.java`, `api/api/ActorContext.java`, `backend/fees/FeeCalculator.java`; tests `backend-test/api/PartyTest.java` and `backend-test/api/ActorContextTest.java` (new; `realty-backend-api` has no tests of its own)

- [ ] Write the tests:

```java
@Test
void aGroupAndItsAccount_shareAWallet() {
    Party account = Party.account(5, AccountKind.GOVERNMENT);
    Party group = Party.group("police", 5, AccountKind.GOVERNMENT);
    Assertions.assertTrue(group.sharesWallet(account));
    Assertions.assertTrue(account.sharesWallet(group));
    Assertions.assertFalse(account.sharesWallet(Party.account(6, AccountKind.GOVERNMENT)));
    Assertions.assertFalse(account.sharesWallet(Party.personal(UUID.randomUUID())));
}

@Test
void bypass_neverLetsAnAdminSpend() {
    Party account = Party.account(5, AccountKind.BUSINESS);
    UUID admin = UUID.randomUUID();
    Assertions.assertFalse(ActorContext.player(admin, true).maySpend(account));
    Assertions.assertTrue(ActorContext.player(admin, true).maySpend(Party.personal(admin)));
    Assertions.assertFalse(new ActorContext(admin, Set.of(account), Set.of(), false).maySpend(account));
    Assertions.assertTrue(new ActorContext(admin, Set.of(account), Set.of(account), false).maySpend(account));
}
```

- [ ] Run `./gradlew :realty-backend:test --tests "*PartyTest" --tests "*ActorContextTest"`. Expect FAIL to compile.
- [ ] Implement:

```java
// Party
/** Whether both use the same money: the same player, or the same Treasury account, named or through a group. */
default boolean sharesWallet(@NotNull Party other) {
    return switch (this) {
        case Personal personal -> personal.equals(other);
        case Account account -> accountIdOf(other).equals(OptionalInt.of(account.accountId()));
        case Group group -> accountIdOf(other).equals(OptionalInt.of(group.accountId()));
    };
}

/** The Treasury account {@code party} is paid through; empty for a player. */
static @NotNull OptionalInt accountIdOf(@NotNull Party party) {
    return switch (party) {
        case Personal _ -> OptionalInt.empty();
        case Account account -> OptionalInt.of(account.accountId());
        case Group group -> OptionalInt.of(group.accountId());
    };
}

// ActorContext
/**
 * Whether the actor may spend {@code party}'s money. The bypass plays no part: holding an admin
 * permission is not consent to use a party's funds.
 */
public boolean maySpend(@NotNull Party party) {
    return this.reassigns.contains(party);
}
```

- [ ] In `FeeCalculator`, skip a fee when `recipient.sharesWallet(buyer)`. Test `aFeeToTheBuyersOwnGroup_isSkipped`.
- [ ] Run `./gradlew build`. Commit `feat: tell when two parties share money, and who may spend it`

## Task 8: Backend tiers

**Files:** `api/api/RealtyBackend.java`, `backend/database/RealtyBackendImpl.java`, `RealtyPaperApi`, `RealtyPaperApiImpl:2363`, `AuctionCommandGroup`, `AgentInviteCommand`, `paper-plugin.yml`, `messages.yml`, `MessageKeys`; test `backend-test/database/TitleholderTiersTest.java` (new)
**Interfaces:**

```java
InviteAgentResult inviteAgent(String region, UUID world, ActorContext inviter, ActorContext invitee, boolean bypassConflict);
/** {@code deleted} is 0 when there was no auction, or when {@code notAuthorized}. */
record CancelAuctionResult(int deleted, @NotNull List<Placed> bidders, boolean notAuthorized) {}
CancelAuctionResult cancelAuction(String region, UUID world, ActorContext ctx);
// RealtyPaperApi
CompletableFuture<RealtyBackend.CancelAuctionResult> cancelAuction(String region, UUID world, ActorContext ctx);
SetTitleHolderResult transferTitleHolder(String region, UUID world, @Nullable Party titleHolder, ActorContext ctx);
```

`/realty auction cancel` has no ownership check anywhere today: whoever has its permission can cancel any auction. The new form adds one, for freeholds with and without a titleholder. Add `realty.command.auction.cancel.others` (default `op`) so that staff keep that ability, reply `cancel-auction.no-permission` ("You do not run the sale of `<region>`.") to anyone else, and list the change in the release notes. The forms without a context stay and check nothing, as the spec says.

| Method | Check on a titled freehold | Today |
|---|---|---|
| `setPrice`, `setTitleHolder`, `transferTitleHolder(ctx)` | `ctx.mayReassign(titleholder)` | `mayManage` or none |
| `createAuction`, `acceptOffer` | authority manager, agent, or `ctx.reassigns().contains(titleholder)` | `actsForFreehold` |
| `unsetPrice` | `ctx.mayManage(titleholder)` | `mayManage` |
| `cancelAuction`, `rejectOffer`, `rejectAllOffers`, `toggleOffers` | authority manager, agent, or `ctx.manages().contains(titleholder)` | `actsForFreehold` or none |
| `inviteAgent`, `approveFee`, `rejectFee`, `setFee` as titleholder | `ctx.reassigns().contains(titleholder)`, plus the existing bypass where one exists | UUID equality |

With no titleholder, the authority's managers keep today's rights in every row. For a player titleholder nothing changes, because `ActorContext` adds the player to both sets.

`actsForFreehold` gains the set it tests for the titleholder:

```java
private static boolean actsForFreehold(@NotNull SqlSessionWrapper wrapper, @NotNull FreeholdContractEntity freehold,
                                       @NotNull String worldGuardRegionId, @NotNull UUID worldId,
                                       @NotNull ActorContext ctx, @NotNull Set<Party> actsForTitleholder) {
    if (ctx.manages().contains(freehold.authority())
            || freehold.titleHolder().filter(actsForTitleholder::contains).isPresent()) {
        return true;
    }
    UUID playerId = ctx.player();
    return playerId != null && wrapper.freeholdContractSanctionedAuctioneerMapper()
            .existsByRegionAndAuctioneer(worldGuardRegionId, worldId, playerId);
}
```

Also:

- **Receiving.** `setTitleHolder` and `transferTitleHolder(ctx)` return `NotAuthorized` when `titleHolder` is an account or group and `!ctx.mayManage(titleHolder)`.
- **Conflict.** `conflictsWithTitleholder(freehold, buyingParty, ctx, bypassConflict)` is true when the titleholder `sharesWallet` with the buying party, always, or when `ctx.manages()` contains the titleholder and `!bypassConflict`. Use it in `executeBuy` (`IsTitleHolder`), `performBid` and `placeOffer` (`IsOwner`). Until PR 5 the buying party is the player. Apply `sharesWallet` to the authority check in the same way.
- **Fees.** In `setFee` without `asAuthority`, when the titleholder is an account or group and the actor reassigns it, the role is `titleholder` and the recipient is the titleholder; make its party id before the transaction. `removeFee` picks the same recipient.

- [ ] Write `TitleholderTiersTest`, parameterised over the actors `MEMBER`, `AUTHORIZER`, `OUTSIDER` and `ADMIN` and the actions in the table, with the expected answer for each cell written out. Add: receiving a title as a stranger to the firm is refused; a member of the holder cannot buy, with and without the permission; the holder's own group cannot buy even with it; a fee set by an authorizer is paid to the account.
- [ ] Run `./gradlew :realty-backend:test --tests "*TitleholderTiersTest"`. Expect FAIL: a member may set the price.
- [ ] Implement, then run `./gradlew build`.
- [ ] Commit `feat: separate managing a titled plot from disposing of it`

## Task 9: Fees after a title change

**Files:** `backend/database/RealtyBackendImpl.java` (`onTitleChanged` and its callers), `RegionFeeMapper` and its Maria pair; test `backend-test/database/SaleFeeLogicTest.java`

- [ ] Write `titleChange_deletesAFirmsFee_whoeverSetIt` (an authorizer sets the fee, the title moves, no `titleholder` fee is left) and `titleChange_keepsApproval_whenTheNewHolderReceivesTheFee`. Run; expect FAIL: the fee survives.
- [ ] Replace the method:

```java
private static void onTitleChanged(@NotNull SqlSessionWrapper wrapper, int realtyRegionId,
                                   @Nullable Party previous, @Nullable Party next) {
    if (Objects.equals(previous, next)) {
        return;
    }
    RegionFeeMapper fees = wrapper.regionFeeMapper();
    // By role alone: an account's fee was set by a person who is not the titleholder.
    fees.deleteByRole(realtyRegionId, ROLE_TITLEHOLDER);
    if (next == null) {
        // A fee set under the authority role is always paid to the authority, now the seller.
        fees.unapproveSellerFeesNotOfRole(realtyRegionId, ROLE_AUTHORITY);
        return;
    }
    fees.unapproveSellerFees(realtyRegionId, namedPartyId(wrapper, next), Party.playerUuidOf(next).orElse(null));
}
```

```java
@Override
@Update("""
        UPDATE RegionFee
        SET approved = FALSE
        WHERE realtyRegionId = #{realtyRegionId}
        AND side = 'SELLER'
        AND recipientPartyId <> #{newHolderPartyId}
        AND (#{newHolderPlayer} IS NULL OR setBy <> #{newHolderPlayer})
        """)
int unapproveSellerFees(@Param("realtyRegionId") int realtyRegionId,
                        @Param("newHolderPartyId") int newHolderPartyId,
                        @Param("newHolderPlayer") @Nullable UUID newHolderPlayer);
```

- [ ] Delete `deleteBySetByAndRole` and `unapproveSellerFeesNotSetBy` if nothing else calls them. Run `./gradlew build`.
- [ ] Commit `fix: remove a titleholder's fees by role when the title changes`

## Task 10: Titles in the Paper layer

**Files:** create `paper/access/TitleOwners.java`; modify `paper/api/RealtyPaperApiImpl.java` (lines 396, 1181, 1296–1345, 1702, 1781, 3045), `realty-paper-api/…/RealtyPaperApi.java`; delete `paper/command/util/SubregionLandlordUpdater.java`; tests `paper-test/access/TitleOwnersTest.java`, `paper-test/api/RealtyPaperApiImplTest.java`
**Interfaces:**

```java
public final class TitleOwners {
    public sealed interface Owners {
        record Known(@NotNull Set<UUID> players, @NotNull Set<String> groups) implements Owners {}
        record Unknown(@NotNull String reason) implements Owners {}
    }
    public TitleOwners(@Nullable TreasuryApi treasury);
    /** Blocking: asks Treasury for an account's members and authorizers. */
    public @NotNull Owners of(@Nullable Party titleHolder);
    /** Replaces the region's owners as a whole. Main thread. */
    public static void apply(@NotNull ProtectedRegion region, @NotNull Owners.Known owners);
}

// RealtyPaperApi
CompletableFuture<SetTitleHolderResult> transferTitleHolder(WorldGuardRegion region, @Nullable Party titleHolder, ActorContext ctx);
CompletableFuture<QuickCreateSubregionResult> quickCreateSubregion(WorldGuardRegion parent, String childName, Region selection,
        double price, long durationSeconds, int maxRenewals, Party landlord);   // the UUID form stays, passing a player
```

- `of`: a player gives that UUID; a group gives its name; an account gives `getMembers` and `getAuthorizers`; `null` gives two empty sets. An exception, a missing account or an archived account gives `Unknown`.
- `writeTitleHolder`, `handleBuyPayment` and `completeSale` read `of(...)` in their `dbExec` step and apply it on the main thread. On `Unknown` the owners are cleared and a warning logged; the sync (Task 16) fills them in.
- Remove `isPlayerOrNobody` and `ONLY_PLAYERS` from the title paths. Tenants keep them.
- `updateChildLandlords` takes a `Party`, and its future is logged on failure rather than dropped.
- `quickCreateSubregion` adds the landlord as a WorldGuard owner only when it is a player. A child of an account's plot inherits its parent's owners.

- [ ] Tests: each kind in `TitleOwnersTest`, plus Treasury throwing and an archived account. In `RealtyPaperApiImplTest`: `title_givenToAnAccount_itsPeopleOwnTheRegion`, `title_givenToAGroup_theGroupOwnsTheRegion`, `title_treasuryDown_titleMovesAndOwnersAreEmpty`, `childLandlords_becomeTheAccount`, `subregionOfAnAccountsPlot_hasNoOwnerOfItsOwn`.
- [ ] Run `./gradlew :realty-paper:test --tests "*TitleOwnersTest" --tests "*RealtyPaperApiImplTest"`. Expect FAIL to compile, then implement.
- [ ] Run `./gradlew build`. Commit `feat: let accounts and groups hold a title`

## Task 11: Replace the WorldGuard owner checks

**Files:** create `paper/auth/RegionRights.java`; modify `paper/auth/ActorContexts.java`, and `AgentInviteCommand:75`, `AgentInviteWithdrawCommand:68`, `AgentRemoveCommand:66`, `SchematicCommandGroup:114`, `TransferCommand:66`, `AddCommand:103`, `RemoveCommand`, `SubregionDialog:152`, `command/util/SubregionSelectionValidator:77`; tests `paper-test/auth/RegionRightsTest.java`, `paper-test/command/util/SubregionSelectionValidatorTest.java`, `ActorContextsTest`
**Interfaces:**

```java
public final class RegionRights {
    public enum Tier { MANAGE, DISPOSE }
    /**
     * Call on the main thread. A freehold with a titleholder is decided by the titleholder; any
     * other region by {@code ownsInWorldGuard}, which the caller reads before this goes off-thread.
     */
    public @NotNull CompletableFuture<Boolean> may(@NotNull Player player, @NotNull WorldGuardRegion region,
                                                   boolean ownsInWorldGuard, @NotNull Tier tier);
}
```

- `ActorContexts.forRegion` adds `freehold.titleHolder()` to its candidates.
- Transfer and the agent commands ask for `DISPOSE`; add, remove and subregion creation ask for `MANAGE`. Schematic capture asks for `MANAGE` or membership in the region. A command with an `.others` permission skips the question, as now.
- `AddCommand.mayEditMembers` goes. Move the four cases of `MemberCommandAccessTest` into `RegionRightsTest`, as regions without a titleholder, and delete the class.
- Each command asks, then continues with `thenAcceptAsync(..., executorState.mainThreadExec())`.
- `candidateParents` loses `playerId` and `canBypass` and returns every region that contains the selection. `SubregionDialog` reads WorldGuard ownership for each on the main thread and adds `RegionRights.may(MANAGE)` to the per-candidate checks it already runs. When no candidate passes, it shows `SUBREGION_NO_PARENT_CANDIDATES`.
- `SubregionDialog:629` passes the parent's titleholder as landlord. With no titleholder, or when the player used the bypass, it passes the player.

- [ ] Tests: a member and an authorizer at each tier; a WorldGuard owner who is not a member of the holding account is refused; a leasehold's tenant and an unregistered region still use WorldGuard; `forRegion_includesTheTitleholder`; `subregionByAMember_landlordIsTheFirm`.
- [ ] Run `./gradlew :realty-paper:test --tests "*RegionRightsTest" --tests "*ActorContextsTest" --tests "*SubregionSelectionValidatorTest"`. Expect FAIL to compile, then implement.
- [ ] Run `./gradlew build`. Commit `feat: decide who runs a plot by its titleholder, not WorldGuard's owners`

## Task 12: Titleholder names, and the holding account refused

**Files:** `TransferCommand`, `SetCommandGroup`, `CreateCommand`, `RegisterCommand`, `command/util/SetRouting.java`, `paper/settings/DefaultParties.java`, `settings.yml`, `paper/party/PartyResolver.java`, `paper/economy/HoldingAccount.java`, `realty-paper-api/…/RealtyPaperApi.java`; tests `DefaultPartiesTest`, `PartyResolverTest`, `RealtyPaperApiImplTest`

- `transfer`, `set titleholder` and `--titleholder` use `PartyNameParser.partyName()` with `PartyArguments.resolveThen(..., PartyType.ALL, ...)`, as `set landlord` does.
- `transfer` calls `transferTitleHolder(region, party, ctx)`, with `bypass` from `realty.command.transfer.others`, and names the new holder as a candidate in `forRegion(player, bypass, region, party)`. Without that, `mayManage` cannot know the player belongs to it.
- `DefaultParties.freeholdTitleholder` becomes `@Nullable Party`, resolved with `PartyType.ALL`.
- `PartyResolver` refuses the holding account's id with `PARTY_HOLDING_ACCOUNT` (`party.holding-account`), at the end of `checkAccount` so every route to it is covered. `RealtyPaperApiImpl` refuses it for a titleholder, landlord, authority or buyer.
- Say in `settings.yml` that `default-freehold-titleholder` takes any type, and that `account-managers` now also covers titles.

| Key | Text |
|---|---|
| `transfer.not-allowed-to-give`, `set-titleholder.not-allowed-to-give` | You can give a plot to `<party>` only if you manage it. |
| `party.holding-account` | `<name>` is the account Realty holds instalments in, so it cannot be named here. |
| `buy.is-title-holder` (reworded) | You own `<region>`, or act for its owner, so you cannot buy it. |
| bid and offer `is-owner` (reworded) | You own `<region>`, or act for its owner, so you cannot bid on it / make an offer for it. |

- [ ] Tests: `holdingAccount_byId_isRefused`, `holdingAccount_throughAGroup_isRefused`, `defaultTitleholder_mayBeAFirm`, `give_toAFirmYouDoNotManage_isRefused`.
- [ ] Run the three test classes; expect FAIL; implement; run `./gradlew build`.
- [ ] Live, new file `firm-title.spec.ts`: the proprietor transfers a plot to `bus:<firm>`; the database names the account and WorldGuard owns the plot to the proprietor. Run `LIVE firm-title`; expect PASS.
- [ ] Commit `feat: name any party as titleholder`

---

# PR 4: Plot access, closed firms and property tax

## Task 13: Plot access storage

**Files:** create `PlotAccessEntity`, `PlotAccessMapper`, `PlotAccessMemberMapper` and their Maria pairs; register them in `MariaDatabase` and `SqlSessionWrapper`; `RealtyBackend`, `RealtyBackendImpl`; test `backend-test/database/PlotAccessTest.java`
**Interfaces:**

```java
record PlotAccessEntity(int plotAccessId, int realtyRegionId, int accountId, @NotNull AccountKind accountKind,
                        @NotNull String roleName, @Nullable UUID addedBy, @NotNull LocalDateTime addedAt) {}

// RealtyBackend
enum AddAccessResult { ADDED, ALREADY_ADDED, NOT_REGISTERED }
AddAccessResult addPlotAccess(String region, UUID world, Party.Account account, String roleName, @Nullable UUID addedBy);
boolean removePlotAccess(String region, UUID world, Party.Account account, String roleName);
PlotAccessState plotAccess(String region, UUID world);
record PlotAccessState(@Nullable Party titleHolder, @NotNull List<PlotAccessEntity> entries, @NotNull Set<UUID> recorded) {}
/** Every region that an account or group holds, or that has an entry or a recorded member. */
List<SyncedPlot> listSyncedPlots();
record SyncedPlot(@NotNull String regionId, @NotNull UUID worldId, @NotNull PlotAccessState access) {}
void recordAccessMembers(String region, UUID world, Set<UUID> added, Set<UUID> forgotten);
void clearPlotAccess(String region, UUID world);
```

- [ ] Tests: the same entry twice gives `ALREADY_ADDED`; a firm and one of its roles are separate entries; role names match without regard to case; deleting a region deletes its rows; `listSyncedPlots` leaves out a player's plot with no entries.
- [ ] Run `./gradlew :realty-backend:test --tests "*PlotAccessTest"`; expect FAIL; implement; `./gradlew build`.
- [ ] Commit `feat: store who may build on a plot`

## Task 14: Plot access names

**Files:** create `paper/access/PlotAccessName.java`, `paper/access/PlotAccessResolver.java`; tests beside them
**Interfaces:**

```java
public record PlotAccessName(@NotNull PartyName name, @NotNull String role) {   // role "" means everyone
    /** Either a name, or the refusal to show. No I/O. */
    public static @NotNull Parsed parse(@NotNull String typed);
    public sealed interface Parsed { record Ok(@NotNull PlotAccessName name) implements Parsed {}
                                     record Refused(@NotNull PartyRefusal refusal) implements Parsed {} }
}

public sealed interface AccessTarget {
    record Player(@NotNull UUID id, @NotNull String name) implements AccessTarget {}
    record Group(@NotNull String name) implements AccessTarget {}
    record Entry(@NotNull Party.Account account, @NotNull String role, @NotNull String shown) implements AccessTarget {}
    record Refused(@NotNull PartyRefusal refusal) implements AccessTarget {}
}
// PlotAccessResolver: blocking
public @NotNull AccessTarget resolve(@NotNull PlotAccessName name, @Nullable UUID sender);
```

Parsing calls `PartyName.parse`, then splits a `Typed` name of type `BUSINESS` at the first `/`. A `Bare` name containing `/` is refused and shows the `bus:` form. A `Typed` `grp:` name becomes `Group` directly, without a mapping. Everything else goes to `PartyResolver.resolve` with `{PLAYER, GROUP, BUSINESS, GOVERNMENT}`, which already refuses ambiguous names, system accounts and unknown players. A role is then matched, ignoring case, against `BusinessApi.roles().getRoles(firmId)`. Add this to `FirmStaff`. It is a `default`, so that `NONE` stays a lambda. `BusinessFirmStaff` overrides it with the same guards as `forAccount`, and the resolver turns an empty answer into `access.business-required`:

```java
/** The roles a firm has, as it writes them; empty when Business cannot be asked. Blocking. */
default @NotNull Optional<Set<String>> roles(int firmId) {
    return Optional.empty();
}
```

- [ ] Write the parse test:

```java
@ParameterizedTest
@CsvSource(quoteCharacter = '\'', value = {
        "bus:Acme, Acme, ''",
        "bus:Acme/Architect, Acme, Architect",
        "bus:\"Acme Inc./Site Architect\", Acme Inc., Site Architect",
        "bus:Acme/A/B, Acme, A/B",
})
void aFirmAndItsRole(String typed, String firm, String role) {
    PlotAccessName.Parsed.Ok ok = Assertions.assertInstanceOf(PlotAccessName.Parsed.Ok.class, PlotAccessName.parse(typed));
    Assertions.assertEquals(new PartyName.Typed(PartyType.BUSINESS, firm), ok.name().name());
    Assertions.assertEquals(role, ok.name().role());
}

@Test
void aRoleWithoutAPrefix_isRefused() {
    Assertions.assertInstanceOf(PlotAccessName.Parsed.Refused.class, PlotAccessName.parse("Acme/Architect"));
}
```

- [ ] Resolver tests: an unknown role; a role typed in another case is stored as the firm writes it; an unmapped `grp:`; `sys:` refused; an unknown player refused; Business missing; a bare name that is both a player and a firm.
- [ ] Run `./gradlew :realty-paper:test --tests "*PlotAccess*"`; expect FAIL; implement; `./gradlew build`.
- [ ] Commit `feat: read plot access names`

## Task 15: What a sync changes

**Files:** create `paper/access/AccessChanges.java`; test `paper-test/access/AccessChangesTest.java`

A pure function, so each rule can be tested without a server.

- [ ] Write the tests:

```java
private static final UUID STEVE = UUID.randomUUID();
private static final UUID ANNA = UUID.randomUUID();

@Test
void nothingDiffers_changesNothing() {
    Assertions.assertTrue(AccessChanges.members(Set.of(STEVE), Set.of(STEVE), Set.of(STEVE)).isEmpty());
}

@Test
void aNewEmployee_isAddedAndRecorded() {
    Assertions.assertEquals(new AccessChanges(Set.of(STEVE), Set.of(), Set.of()),
            AccessChanges.members(Set.of(STEVE), Set.of(), Set.of()));
}

@Test
void aPlayerAddedByName_isNotRecorded_soLosingTheRoleKeepsThem() {
    Assertions.assertTrue(AccessChanges.members(Set.of(STEVE), Set.of(STEVE), Set.of()).isEmpty());
    Assertions.assertTrue(AccessChanges.members(Set.of(), Set.of(STEVE), Set.of()).isEmpty());
}

@Test
void aLostRole_removesOnlyTheRecordedMember() {
    Assertions.assertEquals(new AccessChanges(Set.of(), Set.of(STEVE), Set.of(STEVE)),
            AccessChanges.members(Set.of(), Set.of(STEVE, ANNA), Set.of(STEVE)));
}

@Test
void aRecordedMemberAlreadyGone_isForgotten() {
    Assertions.assertEquals(new AccessChanges(Set.of(), Set.of(), Set.of(STEVE)),
            AccessChanges.members(Set.of(), Set.of(), Set.of(STEVE)));
}
```

- [ ] Run `./gradlew :realty-paper:test --tests "*AccessChangesTest"`; expect FAIL to compile.
- [ ] Implement:

```java
/**
 * What to change so that a region's members match its entries.
 *
 * @param add    to add to WorldGuard and record
 * @param remove to take out of WorldGuard
 * @param forget records to delete
 */
public record AccessChanges(@NotNull Set<UUID> add, @NotNull Set<UUID> remove, @NotNull Set<UUID> forget) {

    /**
     * @param wanted   everyone the entries let in
     * @param current  WorldGuard's member players
     * @param recorded the members Realty added because of an entry
     */
    public static @NotNull AccessChanges members(@NotNull Set<UUID> wanted, @NotNull Set<UUID> current,
                                                 @NotNull Set<UUID> recorded) {
        Set<UUID> add = new HashSet<>(wanted);
        add.removeAll(current);
        Set<UUID> forget = new HashSet<>(recorded);
        forget.removeAll(wanted);
        Set<UUID> remove = new HashSet<>(forget);
        remove.retainAll(current);
        return new AccessChanges(Set.copyOf(add), Set.copyOf(remove), Set.copyOf(forget));
    }

    public boolean isEmpty() {
        return this.add.isEmpty() && this.remove.isEmpty() && this.forget.isEmpty();
    }
}
```

- [ ] Run it: 5 pass. Commit `feat: work out what a plot access sync changes`

## Task 16: The sync

**Files:** create `paper/access/PlotAccessSync.java`, `paper/access/AccessSources.java`, `paper/command/SyncCommand.java`; modify `paper/api/RealtyPaperApiImpl.java`, `paper/Realty.java` (first tick, timer, reload), `paper/settings/Settings.java`, `settings.yml`, `paper-plugin.yml`; tests `PlotAccessSyncTest`, `AccessSourcesTest`, `SettingsConfigTest`, `RealtyPaperApiImplTest`
**Interfaces:**

```java
/** One run's reads: each account and firm is asked once, however many plots use it. Blocking. */
public final class AccessSources {
    public AccessSources(@NotNull TitleOwners owners, @NotNull FirmStaff staff);
    public @NotNull TitleOwners.Owners owners(@NotNull Party titleHolder);
    /** Everyone the entries let in; empty when any source cannot be read, so the region's members are left alone. */
    public @NotNull Optional<Set<UUID>> members(@NotNull List<PlotAccessEntity> entries);
    public @NotNull Set<String> problems();
}

public final class PlotAccessSync {
    /** One run at a time. A request made during a run starts one more after it, shared by every such caller. */
    public @NotNull CompletableFuture<SyncReport> run();
    public @NotNull CompletableFuture<Void> region(@NotNull String regionId, @NotNull UUID worldId);
    public record SyncReport(int checked, int changed, @NotNull Set<String> problems) {}
}
```

A run:

1. Close firms (Task 18 adds this step).
2. On `dbExec`, read `listSyncedPlots()` and fill one `AccessSources`.
3. On the main thread, `profile-reapply-per-tick` regions a tick, compare and collect the regions that differ.
4. For each, inside `serializeRegion`: read `plotAccess` again, compare again, write `recordAccessMembers`, then change WorldGuard. Recording first means a crash between the two leaves a record without a member, which the next run repairs, rather than a member nobody can remove.

Rules:

- **Owners** are written only for an account or group titleholder, and only when they are `Known`. They are replaced as a whole, so an owner added by hand goes.
- **Staff.** An entry for everyone lets in `roles.keySet()` plus the proprietor. Business lists the proprietor with the role `Proprietor`, so `bus:Acme/Proprietor` works. A role matches ignoring case. A disbanded firm, `NoFirm` and `Unavailable` all count as not readable.
- **Warnings.** One per run for a failed source, and one per account until it recovers.
- `plot-access-sync-seconds` defaults to 300 and is raised to 60 when lower. `/realty reload` restarts the timer. `/realty sync` needs `realty.command.sync` (default `op`) and replies when it starts and when it ends, with the counts and any problems.

All nine places that clear members (`RealtyPaperApiImpl` 398, 581, 653, 1183, 1315, 1368, 1411, 1967, and the authority member added at 1722, which needs no change) go through one helper that also calls `clearPlotAccess` in the preceding `dbExec` step. A title or access change ends with `region(...)`.

- [ ] Tests, with fakes for `FirmStaff` and Treasury and the suite's `TestRegionManagers`: nothing differs and nothing is written; a fired employee loses access; a source that throws changes neither owners nor members; a title sold between steps 2 and 4 keeps the new owner; two requests during a run start one more; one firm on fifty plots is read once; a sale clears entries and records.
- [ ] Run `./gradlew :realty-paper:test --tests "*PlotAccessSyncTest" --tests "*AccessSourcesTest" --tests "*SettingsConfigTest" --tests "*RealtyPaperApiImplTest"`; expect FAIL; implement; `./gradlew build`.
- [ ] Commit `feat: keep building access in step with Treasury and Business`

## Task 17: `/realty add` and `/realty remove`

**Files:** `AddCommand`, `RemoveCommand`, `InfoCommand`, `paper/Realty.java`, `messages.yml`, `MessageKeys`; tests `AddRemoveMessagesTest` (new), `InfoCommandFeesTest`

- Both take `PartyNameParser.partyName()` and lose `--group`. They ask `RegionRights.may(MANAGE)`, parse and resolve, then change WorldGuard (player, group) or the stored entry, then call `sync.region(...)`.
- Adding a recorded player by name forgets the record, so they stay when the entry goes.
- Removing a player whose only access is a recorded membership is refused, naming the entry.
- `/realty info` lists entries as typed, and counts people added through an entry in no list.

| Key | Text |
|---|---|
| `add.success-staff` | Added all staff of `<firm>` to `<region>`. |
| `add.success-role` | Added `<firm>`'s `<role>` role to `<region>`. |
| `add.success-government` | Added everyone on the `<account>` account to `<region>`. |
| `add.success-group` | Added the permission group `<group>` to `<region>`. |
| `add.already-added` | `<target>` already has access to `<region>`. |
| `add.not-registered` | Only players and groups can be added here: `<region>` is not registered with Realty. |
| `remove.not-found` | `<target>` has no access to `<region>` to remove. |
| `remove.held-through-entry` | `<player>` has access through `<entry>`. Remove that entry, or change their role in the firm. |
| `access.unknown-role` | `<firm>` has no role `<role>`. |
| `access.role-needs-prefix` | To add a role, write `<example>`. |
| `access.business-required` | Firms can be added only while the Business plugin is running. |
| `sync.started`, `sync.finished`, `sync.problem` | Progress, counts, and one line per problem. |

Removal has a matching `remove.success-*` line for each `add.success-*` line.

- [ ] Tests: each reply from the shipped `messages.yml`; a player both named and in a role; `remove` refused through an entry; a tenant adds a firm to a leasehold; `--group` is now an unknown flag.
- [ ] Run `./gradlew :realty-paper:test --tests "*AddRemoveMessagesTest" --tests "*InfoCommandFeesTest"`; expect FAIL; implement; `./gradlew build`.
- [ ] Live, new file `plot-access.spec.ts`, adding `rte fire <firmId> <player> <actor>` beside `hire`: an employee bot cannot break a block on the firm's plot; after `add bus:<firm>` it can; after `fire` and `/realty sync` it cannot. Run `LIVE plot-access`.
- [ ] Commit `feat: add firms, roles and government accounts to a plot`

## Task 18: When a firm closes

**Files:** create `paper/access/FirmClosure.java`; modify `RealtyBackend`, `RealtyBackendImpl`, `PartyMapper`, `RegionFeeMapper`, `SaleFeeMapper`, `PendingRefundMapper`, `LevyChoiceMapper`, `PlotAccessMapper` and their Maria pairs, `PlotAccessSync`, `RealtyCategory` and `titles.yml` in `realty-paper-adapters/player-notifications-adapter`; tests `backend-test/database/SucceedPartyTest.java`, `paper-test/access/FirmClosureTest.java`
**Interfaces:**

```java
// RealtyBackend
/** Every business account a title, lease, authority, levy, fee, purchase, refund or access entry names. */
List<Party.Account> listBusinessAccountsInUse();
List<RegionRef> regionsNaming(Party.Account account);
record RegionRef(@NotNull String regionId, @NotNull UUID worldId) {}
/** Passes {@code from}'s place on one region to {@code to}, in one transaction. Repeating it changes nothing. */
Succession succeedParty(String region, UUID world, Party.Account from, Party.Personal to);
record Succession(boolean title, boolean landlord, boolean authority, boolean accessEntries) {}
/** Passes on what no region holds: authority levies, unpaid fee lines and pending refunds. */
void succeedPartyElsewhere(Party.Account from, Party.Personal to);
```

```java
public final class FirmClosure {
    /** The proprietor to pass an account's plots to, or empty when its firm has not closed. Blocking. */
    @NotNull Optional<UUID> successor(int accountId) {
        Account account = this.treasury.getAccountById(accountId);
        if (account == null || !account.isArchived()) {
            return Optional.empty();
        }
        return switch (this.staff.forAccount(accountId)) {
            case FirmStaff.Result.NoFirm _ -> Optional.ofNullable(account.getOwnerUuid());
            case FirmStaff.Result.Staff firm -> {
                warnOnce(accountId, firm.disbanded()
                        ? "firm #" + firm.firmId() + " was disbanded, but its account is still linked; run the disband again"
                        : "the account is archived, but firm #" + firm.firmId() + " is open");
                yield Optional.empty();
            }
            case FirmStaff.Result.Unavailable _ -> Optional.empty();
        };
    }
    /** Finds the closed firms and passes on their plots, each in its turn in the region's queue. */
    public @NotNull CompletableFuture<Void> passOn();
}
```

`succeedParty`, in order, with the freehold row locked:

1. **The firm's purchases here.** Delete the firm's other bids, then end its bid payment through the code `expireBidPayment` uses, extracted as `endBidPayment(wrapper, region, payment, refundTo)`. The order matters: otherwise the runner-up could be the firm's own lower bid. Do the same for an accepted offer, then delete its open offers. Instalments go to `PendingRefund` for `to`.
2. Skip this region, leaving it for the next run, if a payment of the firm's has an instalment pending: its money may still arrive.
3. **Title.** Set `titleHolderPartyId`; write `SET_TITLEHOLDER` history. Do not call `onTitleChanged`. Then withdraw and refund any bid or offer `to` made here personally, as in step 1.
4. **Lease.** Set `landlordPartyId`; write `SET_LANDLORD` history. **Authority.** Set `authorityPartyId`.
5. **Standing fees.** Delete the firm's fee where `to` already has one on the region, then repoint the rest.
6. **Access.** Delete the firm's `PlotAccess` entries.

`succeedPartyElsewhere` repoints the authority levy, or deletes it when `to` has one; `SaleFee.recipientPartyId` where the status is `locked` or `failed`; and `PendingRefund.buyerPartyId` where it is `pending`. Rows marked `paying` are left, because a transfer may be in flight, and the next run finds them.

After a title moves, `FirmClosure` applies the proprietor as sole WorldGuard owner in the region's queue, leaves named members alone, and refreshes signs. The proprietor gets one notice with the number of plots (`notification.firm-closed`: "`<firm>` has closed. Its `<count>` plots are now yours."), and the log lists them. Give the key the category `realty.general` in `RealtyCategory` and a title in `titles.yml`, or `RealtyCategoryTest` fails the build.

- [ ] `SucceedPartyTest`: one test per row of the spec's table in "When a firm closes", plus `twice_changesNothing`, `firmsOwnLowerBid_isNotTheRunnerUp`, `payingLine_isLeftAlone`, `pendingInstalment_waits`, `priceAgentsAndOffersStay`. Purchases by an account are inserted through the mappers, since commands cannot make them until PR 5.
- [ ] `FirmClosureTest`: archived with no firm; archived with an open firm; disbanded but still linked; Business unavailable; not archived; a group mapped to the account is left alone.
- [ ] Run both; expect FAIL; implement; `./gradlew build`.
- [ ] Live, in `firm-title.spec.ts`, adding `rte disband <firmId> <actor>` through `firms().disbandFirm`: after a disband and `/realty sync` the proprietor holds the plot, and a tenant can rent a subregion and pay them. Run `LIVE firm-title`.
- [ ] Commit `feat: pass a closed firm's plots to its proprietor`

## Task 19: Property tax

**Files:** create `paper/tax/TaxPayers.java`; modify `paper/listener/PropertyTaxListener.java`, `paper/settings/TaxSettings.java`, `taxes.yml`, `paper/Realty.java:517`; tests `paper-test/tax/TaxPayersTest.java`, `TaxesConfigTest`
**Interfaces:**

```java
public final class TaxPayers {
    /** One wallet that pays: a player, or a Treasury account together with every group mapped to it. */
    public sealed interface Payer {
        record Player(@NotNull UUID id) implements Payer {}
        record Account(int accountId, @NotNull AccountKind kind) implements Payer {}
    }
    public static @NotNull Payer of(@NotNull Party titleHolder);
    public static @NotNull String dedupKey(@NotNull Payer payer, long periodMillis);
}
```

- [ ] Write the key test. The player's string is the one shipped today, so an upgrade during a tax period charges nobody twice:

```java
@Test
void aPlayersKey_isTheOneAlreadyInTreasury() {
    UUID id = UUID.fromString("3a1c88f0-0000-0000-0000-0000000000a1");
    Assertions.assertEquals("realty:property_tax:3a1c88f0-0000-0000-0000-0000000000a1:1000",
            TaxPayers.dedupKey(new TaxPayers.Payer.Player(id), 1000));
    Assertions.assertEquals("realty:property_tax:account:5:1000",
            TaxPayers.dedupKey(new TaxPayers.Payer.Account(5, AccountKind.BUSINESS), 1000));
}
```

- [ ] Add to `taxes.yml`, after `exempt-uuids`, and to `TaxSettings` as `@Nullable ExemptAccountTypes` (booleans `business`, `government`, `system`; absent means false, true, true) and `List<String> exemptParties`:

```yaml
# Which kinds of account pay no property tax. A group follows the account it is mapped to.
exempt-account-types:
  business: false
  government: true
  system: true
# Parties that pay no property tax, such as "bus:Acme" or "#42". Players may be listed here too.
exempt-parties: []
```

- [ ] In `onTaxCycle`, before counting, call `FirmClosure.passOn()` and wait up to 60 seconds. Treasury fires this event off the main thread and its Javadoc says handlers may block, so waiting cannot deadlock the region queue. On a timeout, log it and go on: a closed firm's archived account is then skipped with a warning.
- [ ] Group plots by `Payer`. Skip exempt kinds, `exempt-uuids`, `exempt-parties` (resolved each cycle through `PartyResolver`; a name that fails is logged and its owner taxed) and the destination account. Skip an account that is missing, archived or requires authorization, with a warning.
- [ ] Tests: a group and its account counted together; each exempt kind; a firm by name; an unresolvable name; the destination skipped; an old `taxes.yml` without the new keys loads with the defaults.
- [ ] Run `./gradlew :realty-paper:test --tests "*TaxPayersTest" --tests "*TaxesConfigTest"`; expect FAIL; implement; `./gradlew build`.
- [ ] Commit `feat: charge property tax to the account that holds the plot`

---

# PR 5: Buying as an account or group

## Task 20: The buying party in the backend

**Files:** `RealtyBackend`, `RealtyBackendImpl`; test `backend-test/database/PartyPurchaseTest.java` (new)
**Interfaces:** the existing `executeBuy`, `performBid` and `placeOffer` become `default` methods that pass `Party.personal(ctx.requirePlayer())`. The existing `payBid`, `payOffer` and `withdrawOffer`, which take a player's UUID, become `default` methods that pass `ActorContext.player(id, false)` and `Party.personal(id)`.

```java
BuyResult   executeBuy(String region, UUID world, ActorContext ctx, Party buyer, boolean bypassConflict);
BidResult   performBid(String region, UUID world, ActorContext ctx, Party bidder, double amount, boolean bypassConflict);
OfferResult placeOffer(String region, UUID world, ActorContext ctx, Party offerer, double price, boolean bypassConflict);
PayBidResult   payBid(String region, UUID world, ActorContext ctx, Party bidder, double amount);
PayOfferResult payOffer(String region, UUID world, ActorContext ctx, Party offerer, double amount);
WithdrawOfferResult withdrawOffer(String region, UUID world, ActorContext ctx, Party offerer);
```

Each first returns the new case `NotAuthorizedToSpend()` when `!ctx.maySpend(party)`, before any party row is created. `placedBy` is `ctx.requirePlayer()`. "Already the highest bidder" and "already has an offer" compare with `sharesWallet`. An authorizer other than the one who bid may pay.

- [ ] Tests, for an account and for a group: buy, rollback, bid, offer, pay, expire, refund and runner-up. Also: a member, an outsider and an admin with bypass each get `NotAuthorizedToSpend` from all six; a group cannot outbid its own account; the levy bracket counts the firm's plots and not the player's.
- [ ] Run `./gradlew :realty-backend:test --tests "*PartyPurchaseTest"`; expect FAIL; implement; `./gradlew build`.
- [ ] Commit `feat: buy, bid and make offers as a party`

## Task 21: Moving the money

**Files:** `RealtyPaperApi`, `RealtyPaperApiImpl` (`buy`, `handleBuyPayment`, `payBuy`, `reverseBuy`, `payBid`, `payOffer`, `completeSale`); tests `RealtyPaperApiImplTest`, `SaleSettlementTest`
**Interfaces:** each result gains `record NotAuthorizedToSpend(@NotNull Party party)`; the current forms stay as defaults, as in Task 20.

```java
CompletableFuture<BuyResult> buy(WorldGuardRegion region, ActorContext ctx, Party buyer, boolean bypassConflict);
CompletableFuture<PayBidResult> payBid(WorldGuardRegion region, ActorContext ctx, Party bidder, double amount);
CompletableFuture<PayOfferResult> payOffer(WorldGuardRegion region, ActorContext ctx, Party offerer, double amount);
CompletableFuture<RealtyBackend.BidResult> performBid(String region, UUID world, ActorContext ctx, Party bidder, double amount, boolean bypassConflict);
CompletableFuture<RealtyBackend.OfferResult> placeOffer(String region, UUID world, ActorContext ctx, Party offerer, double price, boolean bypassConflict);
CompletableFuture<RealtyBackend.WithdrawOfferResult> withdrawOffer(String region, UUID world, ActorContext ctx, Party offerer);
```

- `getBalance` and `transfer` take the buying party; the initiator is the player.
- `reverseBuy` returns money to the buying party. An account archived between the payment and its reversal is reported for repair by hand, as a failed reversal is now.
- A refund to an archived account stays pending and is retried; the log names the account.

- [ ] Tests: `firmBuys_moneyLeavesTheFirm_playerIsTheInitiator`; `secondFeeTransferFails_everythingIsReturnedToTheFirm`; `firmIsShort_playersOwnMoneyIsUntouched`; `refundToAnArchivedAccount_staysPending`; `firmBuysTheParent_childLandlordsBecomeTheFirm`.
- [ ] Run `./gradlew :realty-paper:test --tests "*RealtyPaperApiImplTest" --tests "*SaleSettlementTest"`; expect FAIL; implement; `./gradlew build`.
- [ ] Commit `feat: pay for a purchase from the buying party's account`

## Task 22: `--as`

**Files:** create `paper/command/util/BuyingParty.java`; modify `BuyCommand`, `AuctionCommandGroup:87-95`, `OfferCommandGroup:68-95`, `messages.yml`, `MessageKeys`; tests `BuyingPartyTest` (new), `BuyCommandTest`
**Interfaces:**

```java
public final class BuyingParty {
    public static @NotNull CommandFlag<String> flag(@NotNull SuggestionProvider<Source> suggestions);   // "as"
    /** Resolves --as and builds the player's context for it, or replies with the refusal. Calls back on the main thread. */
    public void resolve(@NotNull Player player, @Nullable String typed, @NotNull WorldGuardRegion region,
                        @NotNull BiConsumer<ActorContext, Party> onResolved);
}
```

- The region argument of the five auction and offer commands becomes `RegionOrFlagParser.of(...)`; `buy` has it already.
- The context is built with `forRegion(player, false, region, party)`: the buying party must be a candidate, and bypass is always false.
- `plr:<self>` is accepted. Another player is refused with `buy-as.not-another-player`; a party without the right with `buy-as.not-allowed`.
- `BuyCommand.confirmCommand` repeats `--as` with `PartyName.typed()` of the resolved name, so a click cannot change payer even if a name has since become ambiguous.
- Pay or withdraw without `--as`, when the player has no such bid or offer but may spend for a party that has one, replies `buy-as.hint` naming it. Nothing is paid.
- Suggest only accounts and groups the player may spend for.

| Key | Text |
|---|---|
| `buy-as.not-allowed` | Only an authorizer of `<party>` can spend its money. |
| `buy-as.not-another-player` | You cannot buy as another player. |
| `buy-as.hint` | You have none yourself, but `<party>` does. To act for it, add `<example>`. |

- [ ] Tests: the confirm command keeps `--as bus:"Acme Inc."`; `/realty auction bid 100 --as bus:Acme` parses with no region; the hint; each refusal from the shipped `messages.yml`.
- [ ] Run `./gradlew :realty-paper:test --tests "*BuyingPartyTest" --tests "*BuyCommandTest"`; expect FAIL; implement; `./gradlew build`.
- [ ] Commit `feat: add --as to buy, bid, offer and pay`

## Task 23: Answering an account's offer, and the live proof

**Files:** `OfferCommandGroup:83,100`, `listOutboundOffers` and `listInboundOffers` in `RealtyBackend` and the Paper API; new `realty-paper-e2e/src/test/e2e/tests/buy-as.spec.ts`

- `offer accept` and `offer reject` name the offerer. They take a party name now, because an offer may come from `bus:Acme`, and suggest the parties with an open offer on the region.
- The inbox and outbox take `Set<Party>`, filled from `ActorContexts.forEveryParty`, and each row names its party.

- [ ] Tests: accept and reject an account's offer; the inbox of a firm's member; the outbox lists the player's own and the firm's offers.
- [ ] Run `./gradlew :realty-backend:test :realty-paper:test`; expect FAIL; implement; `./gradlew build`.
- [ ] Live: a firm buys a plot and Treasury's ledger shows the firm as payer and the player as initiator; a bid with `--as` expires unpaid in part and is refunded to the firm. Run `LIVE buy-as`.
- [ ] Commit `feat: answer offers made by accounts and groups`

---

# PR 6: Notices, listings and the web

## Task 24: Notices

**Files:** `paper/listener/RegionNotificationListener.java`, `paper/notify/PartyRecipients.java`, `paper/Realty.java:588-655`; tests `RegionNotificationListenerTest`, `PartyRecipientsTest`

- A notice to a seller or buyer goes to `expand(party)` plus `placedBy`, once each. `expand` asks Treasury, so it runs on `dbExec`; the event is fired after returning to the main thread.
- No new notification key is needed: the existing lines name the party.

- [ ] Tests: a firm outbid tells its authorizers and the bidder once each; the bidder is told after leaving the firm; a personal purchase tells the same people as before.
- [ ] Run `./gradlew :realty-paper:test --tests "*RegionNotificationListenerTest" --tests "*PartyRecipientsTest"`; expect FAIL; implement; `./gradlew build`.
- [ ] Commit `feat: tell an account's people about its sales`

## Task 25: Listings and display

**Files:** `RealtyBackendImpl` (`listRegions`, `listOwnedRegions`), `ListCommand`, `InfoCommand`, `HistoryCommand`, search results, sign placeholders; tests `PartyPortfolioTest`, `ListCommandNamesTest`, `HistoryCommandNamesTest`

- `listOwnedRegions` answers for every party kind. `/realty list me` stays personal. Names go through `PartyNames.display(Party)`. The Plan extension still counts players only.

- [ ] Tests: a firm's owned plots are listed and counted; info shows the titleholder's type; history names a firm as buyer.
- [ ] Run `./gradlew :realty-backend:test --tests "*PartyPortfolioTest" :realty-paper:test --tests "*CommandNamesTest"`; expect FAIL; implement; `./gradlew build`.
- [ ] Commit `feat: show accounts and groups as titleholders`

## Task 26: REST, without publishing staff

**Files:** `RegionMembersHandler`, `json/RegionMembersResponse`, `PartyRegionsHandler`, `OwnersLeaderboardHandler`, `realty-web/realty-rest/src/main/resources/openapi.yaml`; tests `RegionMembersEndpointTest` (new), `PartyRegionsEndpointTest`, `OwnersLeaderboardEndpointTest`, `OpenApiConformanceTest`
**Interfaces:** `RegionMembersResponse(Party owners, Party members, List<String> access)`

The handler reads `PlotAccessState` in the query that checks the region is registered. It leaves out `owners.players` when an account holds the title, and every member in `recorded`. It resolves names only for the people left, so a hidden person's name is not even requested. `access` holds entries such as `bus:Acme/Architect`, named through the module, or `bus:#7` when it cannot name the account.

- [ ] Write `accountsPlot_namesNoStaff`, `playersAddedByName_areStillReturned`, `entries_areListedAsTyped` and `staff_neverReachTheNameLookup` against `FakeModule`. Run `./gradlew :realty-web:realty-rest:test --tests "*RegionMembersEndpointTest"`; expect FAIL: the staff are in the response.
- [ ] Implement, update `openapi.yaml`, and cover `owned` for `GET /v1/parties/{kind}/{id}/regions`. Say in the document that clients must read `kind` before parsing `id`.
- [ ] Run `./gradlew build`. Commit `feat: serve accounts as titleholders without publishing their staff`

## Task 27: Explorer

**Files:** in `realty-web/realty-explorer/src`: `api/schema.d.ts` (generated), `screens/region/RegionAccess.tsx`, `screens/owners/OwnersScreen.tsx`, and their tests

- [ ] From `realty-web/realty-explorer`, run `npm run generate:api`.
- [ ] Tests: the access list shows entries; an account's plot says its staff are not shown, rather than "Nobody"; the leaderboard links a firm to its party page.
- [ ] Run `npm test`; expect FAIL; implement; run `npm test`, `npm run typecheck` and `npm run build`. Check both screens in a browser.
- [ ] Commit `feat(explorer): show accounts as owners, and plot access`

## Task 28: Help, documents and the full check

**Files:** `messages.yml:324-350`, `docs/release-notes/<version>.md`, `CLAUDE.md`, the spec

- [ ] Replace the `--group` help lines with `add <name> [region]` and the forms `bus:`, `bus:<firm>/<role>`, `grp:` and `gov:`. Add `--as` and `/realty sync`. Run `grep -rn -- "--group" realty-paper/src`; expect no match.
- [ ] Write the release notes from the spec's "Upgrade" and "Known limitations": V25 and the backup; upgrading `realty-rest` at the same time; `--group` to `grp:`; `exempt-account-types`; the API breaks for developers. An existing `messages.yml` keeps its old help text, so list the keys to copy. The version number is chosen at release; the spec makes this a major one.
- [ ] In `CLAUDE.md`, describe parties as titleholders and buyers, `placedBy`, the three tiers and no bypass for spending, `PlotAccess` and its sync, and `FirmClosure`. Remove `SubregionLandlordUpdater` from `command/util/`.
- [ ] Run `./gradlew build` and every live spec with the economy jars: `firm-staff`, `firm-title`, `plot-access`, `buy-as`, `party-names`, `signs`, `harness`.
- [ ] Upgrade a copy of a real 2.6.0 database and compare the count of titled plots, open offers, part-paid sales and pending refunds before and after.
- [ ] Commit `docs: describe Treasury parties stage 2`

---

## Where each part of the spec is built

| Spec | Tasks |
|---|---|
| 1. Tiers, receiving, conflict | 7, 8, 11, 12 |
| 1. Subregions | 10, 11 |
| 1. When a firm closes | 18, 19 |
| 2. `--as`; titleholder names; plot access; sync | 20–23; 12; 14, 17; 16 |
| 3. V25 and plot access storage | 3–5, 13 |
| 4. Building access, sources, Business | 1, 2, 10, 15, 16 |
| 5. Payments; holding account; fees; tax | 5, 20, 21; 12; 9; 19 |
| 6. Configuration | 12, 16, 19 |
| 7. Notices and display | 23, 24, 25, 28 |
| 8. REST and explorer | 3, 6, 26, 27 |
| 9. Public API | 4–6, 8, 10, 20, 21 |
| 10, 11, 13. Errors, upgrade, testing | in each task; 28 |
