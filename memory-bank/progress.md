# Progress: Realty

## Current Status
**Feature-complete, under hardening (v1.3.2).** The full freehold + leasehold economy is implemented end-to-end and covered by ≈313 tests (≈231 backend integration tests on a Testcontainers MariaDB, incl. `ConcurrencyTest`; ≈82 paper-layer tests with Mockito). Current work is concurrency/locking correctness ahead of a planned web UI / REST API. See `concurrency-locking-plan.md`.

## What Works
- **Region lifecycle** — register freehold/leasehold, transfer, delete (with optional WG removal), subregion quick-create.
- **Freehold sales** — fixed-price `buy`; offers (send / accept / pay instalments / withdraw / reject / rejectall / toggle, inbox/outbox); auctions (create / bid / paybid instalments / cancel) with bidding + payment windows.
- **Leaseholds** — rent, extend (bounded renewals), unrent (prorated refund), automatic expiry; admin of price / duration / landlord / tenant / max-renewals.
- **Agents** — invite / accept / reject / withdraw / remove sanctioned auctioneers per region.
- **Economy** — Treasury (preferred, account routing) or Vault (fallback); DB-first → pay → rollback; deferred finalisation for instalment purchases.
- **Presentation** — interactive signs (`SignCache` / `SignTextApplicator` / `SignInteractionListener`), per-state region profiles (WG flags + sign text) via `RegionProfileService` / `ProfileApplicator`, MiniMessage localisation, a synchronous `RealtyNotificationEvent` (fired via `RealtyEventDispatch.fireSync`) delivered by adapter modules (chat, Essentials mail).
- **Discovery / admin** — search (dialog + filters), list / me, info, history, tags, cleanup, teleport, reload.
- **Persistence** — MyBatis mappers + versioned migrations (`MariaSchemaMigrator`), `SqlSessionWrapper`.
- **Scheduled sweeps** — expired bidding auctions, bid payments, offer payments, leaseholds (every minute).
- **Property tax** — optional Treasury daily tax cycle (`PropertyTaxListener` + formula engine with tag-matched overrides).
- **Companion modules** — AreaShop importer, Plan analytics extension.

## Concurrency & Locking (see `concurrency-locking-plan.md`)
- [x] Leasehold `rent`/`extend`/`unrent` serialised per region via in-heap async mutex (`RealtyPaperApiImpl.serializeByRegion`) — fixes the extend/unrent refund theft.
- [x] Auction `performBid` / `cancelAuction` / `clearExpiredBiddingAuctions` serialised on the auction row (`SELECT … FOR UPDATE`) with under-lock re-validation.
- [ ] Extend the row-lock guards to the offer flows (`placeOffer` / `acceptOffer` / `payOffer`).
- [ ] Add a `ConcurrencyTest` case for bid-vs-settlement / bid-vs-cancel.
- [ ] Lock-ordering audit (region → contract → auction) as more `FOR UPDATE` guards land.
- [ ] If the web/REST layer ever issues lease/economy operations, replace the in-heap mutex with a DB guard or a single-transaction (DB-resident-economy) design.

## Known Issues / Open Items
- The 3 `payOffer` "full payment" backend tests were stale (they asserted pre-`27132dc` one-step behaviour); updated this session to the two-phase `payOffer` → `finalizeOfferPurchase` flow. Full backend suite green.
- Backend tests require a running Docker daemon (Testcontainers MariaDB).
- The `concurrency-locking-plan.md` TODOs (above) are the active backlog.

## Notable Decisions (history)
- Interface-first domain API in `realty-backend-api`; `RealtyBackend` is the single business-logic contract.
- `double` for money (not `BigDecimal`).
- MyBatis (annotation mappers, text-block SQL) over JPA/Hibernate for SQL control.
- Incendo Cloud for commands (relocated under `…libraries.org.incendo.cloud`); Configurate for YAML config.
- Treasury preferred over Vault for economy (government account routing).
