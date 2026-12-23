package io.github.md5sha256.realty.database.maria;

import io.github.md5sha256.realty.database.migration.MigrationStep;
import org.apache.ibatis.datasource.pooled.PooledDataSource;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Properties;
import java.util.logging.Logger;

public final class MariaSchemaMigrator {

    private static final String DRIVER_CLASS = "org.mariadb.jdbc.Driver";

    private static final String BOOTSTRAP_DDL = """
            CREATE TABLE IF NOT EXISTS schema_version
            (
                version     INT          NOT NULL PRIMARY KEY,
                description VARCHAR(255) NOT NULL,
                applied_at  DATETIME     NOT NULL DEFAULT NOW()
            )
            """;

    private static final String SELECT_VERSION = """
            SELECT COALESCE(MAX(version), 0) FROM schema_version
            """;

    private static final String INSERT_VERSION = """
            INSERT INTO schema_version (version, description) VALUES (?, ?)
            """;

    private static final List<MigrationStep> DEFAULT_MIGRATIONS = List.of(
            new MigrationStep(1, "initial schema", "V1__maria_initial_schema.sql"),
            new MigrationStep(2, "region history", "V2__region_history.sql"),
            new MigrationStep(3, "initial schema indexes", "V3__add_indexes.sql"),
            new MigrationStep(4, "realty signs", "V4__realty_signs.sql"),
            new MigrationStep(5, "missing unrent event", "V5__add_unrent_event_type.sql"),
            new MigrationStep(6, "freehold accepting offers", "V6__freehold_accepting_offers.sql"),
            new MigrationStep(7, "lease end date", "V7__lease_end_date.sql"),
            new MigrationStep(8, "leasehold rename", "V8__leasehold_rename.sql"),
            new MigrationStep(9, "clear dates without tenant", "V9__clear_dates_no_tenant.sql"),
            new MigrationStep(10, "set unset history events", "V10__set_unset_history_events.sql"),
            new MigrationStep(11, "leasehold set price history", "V11__leasehold_set_price_history.sql"),
            new MigrationStep(12, "region tags", "V12__region_tags.sql"),
            new MigrationStep(13, "lease lifecycle", "V13__lease_lifecycle.sql"),
            new MigrationStep(14, "leasehold accepting tenants", "V14__leasehold_accepting_tenants.sql"),
            new MigrationStep(15, "repair null extension counts", "V15__repair_null_extension_counts.sql"),
            new MigrationStep(16, "realty worlds", "V16__realty_worlds.sql"),
            new MigrationStep(17, "region schematics", "V17__realty_schematics.sql"),
            new MigrationStep(18, "purge worldedit schematics", "V18__purge_worldedit_schematics.sql"),
            new MigrationStep(19, "parties", "V19__parties.sql"),
            new MigrationStep(20, "offers off by default", "V20__offers_off_by_default.sql"),
            new MigrationStep(21, "sale fees", "V21__sale_fees.sql"),
            new MigrationStep(22, "lease delete when vacant", "V22__lease_delete_when_vacant.sql"),
            new MigrationStep(23, "contract region cascade", "V23__contract_region_cascade.sql"),
            new MigrationStep(24, "region tag world", "V24__region_tag_world.sql"),
            new MigrationStep(25, "titleholder and buyer parties", "V25__titleholder_and_buyer_parties.sql")
    );

    private MariaSchemaMigrator() {
    }

    public static @NotNull List<MigrationStep> defaultMigrations() {
        return DEFAULT_MIGRATIONS;
    }

    public static void migrate(
            @NotNull String jdbcUrl,
            @NotNull String username,
            @NotNull String password,
            @NotNull Path baseResourceDir,
            @NotNull List<MigrationStep> steps,
            @NotNull Logger logger
    ) throws IOException, SQLException {
        Properties props = new Properties();
        props.setProperty("user", username);
        props.setProperty("password", password);
        props.setProperty("allowMultiQueries", "true");
        PooledDataSource dataSource = new PooledDataSource(DRIVER_CLASS, jdbcUrl, props);
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try (Statement statement = connection.createStatement()) {
                statement.execute(BOOTSTRAP_DDL);
            }
            connection.commit();

            int currentVersion;
            try (Statement statement = connection.createStatement();
                 ResultSet rs = statement.executeQuery(SELECT_VERSION)) {
                rs.next();
                currentVersion = rs.getInt(1);
            }

            int maxSupportedVersion = steps.stream()
                    .mapToInt(MigrationStep::version)
                    .max()
                    .orElse(0);
            if (currentVersion > maxSupportedVersion) {
                throw new SQLException(
                        "Database schema version " + currentVersion
                                + " is newer than the maximum supported version "
                                + maxSupportedVersion
                                + ". Please update the plugin."
                );
            }

            for (MigrationStep step : steps) {
                if (step.version() <= currentVersion) {
                    continue;
                }
                String resourcePath = baseResourceDir.resolve(step.resourcePath()).toString().replace('\\', '/');
                String sql = loadResource(resourcePath);
                try (Statement statement = connection.createStatement()) {
                    statement.execute(sql);
                    // Drain all results to surface errors from multi-statement batches.
                    // With allowMultiQueries=true, execute() only returns the first
                    // statement's result; errors from subsequent statements are hidden
                    // unless we iterate through getMoreResults().
                    while (statement.getMoreResults() || statement.getUpdateCount() != -1) {
                        // iterate until exhausted
                    }
                }
                try (PreparedStatement ps = connection.prepareStatement(INSERT_VERSION)) {
                    ps.setInt(1, step.version());
                    ps.setString(2, step.description());
                    ps.executeUpdate();
                }
                connection.commit();
                logger.info("Applied migration V" + step.version() + ": " + step.description());
            }
        } finally {
            dataSource.forceCloseAll();
        }
    }

    private static @NotNull String loadResource(@NotNull String resourcePath) throws IOException {
        try (InputStream is = MariaSchemaMigrator.class.getClassLoader().getResourceAsStream(resourcePath)) {
            if (is == null) {
                throw new IOException("Migration resource not found: " + resourcePath);
            }
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
