# System Patterns: Realty

## Module Layout (Gradle, multi-module)
| Module | Role |
|---|---|
| `realty-backend-api` | Domain API: `RealtyBackend` interface, result sealed types, entity records, enums (`RegionState`, `HistoryEventType`), `User`, formatters. No dependencies. |
| `realty-backend` | Persistence + business logic: `RealtyBackendImpl`, MyBatis mappers (base + MariaDB), `SqlSessionWrapper`, schema migrations, Configurate `DatabaseSettings`. |
| `realty-paper-api` | Paper-facing API: `RealtyPaperApi`, `ExecutorState`, `WorldGuardRegion`, `RegionProfileService`, sign abstractions (`SignProfile`, `SignCache`, `SignTextApplicator`), `ProfileApplicator`, `RealtyNotificationEvent`. |
| `realty-paper` | The plugin: `Realty` entry point, Incendo Cloud commands, listeners, economy providers, localisation, tax, `RealtyPaperApiImpl`. |
| `realty-areashop-importer` | Optional: import AreaShop regions into Realty. |
| `realty-paper-plan-extension` | Optional: Plan (analytics) extension. |
| `realty-paper-adapters/chat-adapter`, `realty-paper-adapters/essentials-adapter` | Notification delivery modules, loaded by `ModuleLifecycleManager`. |

Dependency direction: `realty-paper` → `realty-paper-api` → `realty-backend` → `realty-backend-api`.

## Layered Request Flow
```
Player → Cloud command (realty-paper/command)
       → RealtyPaperApi  (orchestration: executors, WG sync, economy, signs)
       → RealtyBackend   (RealtyBackendImpl: business logic + transactions)
       → MyBatis mappers (MariaDB)
```

## Key Patterns

### Commands — Incendo Cloud (not raw Brigadier)
- Framework: Incendo Cloud (`org.incendo.cloud.*`, relocated under `…libraries.org.incendo.cloud`); sender type `org.incendo.cloud.paper.util.sender.Source`.
- Each command implements `CustomCommandBean` (one or more commands) or `CustomCommandBean.Single`. Command *groups* return multiple subcommands: `AuctionCommandGroup`, `OfferCommandGroup`, `SetCommandGroup`, `UnsetCommandGroup`, `TagCommandGroup`, `SubregionCommandGroup`, `CleanupCommandGroup`, plus single commands (`BuyCommand`, `RentCommand`, `ExtendCommand`, `UnrentCommand`, `RegisterCommand`, `TransferCommand`, `DeleteCommand`, `InfoCommand`, `HistoryCommand`, `SearchCommand`, `ListCommand`, `SignCommand`, `Agent*Command`, …).
- Optional region argument: `WorldGuardRegionResolver` resolves an explicit region argument or falls back to the player's location.
- Permissions declared per command via `.permission("realty.command.…")`, with `.others` variants for cross-owner actions. Full set in `paper-plugin.yml` (`realty.command.*`, `realty.tag.*`, `realty.sign.*`, `realty.subregion.*`, `realty.import`).

### Async execution — `ExecutorState`
Three executors created in `Realty#onEnable`:
- `mainThreadExec` — Bukkit main thread (WG flag/owner/member mutation, sign text, anything Bukkit).
- `dbExec` — fixed pool of **4** threads (all DB reads/writes).
- `networkExec` — thread-per-task (SquirrelId username resolution).

### DB-first → economy → rollback
Money operations (`buy`, `rent`, `extend`, `unrent`, `payBid`, `payOffer`) follow: (1) atomically mutate the DB under a `WHERE` guard on `dbExec`; (2) on success, move money via the economy provider on `mainThreadExec`; (3) if the economy step fails, roll back the DB mutation. Ownership transfer for **instalment** purchases is deferred to `finalizeOfferPurchase` / `finalizeBidPurchase`, invoked only after the final payment clears, so a failed payment never transfers a region.

### Concurrency guards (see `concurrency-locking-plan.md`)
- **Leasehold lifecycle** (`rent`/`extend`/`unrent`) is serialized per region in-process via `RealtyPaperApiImpl.serializeByRegion` — a non-blocking async mutex (per-region `CompletableFuture` chain). Correct because leases + economy are single-process.
- **Auctions/bids** serialize cross-process on the **auction row** via `SELECT … FOR UPDATE` (`selectActiveByRegionForUpdate` / `selectByIdForUpdate`) in `performBid`, `cancelAuction`, `clearExpiredBiddingAuctions`, with under-lock re-validation. Safe because these paths are economy-free.
- **Optimistic concurrency** elsewhere: `WHERE`-guarded `UPDATE`s — e.g. `atomicBuy`, `rentRegion` (`WHERE tenantId IS NULL`), `renewLeasehold` (`WHERE currentMaxExtensions < maxExtensions AND tenantId = ?`), `atomicUpdatePayment` (`WHERE currentPayment = expected`).

### Persistence — MyBatis + migrations
- Base mapper interfaces (`database/mapper`) define signatures; MariaDB implementations (`database/maria/mapper`) carry annotation SQL (always Java text blocks).
- `SqlSessionWrapper` (impl `MariaSqlSession`) exposes typed mapper accessors and the `SqlSession`; pattern: `try (SqlSessionWrapper w = database.openSession()) { …; w.session().commit(); }`.
- Versioned SQL migrations under `realty-backend/src/main/resources/sql/migrations` (`V1…Vn`), applied by `MariaSchemaMigrator` and tracked in a `schema_version` table.
- Delete pattern: issue the DELETE and check the row count; no prior SELECT.

### WorldGuard sync & region profiles
Realty state → WorldGuard membership:

| `RegionState` | Realty owner | WG owners | WG members |
|---|---|---|---|
| `FOR_SALE` | — | — | authority |
| `SOLD` | title holder | title holder | — |
| `FOR_LEASE` | landlord | — | landlord |
| `LEASED` | tenant | tenant | — |

`RegionProfileService` applies per-state WG flags and resolves sign profiles (global + grouped, with placeholder substitution). `ProfileApplicator` re-applies profiles across all regions in rate-limited batches (`profile-reapply-per-tick`).

### Signs
`SignCache` (in-memory position↔region index) avoids DB hits on click; `SignTextApplicator` writes/clears sign lines and loads chunk signs off-thread; `SignInteractionListener` handles clicks (runs configured commands), blocks sign editing, and maintains the cache on break / chunk load / unload.

### Economy abstraction
`EconomyProvider` (interface): `TreasuryEconomyProvider` (preferred; routes recipient by account priority government > personal > business, ledger messages, 2-dp normalisation) and `VaultEconomyProvider` (fallback; withdraw-then-deposit with rollback). `PaymentResult` = `Success` | `Failure(message)`.

### Localisation & notifications
`MessageContainer` holds MiniMessage templates keyed by `MessageKeys`. Realty core delivers no
notifications directly: each call site pre-renders a `Component` via `MessageContainer` and fires
a single, standalone `RealtyNotificationEvent extends Event` (in `realty-paper-api`), synchronously
via `RealtyEventDispatch.fireSync(...)`, carrying `getTargets()` (`List<UUID>`), the rendered
`Component`, and a `@Nullable` region. Delivery is left to adapter modules — `chat-adapter`
(online players → chat, bundled and self-extracting) and `essentials-adapter` (offline players →
Essentials mail, plus the EssentialsX teleport-safety predicate) — loaded by
`ModuleLifecycleManager`. Usernames resolved via `SquirrelIdUsernameResolver` (SQLite cache) on
`networkExec`.

### Scheduled sweeps
Every minute (async on `dbExec`): `clearExpiredBiddingAuctions`, `clearExpiredBidPayments`, `clearExpiredOfferPayments`, `clearExpiredLeaseholds` (lease expiry finishes on the main thread to mutate WG), each emitting notifications.

## Conventions
- Java 21. No wildcard or static imports — explicit single-class imports only.
- SQL in mappers always uses Java text blocks (never `+` concatenation).
- `double` for money (no `BigDecimal` in the domain).
- New migrations must be registered in `MariaSchemaMigrator`.
- Bukkit permission checks run on the main thread; use `DurationFormatter` for output.
