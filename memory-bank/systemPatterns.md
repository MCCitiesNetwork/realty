# System Patterns: Realty

## Module Layout (Gradle, multi-module)
| Module | Role |
|---|---|
| `realty-backend-api` | Domain API: `RealtyBackend` interface, sealed result types, entity records, enums (`RegionState`, `HistoryEventType`), `Party` / `AccountKind`, `ActorContext`, fee and levy types, `Money`, formatters. No server types. |
| `realty-backend` | Persistence and business logic: `RealtyBackendImpl`, MyBatis mappers (base + MariaDB), `SqlSessionWrapper`, schema migrations, Configurate `DatabaseSettings`. |
| `realty-paper-api` | Paper-facing API other plugins compile against: `RealtyPaperApi`, `ExecutorState`, `WorldGuardRegion`, `RegionProfileService`, sign abstractions, lifecycle events, `RealtyNotificationEvent`, `PlayerNameService`. |
| `realty-paper` | The plugin: `Realty` entry point, Incendo Cloud commands, listeners, economy providers and the holding account, fees, localisation, tax, schematic capture, `RealtyPaperApiImpl`. |
| `realty-paper-adapters/*` | Modules loaded by `ModuleLifecycleManager` from `plugins/Realty/modules`: `chat-adapter`, `essentials-adapter`, `player-notifications-adapter` (notification delivery) and `query-service` (live WG geometry and player names for `realty-rest`). Separate jars, none bundled. |
| `realty-paper-plan-extension` | Plan analytics integration; an ordinary plugin jar, not a module. |
| `realty-web/realty-rest` | Standalone JVM service: read-only `/v1` HTTP API over the Realty database. |
| `realty-web/realty-explorer` | React + Vite front end for that API. |
| `realty-web/realty-web-dist` | Both of the above in one jar. |
| `realty-paper-e2e` | Live-server tests (`RealtyE2E` companion plugin + plugwright specs). Never shipped. |
| `realty-areashop-importer` | AreaShop migration helper. Excluded from the build. |

Dependency direction: `realty-paper` → `realty-paper-api` → `realty-backend` → `realty-backend-api`.

## Layered Request Flow
```
Player → Cloud command (realty-paper/command)
       → RealtyPaperApi  (orchestration: per-region queue, executors, WG sync, economy, signs, events)
       → RealtyBackend   (RealtyBackendImpl: business logic + transactions)
       → MyBatis mappers (MariaDB)

realty-rest ──reads──> MariaDB
            └──HTTP──> query-service (in the server: WG geometry, player names)
```

## Key Patterns

### Commands: Incendo Cloud (not raw Brigadier)
- Sender type `org.incendo.cloud.paper.util.sender.Source`. Each command implements
  `CustomCommandBean` or `CustomCommandBean.Single`; groups return several subcommands
  (`AuctionCommandGroup`, `OfferCommandGroup`, `SetCommandGroup`, `UnsetCommandGroup`,
  `ModifyCommandGroup`, `FeeCommandGroup`, `LevyCommandGroup`, `GroupCommandGroup`,
  `SubregionCommandGroup`, `SchematicCommandGroup`, `TagCommandGroup`, `CleanupCommandGroup`,
  `ModuleCommandGroup`).
- Optional region argument: `WorldGuardRegionResolver` (explicit argument or player location).
- Permissions declared per command (`realty.command.…`, with `.others` variants) and in
  `paper-plugin.yml`.

### Parties and acting for a party
- A `Party` is `Personal(playerUuid)`, `Account(accountId, AccountKind)` or
  `Group(groupName, accountId, accountKind)`. `AccountKind` is `BUSINESS`, `GOVERNMENT` or `SYSTEM`.
  Titleholder, tenant, landlord, authority and fee recipients are all parties.
- Commands name a party through `PartyResolver` (today a name plus a type flag such as
  `--government`; PR #186 replaces flags with prefixes such as `gov:`).
- `ActorContext` carries who is acting. The database decides whether they may act for the party
  that holds the region; `account-managers` (`members` or `authorizers`) sets who acts for an
  account.
- `PartyRecipients` turns a party into the players a notice reaches (an account's authorizers, and
  members when `account-managers: members`; a group's online players).

### Async execution: `ExecutorState`
- `mainThreadExec`: the Bukkit main thread (WG flag/owner/member mutation, sign text, events).
- `dbExec`: fixed pool of **4** threads (all DB reads and writes; Treasury calls, which do I/O).
- `networkExec`: thread-per-task (SquirrelId username resolution).

### Per-region queue
`RealtyPaperApiImpl.serializeByRegion` runs operations on one region one at a time, across their DB
and economy phases: buy, rent, extend, unrent, the term and party setters, title transfers, region
creation, deletion, rename and redefine, auction and offer writes, and the scheduler's lease expiry,
termination and subregion sweep. An operation queued behind a rename or redefine looks the region up
again when its turn comes.

### Money: direct payments and the holding account
- Direct payments (`buy`, `rent`, `extend`, `unrent`): (1) mutate the DB under a `WHERE` guard on
  `dbExec`; (2) move money through the economy provider; (3) roll back the DB mutation if the
  payment fails.
- Instalment sales (auctions and offers): each instalment goes from the buyer into the
  `HoldingAccount`. When the last one arrives the title transfers
  (`finalizeOfferPurchase` / `finalizeBidPurchase`) and `SaleSettlement` pays the seller the price
  minus seller-paid fees, and each fee to its recipient. A missed deadline refunds the buyer from
  the holding account.
- A failed payout or refund is recorded and retried every scheduler run, up to 24 times. While
  the holding account is unusable, `HoldingWatch` pauses payment deadlines.

### Concurrency guards (see `concurrency-locking-plan.md`)
- **In process**: the per-region queue above.
- **In the database**: `SELECT … FOR UPDATE` on the auction row (`selectByIdForUpdate`,
  `selectActiveByRegionForUpdate`) for bids, cancel and settlement, and on the freehold contract row
  (`selectByRegionForUpdate`) for the offer lifecycle, `toggleOffers` and `createAuction`.
- **Optimistic**: `WHERE`-guarded `UPDATE`s such as `rentRegion` (`WHERE tenantId IS NULL`) and
  `renewLeasehold`.

### Persistence: MyBatis and migrations
- Base mapper interfaces (`database/mapper`) define signatures; MariaDB implementations
  (`database/maria/mapper`) carry annotation SQL, always in Java text blocks.
- `SqlSessionWrapper` exposes typed mappers and the `SqlSession`:
  `try (SqlSessionWrapper w = database.openSession()) { …; w.session().commit(); }`.
- Versioned migrations `sql/migrations/V1…V24`, applied by `MariaSchemaMigrator` and registered in
  its `DEFAULT_MIGRATIONS`.
- Delete pattern: issue the DELETE and check the row count; no prior SELECT.

### WorldGuard sync and region profiles
| `RegionState` | Realty holder | WG owners | WG members |
|---|---|---|---|
| `FOR_SALE` | (none) | (none) | authority |
| `SOLD` | titleholder | titleholder | (none) |
| `FOR_LEASE` | landlord | (none) | landlord |
| `LEASED` | tenant | tenant | (none) |

When a lease ends (expiry, termination or `unrent`) the region's members are removed with the
tenant. `RegionProfileService` applies per-state WG flags and resolves sign profiles (global and
grouped, with placeholders); flags and signs are reapplied whenever a value they show changes, not
only on a change of state. `ProfileApplicator` reapplies profiles across all regions in batches
(`profile-reapply-per-tick`).

### Signs
`SignCache` (in-memory position↔region index) avoids DB hits on click. `ChunkSignBatcher` gathers
one tick's chunk loads into one database read per world; sign text is built off the main thread and
a sign is rewritten only when its text has changed. `SignInteractionListener` handles clicks, blocks
editing and keeps the cache current on break, chunk load and unload.

### Events and notifications
- The API fires cancellable pre-events (vetoed actions return a `Cancelled` result) and post-commit
  events, on the main thread.
- Realty core delivers nothing itself. Call sites and `RegionNotificationListener` (which reacts to
  post-commit events) render a `Component` through `MessageContainer` and fire a standalone
  `RealtyNotificationEvent` synchronously via `RealtyEventDispatch.fireSync(...)`, carrying targets,
  the message and an optional region. Adapter modules deliver it.

### Schematic capture
`/realty schematic capture` reads blocks on the main thread on a per-tick budget, keeps only what
open air reaches from outside, encodes in Realty's own format off the main thread, and stores one
row per region. Served at `GET /v1/region/schematic`.

### Scheduled sweeps
Every minute, async: holding-account check, expired bidding auctions, expired bid and offer
payments (with refunds), finalisation and payout retries, lease expiry and termination, and the
deletion of subregions marked for deletion. Work that touches a region finishes in its turn on the
per-region queue.

## Conventions
- Java 25. No wildcard or static imports; explicit single-class imports only.
- SQL in mappers always uses Java text blocks.
- `double` for money, rounded to cents through `Money`.
- New migrations must be registered in `MariaSchemaMigrator`.
- Bukkit permission checks run on the main thread; use `DurationFormatter` for output.
- Every config file ships a `defaults/default-<name>.yml` reference copy, rewritten on every start.
