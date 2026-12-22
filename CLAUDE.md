# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

Realty is a PaperMC 26.1.2 plugin that wraps WorldGuard regions with a real estate economy system (buy, sell, rent, auction, offers) using a Treasury or Vault economy provider for payments and MariaDB for persistence.

## Build Commands

```bash
./gradlew shadowJar      # Build shaded plugin JAR (output in build/libs/)
./gradlew runServer       # Launch local Paper 26.1.2 test server (starts the dev DB first)
./gradlew startDevDb      # Start the dev MariaDB (compose.dev.yml) + write run/ database.yml
./gradlew stopDevDb       # Stop the dev MariaDB, keeping its data
./gradlew resetDevDb      # Stop it and DELETE its volume (schema rebuilds on next enable)
./gradlew test            # Run tests (JUnit 5)
./gradlew :realty-paper-e2e:plugwrightTestLocal   # Live-server tests: real Paper + bots (needs Docker and Node)
```

Java 25 is required (toolchain configured in buildSrc/src/main/kotlin/realty-conventions.gradle.kts) -- Paper 26.x ships Java 25 class files.

Multi-module Gradle project (dependency direction: `realty-paper` → `realty-paper-api` → `realty-backend` → `realty-backend-api`):

- **`realty-backend-api`** — Domain API. The `RealtyBackend` interface plus its sealed result types, immutable entity records, and enums (`RegionState`, `HistoryEventType`), `User`, and formatters. Contracts are **freehold** (`FreeholdContract*`) and **leasehold** (`LeaseholdContract*`); a region is wrapped via `RealtyRegion`.
- **`realty-backend`** — Persistence + business logic: `RealtyBackendImpl`, MyBatis mappers, `SqlSessionWrapper`, schema migrations, Configurate `DatabaseSettings`.
- **`realty-paper-api`** — Paper-facing API: `RealtyPaperApi`, `ExecutorState`, `WorldGuardRegion`, `RegionProfileService`, sign abstractions, `RealtyNotificationEvent`.
- **`realty-paper`** — The plugin: `Realty` entry point, commands, listeners, economy providers, localisation, tax, `RealtyPaperApiImpl`.
- **`realty-areashop-importer`**, **`realty-paper-plan-extension`** — optional companion plugins.
  `realty-areashop-importer` is commented out of `settings.gradle.kts`: it does not compile
  against the current AreaShop dependency. Its source stays in the tree, but it is not part of
  the build, so `./gradlew build` does not cover it.
- **`realty-paper-adapters/chat-adapter`**, **`realty-paper-adapters/essentials-adapter`**, **`realty-paper-adapters/player-notifications-adapter`** — notification delivery modules, loaded by `ModuleLifecycleManager`. **`realty-paper-adapters/query-service`** is also loaded by `ModuleLifecycleManager` but is not a notification-delivery module — it serves live WorldGuard geometry and player names to `realty-rest` over a private HTTP endpoint. None are bundled in the plugin jar: each is published separately and the operator installs the ones they want into `plugins/Realty/modules`.

- **`realty-paper-e2e`** — live-server tests, never shipped. Its jar is a test-only companion plugin
  (`RealtyE2E`, the `rte` RCON hooks) and `src/test/e2e` holds plugwright specs driven by bots.
  See "Live-server tests" below.

Within `realty-paper`:

- **`command/`** — **Incendo Cloud** command beans (sender type `org.incendo.cloud.paper.util.sender.Source`). Each implements `CustomCommandBean` (or `CustomCommandBean.Single`); command groups (e.g. `AuctionCommandGroup`, `OfferCommandGroup`, `SetCommandGroup`) return multiple subcommands. (There is no `RealtyCommandBean`.)
- **`command/util/`** — Shared argument types (`WorldGuardRegionResolver`, `DurationParser`/`DurationParserUtil`, `NamedAuthorityParser`, `PartyArguments`, `BuyingParty` for `--as`).
- **`economy/`** — `EconomyProvider` with `TreasuryEconomyProvider` (preferred) and `VaultEconomyProvider` (fallback).

Within `realty-backend`:

- **`database/`** — MyBatis-based persistence. `SqlSessionWrapper` provides typed mapper access.
- **`database/entity/`** — Immutable Java record entities mapping 1:1 to DB tables.
- **`database/mapper/`** — Base CRUD mapper interfaces (method signatures only, no SQL).
- **`database/maria/mapper/`** — MariaDB-specific MyBatis implementations with `@Select`/`@Insert`/`@Update`/`@Delete` annotations.

## Live-server tests

`realty-paper-e2e` runs a real Paper 26.3 server with Realty, WorldGuard, WorldEdit, EssentialsX and Vault
against a throwaway MariaDB (`realty-paper-e2e/compose.e2e.yml`, port 3317, performance schema on), and
drives it with mineflayer bots through plugwright. The layout is pocketshulker's.

```bash
./gradlew :realty-paper-e2e:plugwrightTestLocal                       # every spec
./gradlew :realty-paper-e2e:plugwrightTestLocal -PtestFiles=signs     # one file
./gradlew :realty-paper-e2e:plugwrightTestLocal -PrealtyJar=<path>    # against another Realty build
./gradlew :realty-paper-e2e:plugwrightRunServerLocal                  # the server alone
```

Never part of `build`: it downloads a server and its plugins and takes minutes. In CI it is the
manual "Live-server tests" workflow. Things that are not obvious:

- The companion sets regions and signs up through `RealtyPaperApi`, and reports only what the world
  and the database show. Work that finishes later is started by one `rte` command and read back
  with `rte await <key>`, because RCON returns only what a command says while it runs.
- Firm, account and `--as` specs need Treasury and Business: pass
  `-PeconomyDir=<folder of hibernia-economy jars>`. `buy-as` waits for a real expiry, so it also
  needs `TEST_TIMEOUT=240000` in the environment.
- The specs count Realty's chunk sign queries, and the rows they read, from
  `performance_schema.events_statements_summary_by_digest`.
- Bots speak 26.1 and ViaVersion/ViaBackwards translate; `plugins/bots-26-1.ts` sends the
  `tick_end` 26.3 requires. The build pins Paper build 273 by sha256 and turns the whitelist off.
- The database is deleted after every `plugwrightTestLocal`, but the world in
  `src/test/e2e/generated` is kept; specs must not rely on a fresh world.
- `-PrealtyJar` is how to show a spec catches what it claims: run it against a build without the
  change and watch it fail.

## Code Style Rules

**SQL in MyBatis mappers:** Always use Java text block multiline strings (`"""`) for SQL. Never use single-line strings or `+` concatenation.

```java
@Select("""
        SELECT col1, col2
        FROM MyTable
        WHERE col1 = #{param}
        """)
```

**Imports:** Never use wildcard imports or static imports. All imports must be explicit single-class imports. Use `Assertions.assertEquals(...)` not static-imported `assertEquals(...)`.

## Config File Rules

**Every operator-editable config file must ship a regenerated reference copy.** Alongside the live
file the operator edits, write an untouched copy of the bundled default to `defaults/default-<name>.yml`
in the same data folder, and rewrite it on **every** start -- not only when it is missing.

The two files have opposite rules, and that is the whole point:

| File | Written | Read back | On upgrade |
|---|---|---|---|
| `<name>.yml` (live) | seeded once, when absent | yes, this is the config | left alone -- it is the operator's |
| `defaults/default-<name>.yml` | overwritten every start | never | always current |

**Why:** an operator upgrading has no other way to see what a new version added or changed. Their own
file is never rewritten (correctly -- it holds their edits), so without a reference copy the new keys
are invisible and the only recourse is reading the source. A reference copy left over from an older
version is worse than none, because it answers "what does a current file look like?" wrongly, which is
why it is rewritten unconditionally rather than seeded.

Realty core does this in `onLoad` via `copyResourceTemplate`; the adapters do it in their own
`read` via `writeReferenceCopy` (`AdapterConfig`, `EssentialsAdapterConfig`). Any new config file follows the same pattern, and the
reference copy must itself parse -- if it would not start, it documents a lie.

## Key Integrations

- **WorldGuard** — Realty regions wrap WG regions (identified by world UUID + WG region ID). Ownership changes must sync to WG member/owner lists.
- **Vault** — Economy integration for payments/balance checks.
- **Business** — a firm's staff, read through `FirmStaff`. Business enables after Realty, so its API
  is looked up on each use and never named before `isPluginEnabled("Business")`: the JVM remembers a
  class it failed to find.
- **Configurate** — YAML configuration (DatabaseSettings is a `@ConfigSerializable` record).
- **Brigadier** — Native Paper command framework. Commands use `WorldGuardRegionResolver` which supports both explicit region argument and player-location fallback.

## Dependencies (shaded via Shadow)

Configurate YAML, MyBatis, and MariaDB JDBC are shaded and relocated under `io.github.md5sha256.realty.libraries`. Paper API, VaultAPI, and WorldGuard are compileOnly.

Every library `realty-paper` shades (plugin-infrastructure included) is relocated by the `realty-shared-relocation` convention plugin in `buildSrc`, which `realty-paper` **and every module** apply; `realty-paper` declares no relocations of its own. Module jars reference those types without bundling them and load into this plugin's class loader, so both sides must apply the identical rule — Shadow rewrites each module's own references (string constants included). A module built outside this repo must copy the relocation or it fails with `NoClassDefFoundError`. Because `buildSrc` puts Shadow on the classpath, projects apply `id("com.gradleup.shadow")` **without a version**.

`realty-paper` does not compile against EssentialsX — the `essentials-adapter` module does. The
`Essentials` softdepend with `join-classpath: true` stays in `paper-plugin.yml` regardless:
module jars load through a `URLClassLoader` parented to Realty's class loader, so that entry is
what makes EssX types resolvable inside the adapter.

## Shared infrastructure (plugin-infrastructure)

**`plugin-infrastructure` is a `realty-paper` dependency only.** Its module system imports the Paper
API, so the backend layers (`realty-backend`, `realty-backend-api`) must not depend on it — they keep
their own `CurrencyFormatter`, `MigrationStep` and `MariaSchemaMigrator`.

Paper-side utilities that used to live here now come from the library; do not reintroduce local copies.

| Use | Class |
|---|---|
| Date formatting | `com.minecraftcitiesnetwork.pluginInfrastructure.util.DateFormatter` |
| Duration parsing | `...pluginInfrastructure.util.DurationParserUtil` |
| Configurate serializers | `...pluginInfrastructure.configurate.ComponentSerializer`, `SimpleDateFormatSerializer` |
| Messages | `io.github.md5sha256.realty.localisation.MessageContainer` extends the infrastructure one, adding only `deserializeRaw` |
| Currency formatting | `io.github.md5sha256.realty.api.CurrencyFormatter` — **stays local**, the backend uses it |

## Modules

`Realty` owns a `ModuleLifecycleManager<Realty>` over `plugins/Realty/modules`. Modules start last in
`onEnable` (after services, commands and listeners) and stop first in `onDisable`. `/realty module list`
and `/realty module reload <module>` marshal onto the main thread — the manager is not thread-safe —
and `/realty reload` refreshes every reloadable module. A module reload is a config refresh, not a jar
swap. Module jars see the *relocated* Configurate, so they should not depend on `org.spongepowered`
themselves. `ModuleLoader` reads a module's manifest from `module-manifest.yml` at the jar root —
that filename, not any other, is what a module jar must ship. `realty-paper` exposes
`plugin-infrastructure` as `implementation`, not `api`, so each adapter subproject under
`realty-paper-adapters/` needs its own `compileOnly` on it.

`player-notifications-adapter` does **not** configure notification categories. Since 1.5.0 the category
set is the `RealtyCategory` enum: five categories (`realty.agent`, `realty.auction`, `realty.offer`,
`realty.lease`, `realty.general`), each registered with PlayerNotifications as both a category and the
single `dataType` it claims, and each holding the Realty message keys that route to it. Categories are
managed in **PlayerNotifications**: it writes every code-registered category into its generated
`categories-defaults.yml`, and an operator copies the blocks they want into PN's own `categories.yml`,
where a label, description or regrouping overrides what the enum registered.

Each data type is also given a display name via `NotificationDataTypeRegistry.registerDisplayName`,
set to the same label. Without one PN title-cases the registry key, so the preference screens would
read "Realty.auction". Like the label it is only a default — PN's `type-names.yml` overrides it, and
may use MiniMessage colour these plain labels do not. It is keyed by data type rather than by payload
class, so it is *not* swept up by the `unregisterPayloadMapping` cascade and teardown drops it
explicitly.

Three consequences worth knowing. The registration happens from Realty's `onEnable`, long after PN built
its merged category snapshot — that works only because PN's `NotificationCategoryRegistry` fires
`addChangeListener` on every mutation and PN rebuilds. The rendered notification title is the enum's
label, not the operator's override, because the merged label lives in PN's core rather than on its API;
that is PN's to solve, and this module follows rather than growing a title config of its own. And there
is no per-category priority: everything enqueues at 0, since ordering the inbox is PN's job now.

`RealtyCategoryTest` asserts the enum covers every `notification.*` key in `realty-paper`'s
`messages.yml`, in both directions — a new notification key fails the build until it is given a
deliberate category rather than silently falling back to `realty.general`.

The module's own `config.yml` holds only `expiry-days`. Row titles live in a separate `titles.yml`
(`TitleConfig`), which the module seeds on first start with every message key at its compiled title:
a key present there wins, a key absent falls back to `RealtyCategory.titleFor`, so a key a newer
Realty adds keeps working at its new default and deleting a line restores it. Values are MiniMessage;
a blank one falls back rather than rendering an unreadable empty row. Message keys are dotted, so the
path separator is neutralised before the document is loaded — `YamlConfiguration.loadConfiguration`
would otherwise nest them under a `notification` section. `RealtyCategoryTest` asserts the bundled
file and the enum claim the same keys at the same titles, in both directions.

An upgrader's obsolete `categories.yml` is left
on disk untouched and logged at `INFO` as no longer read: it holds the grouping they meant, which is
exactly what they need in front of them while re-entering it in PN.

`essentials-adapter` has a `config.yml` with `notifications-enabled` (default true) gating only mail
delivery — the teleport-safety `SafeBlockPredicate` it installs is a correctness fix, not a delivery
channel, and applies regardless.

The plugin jar ships no modules. `chat-adapter`, `essentials-adapter` and `player-notifications-adapter` are published
as separate jars and the operator drops the ones they want into `plugins/Realty/modules`; `startModules()`
warns at `WARNING` when no delivery module is installed. `runServer` still stages all four into
`run/plugins/Realty/modules` as a dev convenience only — that is unrelated to what gets shipped.

`query-service` is the in-server half of the REST seam (spec:
`docs/superpowers/specs/2026-09-02-realty-query-service-design.md`). It embeds Javalin, **relocated**
under `io.github.md5sha256.realty.adapter.query.libraries` because the module class loader's parent
chain can resolve classes from other plugins' jars; `slf4j-api` is deliberately not shaded so it binds
to Paper's Log4j. Geometry is read live on the main thread via `MainThreadRegionSource` (there is
no WorldGuard lifecycle event to keep a projection correct); names go through
`RealtyPaperApi.playerNameService()`, the `PlayerNameService` in `realty-paper-api` that wraps
`SquirrelIdUsernameResolver`. An empty `shared-secret` leaves the server unstarted and logs a
`WARNING`. It overrides `reload()`; `startModules()`'s "no delivery module" warning does not count it.

## Domain Patterns

- **Notifications:** Realty core renders at the fire site and fires a single standalone
  `RealtyNotificationEvent extends Event` (in `realty-paper-api`) through
  `RealtyEventDispatch.fireSync(...)` — it is synchronous, not async. It carries `getTargets()`
  (`List<UUID>`), `getMessage()` (a pre-rendered `Component`), and a `@Nullable` `getRegion()`.
  Core delivers nothing; adapter modules listen and deliver. `NotificationService` no longer
  exists.
- **Instalment payments:** Both auction bids (`/realty paybid`) and offers (`/realty payoffer`) support partial payments tracking `amountPaid` vs `totalDue`.
- **Auction fallback:** Non-paying winners are banned for a configurable period; next-highest bidder promoted.
- **Authority model:** Sales include an `authority` entity (default configurable, e.g., `DCGovernment`).
- **Parties:** a titleholder, landlord, authority or buyer is a `Party`: a player, a Treasury
  account or a permission group mapped to one. `Party.sharesWallet` decides whether two are the
  same owner; a party never deals with itself. Bids, offers, payments, fee lines and refunds store
  the buying party and `placedBy`, the player who typed the command.
- **Who may act for an account:** `ActorContext` holds three tiers. `manages` covers access,
  unpricing and cancelling; `reassigns` (authorizers) covers pricing, selling and giving the title
  away; `maySpend` covers `--as`. `maySpend` ignores `bypass`: no permission lets an admin spend an
  account's money. The backend enforces all three. Never read WorldGuard owners to decide who may
  manage a titled freehold: an account's members are in that list only so that they can build.
- **Plot access:** `PlotAccess` stores the `bus:` and `gov:` entries of `/realty add`;
  `PlotAccessMember` records the WorldGuard members added because of one, so losing a role never
  removes someone added by name. Players and groups are only in WorldGuard. `PlotAccessSync` runs
  every `plot-access-sync-seconds` and on `/realty sync`, because Treasury and Business announce
  nothing. A source that fails changes nothing. `realty-rest`'s members endpoint is public and must
  not name these people.
- **Closed firms:** `FirmClosure` passes everything that names a disbanded firm's account to its
  proprietor, before each sync and each property tax run. A firm has closed when its account is
  archived **and** Business links it to no firm; archived alone moves nothing.
- **Agents belong to a title:** every path that changes the titleholder goes through
  `onTitleChanged`, which ends the agents, their invites and their fees.
- **Names are untrusted:** anyone can name a firm after a player. A name without a prefix means a
  player in `/realty add` and in answers to offers, and names are compared with `PartyName.same`,
  never `equalsIgnoreCase`.
- **Work that REST traffic can cause** does not run on `dbExec`, which players' commands share.
  `TreasuryAccountNameService` has its own bounded executor and a short cache.
- **Delete pattern:** Issue DELETE directly and check returned row count; no prior SELECT needed.
- **Schematic capture:** `/realty schematic capture [region] [--force]` snapshots a region's
  blocks into a Sponge Schematic v3 `LONGBLOB`, one row per region (`RealtySchematic`;
  a re-capture always replaces, silently and unconditionally), served read-only at
  `GET /v1/region/schematic`. Uses the **WorldEdit**
  clipboard API already on the classpath via WorldGuard — no new dependency, and FAWE installs
  work unchanged since they provide the same `com.sk89q.worldedit` classes.

  The copy is **tick-sliced, not asynchronous**: Paper's `AsyncCatcher` forbids chunk access off
  the main thread, so blocks are read there on a per-tick budget
  (`schematic-capture-blocks-per-tick`); only the encode and the DB write, which touch no world
  state, run on the db executor. Do not name anything here `async`.

  Blocks are read with `getFullBlock`, then each block entity is **stripped to its `id`**.
  Keeping the block entity is what lets signs and chests render at all — their vanilla block
  models are empty, so block state alone draws nothing. Dropping the payload keeps chest
  inventories and sign text out of bytes served over a public, unauthenticated endpoint. `--force` bypasses the cooldown only; the `schematic-max-volume` cap
  is hard and no flag or permission lifts it.

## Reference Documentation

Detailed requirements, command specs, and architecture are in `/memory-bank/` (projectbrief.md, systemPatterns.md, techContext.md, activeContext.md, progress.md).
