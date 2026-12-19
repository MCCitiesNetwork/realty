# Tech Context: Realty

## Platform & Language
- Paper: the plugin declares `api-version: 26.1.2` and is run on Paper **26.3**; compiled against
  `paper-api 26.1.2`.
- **Java 25** toolchain (`targetJavaVersion` in `buildSrc/src/main/kotlin/realty-conventions.gradle.kts`).
- Plugin main: `io.github.md5sha256.realty.Realty` (`paper-plugin.yml`). Version set in
  `realty-conventions.gradle.kts` (`2.5.1-SNAPSHOT` on `main`; a release passes `releaseVersion`).

## Build (Gradle, Kotlin DSL)
- Multi-module (see `systemPatterns.md`); shared conventions in `buildSrc`, group
  `io.github.md5sha256`.
- Every shaded library is relocated under `io.github.md5sha256.realty.libraries.*` by the
  `realty-shared-relocation` convention plugin, which `realty-paper` and every module apply.
- Output: `realty-paper/build/libs/*-all.jar`, plus separate jars for each adapter module, the
  Plan extension and `realty-web-dist`.
- Commands: `./gradlew shadowJar`, `./gradlew runServer` (starts the dev MariaDB first),
  `./gradlew test`, `./gradlew :realty-paper-e2e:plugwrightTestLocal` (live server).
- `realty-backend-api`, `realty-backend` and `realty-paper-api` are published to
  `https://maven.minecraftcitiesnetwork.com` (`/releases`, `/snapshots`).

## Runtime dependencies (compileOnly / server-provided)
- **WorldGuard 7.0.20** and **WorldEdit 7.4.6** (required; WorldEdit's clipboard API backs
  schematic capture, FAWE works too).
- **Economy**: Hibernia Treasury (`io.paradaux:treasury-api`, preferred) **or** Vault (fallback).
  The plugin disables itself if neither is present.
- **EssentialsX** (optional, via `essentials-adapter`; `realty-paper` does not compile against it,
  but the `Essentials` softdepend with `join-classpath: true` stays in `paper-plugin.yml`).
- **PlayerNotifications 1.5.0+** (optional, via `player-notifications-adapter`).
- **Plan 5.x** (optional, `realty-paper-plan-extension`).
- **plugin-infrastructure** (MCCitiesNetwork library, `realty-paper` only): module system, date
  formatting, duration parsing, Configurate serializers, messages.

## Persistence
- MariaDB via the MariaDB JDBC driver and MyBatis (annotation mappers, text-block SQL).
- Connection settings in `database.yml` (Configurate `DatabaseSettings`).
- Schema created and upgraded by `MariaSchemaMigrator` from `sql/migrations/V1…V24`, tracked in a
  `schema_version` table. A new migration must be registered in `DEFAULT_MIGRATIONS`.
- SQLite (relocated) backs only the SquirrelId username cache.
- Region schematics are stored one row per region (`RealtySchematic`, `LONGBLOB`) in Realty's own
  capture format.

## Configuration files (Configurate YAML)
Each ships a reference copy at `defaults/default-<name>.yml`, rewritten on every start.
- `settings.yml`: default parties (`default-freehold-authority`, `default-leasehold-landlord`, and
  optionally `default-freehold-titleholder` and `escrow`), `account-managers`, `date-format`,
  `profile-reapply-per-tick`, subregion settings (min volume, tag blacklist, wand material),
  `offer-payment-duration-seconds`, `lease-termination-notice-seconds`,
  `teleportation-starting-height`, and the schematic capture cooldown, volume cap and per-tick
  budget.
- `database.yml`: `DatabaseSettings`.
- `messages.yml`: MiniMessage templates (`MessageContainer` / `MessageKeys`).
- `profiles.yml`: per-`RegionState` WG flags and sign profiles (global and grouped).
- `region-tags.yml`: tag definitions with optional permission nodes.
- `fees.yml`: levies (rules, tiers, recipients).
- `taxes.yml`: `TaxSettings` (enabled, government account, exemptions, formula rules).

## Economy detail
- `EconomyProvider` with `TreasuryEconomyProvider` and `VaultEconomyProvider`; `PaymentResult` is
  `Success` | `Failure(message)`.
- `PartyWallets` finds the Treasury account a `Party` pays from and into: a personal party always
  uses the player's PERSONAL account; an account or group party uses the account it names, only
  while it is present, not archived, of the stored kind and not requiring authorization.
- `HoldingAccount`: with Treasury, Realty's own SYSTEM account with overdraft off; with Vault, the
  `escrow` player from `settings.yml`. `HoldingWatch` pauses payment deadlines while it is unusable.
- Treasury ledger source is `plugin_system=realty-auction` for bid instalments and auction
  payouts, `realty` for everything else. Vault cannot record a source.
- Property tax: `PropertyTaxListener` hooks Treasury's daily tax cycle; a small formula engine
  evaluates a per-owner formula over plot count with tag-matched overrides.

## Testing
- JUnit 5. Backend integration tests extend `AbstractDatabaseTest` (MariaDB Testcontainer, Docker
  required), run migrations and truncate tables per test.
- Concurrency tests (`ConcurrencyTest`) race pairs with a `CyclicBarrier` / virtual threads under
  `@RepeatedTest`, treating deadlocks and lock rejections as valid outcomes.
- Paper-layer tests use Mockito with same-thread executor stubs.
- About 2,070 annotated test methods: backend ~714, paper ~794, paper-api ~63, adapters ~172,
  realty-rest ~331.
- **Live-server tests** (`realty-paper-e2e`): a real Paper server with mineflayer bots driven by
  plugwright, a throwaway MariaDB on port 3317 and an `rte` RCON companion plugin. Never part of
  `build`; manual "Live-server tests" workflow in CI.

## Notable libraries
Incendo Cloud (commands), Adventure / MiniMessage (text), Configurate (config), MyBatis (SQL),
SquirrelId (UUID↔name), Javalin (query-service, relocated), React + Vite (explorer).
