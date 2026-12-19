# Active Context: Realty

## Current Work Focus
The plugin is **feature-complete and under hardening** (v1.3.2). The freehold (buy/offer/auction) and leasehold (rent/extend/unrent) economy is implemented end-to-end (Incendo Cloud commands → `RealtyPaperApi` orchestration → `RealtyBackend` / MyBatis / MariaDB), integrated with Treasury/Vault economy and WorldGuard, presented via interactive signs and MiniMessage, and covered by ≈313 tests (≈231 backend on a Testcontainers MariaDB suite incl. `ConcurrencyTest`).

Current focus: **concurrency correctness** for money/state-mutating operations, ahead of a planned web UI / REST API that will run as a separate process against the same database. See `concurrency-locking-plan.md`.

## Recent Changes (2026-06 — concurrency hardening)
- **Lease extend/unrent theft fixed** — `RealtyPaperApiImpl.serializeByRegion` serialises `rent`/`extend`/`unrent` per region across their full DB+economy lifecycle (an in-heap, non-blocking async mutex; the per-region `CompletableFuture` chain is the wait queue). Closes a TOCTOU where a concurrent `unrent` refunded against an `endDate` that an unpaid `extend` had committed, while `rollbackRenewLeasehold` (guarded on `tenantId = ?`) silently no-op'd because the tenant was already cleared. Correct because leases + all economy stay in one JVM.
- **Auction/bid DB row locking** — `performBid`, `cancelAuction`, and `clearExpiredBiddingAuctions` now serialise on the **auction row** via new `selectActiveByRegionForUpdate` / `selectByIdForUpdate` (`SELECT … FOR UPDATE`) mappers, with under-lock re-validation (reject bids once a winner's bid-payment exists; idempotent settlement; sliding-window re-check). These paths are economy-free, so `FOR UPDATE` is safe (no Vault call inside the transaction). Protects against the future cross-process web/REST writer where an in-heap mutex cannot.
- **Stale `payOffer` tests fixed** — 3 backend tests updated to the two-phase offer-purchase flow: `payOffer` records payment → `finalizeOfferPurchase` transfers title (called by the paper layer only after Vault clears, per commit `27132dc`). Full `:realty-backend:test` green.
- **Added `concurrency-locking-plan.md`** — guard strategy, what's done, and TODO (in-heap async mutex vs DB row locks vs a future single-transaction DB-resident economy).

## Architecture at a Glance
- Modules: `realty-backend-api` → `realty-backend` → `realty-paper-api` → `realty-paper` (+ optional `realty-areashop-importer`, `realty-paper-plan-extension`). Details in `systemPatterns.md` / `techContext.md`.
- Flow: Cloud command → `RealtyPaperApi` (executors, WG sync, economy, signs) → `RealtyBackend` (`RealtyBackendImpl` + MyBatis) → MariaDB.

## Active Decisions & Considerations
- **Planned web/REST API** handles auctions, bidding, and read-only operations only — no economy, no leases. This drives the DB-level row-lock work on auction/bid paths (an in-heap lock can't span processes).
- **Economy is single-process** (plugin only, Treasury/Vault on the main thread); the in-heap async mutex is sufficient for the lease lifecycle only while that holds.
- **Treasury preferred over Vault** — Treasury routes government landlord/authority income to government accounts; Vault is the fallback (withdraw-then-deposit with rollback).
- **Offer/auction purchases are two-phase** — `payOffer` / `payBid` record payment; ownership transfer is deferred to `finalizeOfferPurchase` / `finalizeBidPurchase`, called only after the economy clears.
- **Money is `double`** throughout the domain (no `BigDecimal`).

## Important Patterns & Preferences
- Java 21. **No wildcard or static imports** — explicit single-class imports only (`Assertions.assertEquals(...)`).
- **SQL in MyBatis mappers must use Java text blocks** (`"""`), never `+` concatenation.
- New SQL migrations must be registered in `MariaSchemaMigrator`.
- Bukkit permission checks (`hasPermission`) run on the main thread, never async.
- Use `DurationFormatter` for command output (never `Duration.toString()`).
- Optional region argument: `WorldGuardRegionResolver` (explicit arg or player-location fallback).
- Delete pattern: issue the DELETE and check the row count; no prior SELECT.

> Earlier scaffolding-phase notes have been removed; this file now reflects the shipped 1.3.2 system. See `systemPatterns.md` for the full architecture and `concurrency-locking-plan.md` for the locking strategy.
