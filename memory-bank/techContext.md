# Tech Context: Realty

## Platform & Language
- PaperMC API **1.21.8** (`api-version: 1.21.8`), **Java 21** toolchain.
- Plugin main: `io.github.md5sha256.realty.Realty` (`paper-plugin.yml`). Version **1.3.2**.

## Build (Gradle, Kotlin DSL)
- Multi-module (see `systemPatterns.md`); shared conventions in `buildSrc` (`realty-conventions.gradle.kts`), group `io.github.md5sha256`.
- ShadowJar embeds + relocates transitive deps under `io.github.md5sha256.realty.libraries.*` (MariaDB driver, MyBatis, Configurate, SnakeYAML, geantyref, Incendo Cloud, SquirrelId, SQLite, JetBrains annotations).
- Output: `realty-paper-<ver>-all.jar` (plus optional `realty-areashop-importer` and `realty-paper-plan-extension` jars).
- Commands: `./gradlew shadowJar`, `./gradlew runServer`, `./gradlew test`.

## Runtime dependencies (compileOnly / server-provided)
- **WorldGuard 7.0.15** (required).
- **Economy** — Treasury API 2.0.0 (preferred at runtime) **or** Vault API 1.7 (fallback). Plugin disables if neither is present.
- **EssentialsX 2.21.2** (optional — notification mail via the `essentials-adapter` module; `realty-paper` does not compile against it, but the `Essentials` softdepend with `join-classpath: true` stays in `paper-plugin.yml` so the module's `URLClassLoader` can resolve EssX types).
- **Plan 5.x** (optional — analytics extension module).
- **AreaShop** (optional — importer module).

## Persistence
- MariaDB via MariaDB JDBC driver + MyBatis (annotation mappers, text-block SQL).
- Connection settings from Configurate `DatabaseSettings` (`url`, `username`, `password`).
- Schema created/upgraded by `MariaSchemaMigrator` from versioned SQL migrations (`sql/migrations/V1…Vn`), tracked in a `schema_version` table.
- SQLite (relocated) is used only for the SquirrelId username cache (`plugins/Realty/profiles.sqlite`).

## Configuration files (Configurate YAML)
- `settings.yml` — `Settings` (default freehold/leasehold authority + title-holder UUIDs, date format, `profile-reapply-per-tick`, `subregion-min-volume`, `offer-payment-duration-seconds`, subregion tag blacklist) and the `database` block (`DatabaseSettings`).
- `messages.yml` — MiniMessage templates (`MessageContainer` / `MessageKeys`).
- region profiles config — per-`RegionState` WG flags + sign profiles (global + grouped).
- region tags config — custom tag definitions with optional permission nodes.
- taxes config — `TaxSettings` (enabled, government account, exemptions, formula rules with tag matching, default formula).

## Economy detail
- `TreasuryEconomyProvider` — resolves recipient by account priority (government > personal > business), normalises to 2 dp, writes ledger messages; routes government landlord/authority income to government accounts.
- `VaultEconomyProvider` — withdraw payer then deposit recipient, rollback on deposit failure; no ledger metadata.
- Property tax — `PropertyTaxListener` hooks Treasury's daily tax cycle; `PropertyTaxPolicy` + a small tax-formula engine evaluate a per-owner formula over plot count with tag-matched overrides.

## Testing
- JUnit 5. Backend integration tests extend `AbstractDatabaseTest`, which starts a **MariaDB 11.7 Testcontainer** (Docker required), runs migrations, and truncates tables per test for isolation.
- Concurrency tests use a `CyclicBarrier` / virtual-thread `racePair` harness with `@RepeatedTest`, treating DB deadlock / lock rejections as valid outcomes.
- Paper-layer tests use Mockito with same-thread executor stubs and static Bukkit/WorldGuard mocks.
- Suite size ≈ **313** test invocations (≈231 backend incl. concurrency repeats, ≈82 paper). **Backend tests require a running Docker daemon.**

## Notable libraries
Incendo Cloud (commands), Adventure / MiniMessage (text), Configurate (config), MyBatis (SQL), SquirrelId (UUID↔name), Byte Buddy agent (Mockito in tests).
