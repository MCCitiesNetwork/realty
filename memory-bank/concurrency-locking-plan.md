# Concurrency & Locking Plan: Realty

Plan for protecting economy/state-mutating operations against races, in
preparation for a web UI / REST API that will run as a **separate process**
against the same MariaDB.

## Guiding principle

Match the guard to the flow's properties — do not use one mechanism everywhere.

| Flow property | Correct guard |
|---|---|
| Single-process (plugin only) **and** economy-bearing (Vault, runs on main thread) | In-heap **async mutex** keyed by region (`serializeByRegion`) |
| Cross-process **and** economy-free (pure DB) | DB **row lock** (`SELECT … FOR UPDATE`) on a serialization-point row |
| Money becomes DB-resident (ledger table) — future | Single **ACID transaction** (debit + credit + state) with `FOR UPDATE`; removes the dual-write entirely |

Key facts that drive the choices:
- `dbExec` is a 4-thread pool; `mainThreadExec` is the single Bukkit main thread.
  An operation's DB phase and economy (Vault) phase run on **different
  executors at different ticks**, so the critical section spans threads.
- A blocking `Lock`/`synchronized`/`Semaphore` cannot span that boundary
  (thread-ownership rules; must never block the main thread). The non-blocking
  equivalent is chaining `CompletableFuture`s — an async mutex.
- An in-heap mutex only serializes callers **inside one JVM**. It is useless
  across processes; only the database can serialize the plugin against the
  web/REST process.
- Vault is external to the DB — a dual-write. No lock makes "commit row" and
  "Vault transfer" atomic. Order operations so committed state always implies
  collected payment, and never hold a DB lock across a Vault call.

## Done

### Leasehold lifecycle — in-heap async mutex (single-process, economy-bearing)
`RealtyPaperApiImpl.serializeByRegion(regionId, worldId, op)` serializes
`rent` / `extend` / `unrent` per region across their full DB+economy lifecycle.

- Closes the extend/unrent theft: a concurrent `unrent` could compute a refund
  from an `endDate` that an `extend` had committed but not yet paid for, while
  `rollbackRenewLeasehold` (guarded on `tenantId = ?`) silently no-op'd because
  the tenant was already cleared.
- Implementation: per-region chain of futures; atomic `ConcurrentHashMap.put`
  returns the predecessor to chain onto (prevents two ops sharing a
  predecessor), atomic `remove(key, tail)` drains the entry. Mutual exclusion
  and visibility come from `CompletableFuture` happens-before, not the map.
- Holds **no** DB locks/connections across the async boundary.
- Correct because leases + all economy stay in the plugin process; the web API
  touches neither.

### Auction / bidding — DB row locks (cross-process, economy-free)
Bids and auction settlement are pure DB (payment happens later via
`/realty paybid`), so `FOR UPDATE` is safe here — short pure-DB critical
section, no Vault call inside, released at `commit()`.

Serialization point: the **auction row**.

New mappers (`FreeholdContractAuctionMapper` / `MariaFreeholdContractAuctionMapper`):
- `selectByIdForUpdate(id)` — lock the auction row by id.
- `selectActiveByRegionForUpdate(region, world)` — lock the active auction row by region.

Applied in `RealtyBackendImpl`:
- `performBid` — `selectActiveByRegionForUpdate`; reject once a winner's
  bid-payment record exists (bidding closed; auction lingers in payment phase
  with `ended = FALSE`).
- `cancelAuction` — lock the active auction row before deleting.
- `clearExpiredBiddingAuctions` — `selectByIdForUpdate`, then under the lock:
  skip if cancelled/ended; **idempotency** skip if already settled (also fixes a
  latent double-settle, since the winner branch never set `ended = TRUE`);
  **re-validate the sliding bidding window** (a bid committed after the
  candidate snapshot extends it; bids are strictly ascending so the highest bid
  is the latest).

### Offer lifecycle — DB row locks (cross-process, freehold row as serialization point)
Every offer read-modify-write locks the **freehold contract row** for its
transaction via `FreeholdContractMapper.selectByRegionForUpdate` (mirrors
`selectByRegion` + `FOR UPDATE`). This is the per-region serialization point for
the offer lifecycle, so place/accept/pay/finalize/reject/withdraw cannot
interleave their check-then-mutate sequences even when one originates in another
process. Plain `UPDATE`/`DELETE` on the same row block behind the holder, so the
*write* needs no explicit lock — but a check-then-act around one still does, which
is why `toggleOffers` now takes the lock explicitly.

Applied in `RealtyBackendImpl`:
- `placeOffer`, `acceptOffer`, `rejectOffer`, `rejectAllOffers` — swapped their
  initial `selectByRegion` to `selectByRegionForUpdate`.
- `withdrawOffer` — acquires the lock first (and now returns `NoOffer` if the
  freehold is gone) before the offer-exists / accepted-payment checks.
- `payOffer`, `finalizeOfferPurchase`, `rollbackPayOffer` — acquire the lock
  first; `payOffer`/`finalize` reuse the locked entity for authority/title-holder
  instead of a second `selectByRegion`. The Vault transfer in `payOffer` still
  happens in the paper layer, **outside** the DB lock (two-phase
  `payOffer` → `finalizeOfferPurchase` split is unchanged).

`createAuction` also takes this lock, so the offer/auction exclusivity rule is
enforced on both sides under one serialization point: it refuses with
`CreateAuctionResult.OffersExist` when the region has any offer, mirroring
`placeOffer`'s `AuctionExists`. Previously it took no lock and made no offer
check at all, so the two could both commit and leave a region holding an offer
and an auction at once.

The `FOR UPDATE` join (freehold → Contract → RealtyRegion) also locks the region
row, like the auction guard. No offer flow takes an auction `FOR UPDATE`, and no
flow takes both an offer and an auction lock, so there is no cross-lock deadlock
(region → contract → auction order is respected).

## Design notes / invariants

- **"Winner locked in" is detected via the bid-payment record's existence**, not
  a null `paymentDeadline` — `FreeholdContractAuctionEntity.paymentDeadline` is
  `@NotNull` (always populated). Mirrors the region-level guard in `setPrice`.
- **`selectActiveByRegionForUpdate` joins `RealtyRegion`**, so MariaDB also locks
  the region row (no `FOR UPDATE OF`). Harmless today.
- **Lock ordering (region → auction)** must be kept consistent as more
  `FOR UPDATE` guards are added, to avoid deadlocks. Settlement locks only the
  auction row, so it cannot deadlock against the others.

## TODO

1. **Regression test (partly done)** — `ConcurrencyTest` now covers
   place-offer-vs-create-auction, asserting the committed state is exclusive.
   Verified to have teeth: reverting `createAuction` to its pre-fix form fails
   9 of 10 repetitions. Still to add: bid-vs-settlement, bid-vs-cancel, offer
   place-vs-accept, pay-vs-finalize. Requires Docker (Testcontainers MariaDB).
2. **Multi-instance leases (only if it ever happens)** — leases are
   single-process today, so the in-heap mutex suffices. If lease operations ever
   originate from the web process, replace the in-heap mutex with a DB guard
   (or the single-transaction design below).
3. **Auction paths do not take the freehold lock — documentation item, not a code
   one.** `cancelAuction`, `performBid` and the settlement sweep lock only the
   auction row. Re-examined after the `createAuction` fix: the exclusivity
   invariant is already fully closed, because `placeOffer`/`acceptOffer` read
   auction existence *while holding* the freehold lock and `createAuction` must
   hold that same lock to insert an auction — so neither direction can produce
   offer-and-auction. `performBid` and settlement never read or write offer
   state, so they sit outside the invariant; adding a freehold lock to
   `performBid` would put a second acquisition on the hottest auction path and
   close no demonstrable race. `cancelAuction` vs `placeOffer` can still
   interleave, but both outcomes are benign (a spuriously refused offer, or an
   offer beside a just-cancelled auction — a legal state). **What remains is to
   keep the region → contract → auction ordering consistent as new guards are
   added**; `createAuction` is currently its only participant.
4. ~~**`toggleOffers` check-then-act is unguarded**~~ — **done.** It now reads via
   `selectByRegionForUpdate`, so its read-authorize-write runs under the same
   per-region serialization point `placeOffer` uses. Previously the `UPDATE`
   blocked behind a holder but the method's own check-then-act did not, so a
   toggle could land between another caller's `acceptingOffers` check and its
   offer insert. Not covered by a contended test (see TODO 1).
5. **DB-resident economy (gold standard, if pursued)** — if balances move into
   the database, collapse each economy operation into one ACID transaction
   (debit + credit + state mutation) with `FOR UPDATE`. Truly atomic,
   cross-process correct, no dual-write seam, nothing held across an external
   call.

## Known residual

- **Dual-write crash window**: serialization prevents another operation from
  *observing* an intermediate state, but a JVM crash between a DB commit and the
  Vault transfer can still leave DB and economy inconsistent. The in-process
  rollback handles a payment *failure*, not process death. Closed only by the
  DB-resident-economy design (TODO 5).

## References
- `realty-paper/.../api/RealtyPaperApiImpl.java` — `serializeByRegion`, `rent`/`extend`/`unrent`, `handlePayOfferFullyPaid`
- `realty-backend/.../database/RealtyBackendImpl.java` — `performBid`, `cancelAuction`, `clearExpiredBiddingAuctions`; offer flows `placeOffer`/`acceptOffer`/`payOffer`/`finalizeOfferPurchase`/`rollbackPayOffer`/`withdrawOffer`/`rejectOffer`/`rejectAllOffers`
- `realty-backend/.../database/maria/mapper/MariaFreeholdContractAuctionMapper.java` — `selectByIdForUpdate`, `selectActiveByRegionForUpdate`
- `realty-backend/.../database/maria/mapper/MariaFreeholdContractMapper.java` — `selectByRegionForUpdate` (offer serialization point)
