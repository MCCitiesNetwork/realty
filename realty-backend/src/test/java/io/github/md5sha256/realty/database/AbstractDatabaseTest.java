package io.github.md5sha256.realty.database;

import io.github.md5sha256.realty.DatabaseSettings;
import io.github.md5sha256.realty.api.LevyCatalog;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.database.maria.MariaDatabase;
import io.github.md5sha256.realty.database.maria.MariaSchemaMigrator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.testcontainers.mariadb.MariaDBContainer;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

abstract class AbstractDatabaseTest {

    private static final String ROOT_PASSWORD = "rootpass";

    protected static final MariaDBContainer CONTAINER = new MariaDBContainer("mariadb:11.7")
            .withEnv("MARIADB_ROOT_PASSWORD", ROOT_PASSWORD);

    static {
        CONTAINER.start();
    }

    protected static Database database;
    protected static RealtyBackend logic;

    /** The levies {@link #logic} reads; a test may replace it, and each test starts with none. */
    protected static volatile LevyCatalog levies = LevyCatalog.EMPTY;

    /** Whether {@link #logic} sees a holding account; a test may clear it, and each test starts with one. */
    protected static volatile boolean holdingAvailable = true;

    private static volatile boolean migrated;

    /**
     * Turns offers on for a freehold. A new freehold refuses offers, so a test that places one
     * opens the freehold first.
     */
    protected static void openToOffers(String regionId, UUID worldId) {
        try (SqlSessionWrapper wrapper = database.openSession()) {
            if (wrapper.freeholdContractMapper().updateAcceptingOffersByRegion(regionId, worldId, true) != 1) {
                throw new IllegalStateException("No freehold for " + regionId);
            }
            wrapper.session().commit();
        }
    }

    /** The player's party id, created in this session if absent. */
    protected static int partyId(SqlSessionWrapper wrapper, UUID player) {
        return wrapper.partyMapper().findOrInsert(Party.personal(player));
    }

    /** The player's party id, created if absent, in a session of its own. */
    protected static int partyId(UUID player) {
        try (SqlSessionWrapper wrapper = database.openSession()) {
            int partyId = partyId(wrapper, player);
            wrapper.session().commit(true);
            return partyId;
        }
    }

    /**
     * Pays towards a won auction as the Paper plugin does when the money moves: the instalment
     * {@link RealtyBackend#payBid} counts as pending is confirmed at once.
     */
    protected static RealtyBackend.PayBidResult payBidConfirmed(String regionId, UUID worldId, UUID bidderId,
                                                                double amount) {
        RealtyBackend.PayBidResult result = logic.payBid(regionId, worldId, bidderId, amount);
        Boolean oldRules = switch (result) {
            case RealtyBackend.PayBidResult.Success success -> success.oldRules();
            case RealtyBackend.PayBidResult.FullyPaid fullyPaid -> fullyPaid.oldRules();
            default -> null;
        };
        if (oldRules != null) {
            if (!logic.confirmPayBid(regionId, worldId, Party.personal(bidderId), bidderId, amount, oldRules)) {
                throw new IllegalStateException("the instalment just counted could not be confirmed");
            }
        }
        return result;
    }

    /** As {@link #payBidConfirmed}, for an accepted offer. */
    protected static RealtyBackend.PayOfferResult payOfferConfirmed(String regionId, UUID worldId, UUID offererId,
                                                                    double amount) {
        RealtyBackend.PayOfferResult result = logic.payOffer(regionId, worldId, offererId, amount);
        Boolean oldRules = switch (result) {
            case RealtyBackend.PayOfferResult.Success success -> success.oldRules();
            case RealtyBackend.PayOfferResult.FullyPaid fullyPaid -> fullyPaid.oldRules();
            default -> null;
        };
        if (oldRules != null) {
            if (!logic.confirmPayOffer(regionId, worldId, Party.personal(offererId), offererId, amount, oldRules)) {
                throw new IllegalStateException("the instalment just counted could not be confirmed");
            }
        }
        return result;
    }

    @BeforeAll
    static void initDatabase() throws IOException, SQLException {
        if (!migrated) {
            // Run migrations as root to avoid privilege issues with ALTER/CHECK constraints
            String baseJdbcUrl = CONTAINER.getJdbcUrl();
            MariaSchemaMigrator.migrate(baseJdbcUrl, "root", ROOT_PASSWORD,
                    Path.of("sql/migrations"), MariaSchemaMigrator.defaultMigrations(), Logger.getLogger("test"));
            migrated = true;
        }

        String jdbcUrl = CONTAINER.getJdbcUrl();
        // MariaDatabase prepends "jdbc:" to settings.url(), so strip the jdbc: prefix
        String url = jdbcUrl.substring("jdbc:".length());
        DatabaseSettings settings = new DatabaseSettings(url, CONTAINER.getUsername(), CONTAINER.getPassword());
        database = new MariaDatabase(settings, Logger.getLogger("test"));
        logic = new RealtyBackendImpl(database,
                party -> CompletableFuture.completedFuture(party instanceof Party.Personal personal
                        ? personal.playerUuid().toString() : party.toString()),
                java.time.LocalDateTime::toString, () -> 86400, () -> levies, () -> holdingAvailable,
                Logger.getLogger("test"));
    }

    private static String truncateUrl;

    @BeforeEach
    void truncateTables() throws SQLException {
        levies = LevyCatalog.EMPTY;
        holdingAvailable = true;
        if (truncateUrl == null) {
            String baseJdbcUrl = CONTAINER.getJdbcUrl();
            truncateUrl = baseJdbcUrl + (baseJdbcUrl.contains("?") ? "&" : "?") + "allowMultiQueries=true";
        }
        try (Connection conn = DriverManager.getConnection(truncateUrl, "root", ROOT_PASSWORD);
             Statement stmt = conn.createStatement()) {
            stmt.execute("""
                    SET FOREIGN_KEY_CHECKS = 0;
                    TRUNCATE TABLE PlotAccess;
                    TRUNCATE TABLE PlotAccessMember;
                    TRUNCATE TABLE SaleFee;
                    TRUNCATE TABLE PendingRefund;
                    TRUNCATE TABLE RegionFee;
                    TRUNCATE TABLE RegionLevy;
                    TRUNCATE TABLE AuthorityLevy;
                    TRUNCATE TABLE RealtySchematic;
                    TRUNCATE TABLE RealtyWorld;
                    TRUNCATE TABLE RealtySign;
                    TRUNCATE TABLE AgentHistory;
                    TRUNCATE TABLE FreeholdHistory;
                    TRUNCATE TABLE LeaseholdHistory;
                    TRUNCATE TABLE FreeholdContractAgentInvite;
                    TRUNCATE TABLE FreeholdContractBidPayment;
                    TRUNCATE TABLE FreeholdContractBid;
                    TRUNCATE TABLE FreeholdContractOfferPayment;
                    TRUNCATE TABLE FreeholdContractOffer;
                    TRUNCATE TABLE FreeholdContractSanctionedAuctioneers;
                    TRUNCATE TABLE FreeholdContractAuction;
                    TRUNCATE TABLE LeaseholdModification;
                    TRUNCATE TABLE LeaseholdContract;
                    TRUNCATE TABLE FreeholdContract;
                    TRUNCATE TABLE Contract;
                    TRUNCATE TABLE RegionTag;
                    TRUNCATE TABLE RealtyRegion;
                    TRUNCATE TABLE GroupParty;
                    TRUNCATE TABLE AccountParty;
                    TRUNCATE TABLE PersonalParty;
                    TRUNCATE TABLE Party;
                    SET FOREIGN_KEY_CHECKS = 1;
                    """);
        }
    }
}
