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
