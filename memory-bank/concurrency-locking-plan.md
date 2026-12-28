# Concurrency & Locking Plan: Realty

How economy- and state-changing operations are protected against races. The web half
(`realty-rest`) now exists and **reads the database only**; every write and every economy call
happens in the plugin process.

## Guiding principle

Match the guard to the flow's properties; do not use one mechanism everywhere.

| Flow property | Correct guard |
|---|---|
| Single-process (plugin only) **and** economy-bearing | In-heap **async queue** keyed by region (`serializeByRegion`) |
| Economy-free (pure DB), and could be reached by another process | DB **row lock** (`SELECT … FOR UPDATE`) on a serialization-point row |
| Money becomes DB-resident (ledger table), future | Single **ACID transaction** (debit + credit + state) with `FOR UPDATE`; removes the dual-write entirely |

Facts that drive the choices:
- `dbExec` is a 4-thread pool; `mainThreadExec` is the single Bukkit main thread. An operation's DB
  phase and economy phase can run on different executors at different ticks, so the critical
  section spans threads.
- A blocking `Lock`/`synchronized`/`Semaphore` cannot span that boundary (thread ownership; the
  main thread must never block). The non-blocking equivalent is chaining `CompletableFuture`s.
- An in-heap queue serializes callers **inside one JVM** only. Only the database can serialize
  across processes.
- The economy (Treasury or Vault) is outside the Realty database: a dual-write. No lock makes
  "commit row" and "transfer money" atomic. Order operations so committed state always implies
  collected payment, and never hold a DB lock across an economy call.

## Done

### Per-region queue (single-process, economy-bearing)
`RealtyPaperApiImpl.serializeByRegion(regionId, worldId, op)` runs operations on one region one at
a time, across their full DB and economy lifecycle. Each region keeps a chain of futures; an
operation starts only once every earlier one on that region has settled.

What goes through it, by release:
- `rent` / `extend` / `unrent` (originally; closed the extend/unrent refund theft, where a concurrent
  `unrent` refunded against an `endDate` that an unpaid `extend` had committed).
- 2.0.0: `buy`, and the setters for price, duration, max renewals, tenant, titleholder and landlord.
  A purchase or tenancy is stored before it is paid for, so a write started meanwhile would be
  authorised by a holder who may yet be rolled back.
- 2.4.0: the scheduler's lease expiry, termination and subregion sweep, title transfers, region
  creation and deletion, rename, redefine, and auction and offer writes. A queued operation looks
  the region up again when its turn comes, so it acts on the region's current name and shape.

The queue holds **no** DB locks or connections across the async boundary.

### Auction / bidding: DB row locks
Bids and auction settlement are pure DB (instalments are paid later through `/realty paybid`), so
`FOR UPDATE` is safe: a short pure-DB critical section, no economy call inside, released at
`commit()`. Serialization point: the **auction row** (`selectByIdForUpdate`,
`selectActiveByRegionForUpdate`).
- `performBid`: rejects once bidding has closed or a winner's bid payment exists.
- `cancelAuction`: locks the active auction row before deleting.
- `clearExpiredBiddingAuctions`: under the lock, skips cancelled, ended or already-settled
  auctions, and re-checks the sliding bidding window.

### Freehold-row locks: offers, sales, fees
Read-modify-writes on a freehold lock its **contract row** via
`FreeholdContractMapper.selectByRegionForUpdate`, or the auction row where the auction is the
serialization point. In `RealtyBackendImpl` that covers:
- the offer lifecycle: `placeOffer`, `acceptOffer`, `rejectOffer`, `rejectAllOffers`,
  `withdrawOffer`, `toggleOffers`, `payOffer`, `confirmPayOffer`, `finalizeOfferPurchase`,
  `rollbackPayOffer`, `clearExpiredOfferPayments`;
- the bid-payment lifecycle: `payBid`, `confirmPayBid`, `finalizeBidPurchase`, `rollbackPayBid`,
  `clearExpiredBidPayments`;
- `executeBuy`, `rollbackBuy`, `recordBuyFees`, `transferTitleHolder`, `deleteRegion`,
  `removeSanctionedAuctioneer`;
- fees and levies: `setFee`, `removeFee`, `rejectFee`, `setRegionLevy`, `clearRegionLevy`.

Money transfers still happen in the paper layer, outside every lock.

`createAuction` takes the same lock and refuses with `CreateAuctionResult.OffersExist` when the
region has an offer, mirroring `placeOffer`'s `AuctionExists`. That closes the offer/auction
exclusivity invariant from both sides.

### Holding account and settlement (2.3.0)
Auction and offer instalments are paid into the holding account rather than straight to the
seller. That changes the dual-write failure modes:
- A failed payout or refund is recorded and retried every scheduler run, up to 24 times, then left
  for an admin.
- A payout or refund in progress when the server stopped is listed at the next start; whether its
  money moved is unknown, so it is not retried automatically.
- An instalment pending for more than 10 minutes (a crash mid-payment) is logged and its deadline
  suspended until an admin clears it.
- While the holding account is unusable, deadlines are pushed back so no buyer expires because of it.

## Design notes / invariants

- **Every flow that stores first and pays second goes through `reserveThenPay`** (buy, rent, extend,
  unrent, bid and offer instalments). Between the two steps it is an `UnpaidReservations` entry, which
  is settled once: its payment starts, or it is undone.
- **A server stop undoes what was not paid for.** Paper marks the plugin disabled before `onDisable`,
  so a payment step can no longer be queued on the main thread, and one already queued never runs. A
  refused step undoes its reservation at once; `onDisable` undoes the rest after the database threads
  finish and before the database closes.
- **Work that follows a payment uses `afterPaymentExec`, not `dbExec()`.** At a stop,
  `DatabaseExecutor` drops queued work, because its main-thread half could not run, but still runs what
  was queued through `afterPaymentExec`: fee records, access clean-up and rollbacks of failed payments.
- **"Winner locked in" is detected by the bid-payment record existing**, not by a null
  `paymentDeadline` (`FreeholdContractAuctionEntity.paymentDeadline` is always set).
- **`selectActiveByRegionForUpdate` and `selectByRegionForUpdate` join `RealtyRegion`**, so MariaDB
  also locks the region row (no `FOR UPDATE OF`). Harmless today.
- **Lock ordering is region → contract → auction.** Any flow that takes more than one of these
  locks must take them in this order, to avoid deadlocks; check it whenever a guard is added.
- **Auction paths do not take the freehold lock, and need not.** `placeOffer` and `acceptOffer` read
  auction existence while holding the freehold lock, and `createAuction` holds the same lock to
  insert, so neither direction can produce offer-and-auction. `performBid` and settlement never touch
  offer state. `cancelAuction` vs `placeOffer` can interleave, but both outcomes are legal.

## TODO

1. **More contended tests.** `ConcurrencyTest` covers buy, rent, extend, unrent, pay-bid and
   pay-offer races, offer-vs-auction exclusivity, and concurrent naming of one new party. Still missing:
   bid-vs-settlement, bid-vs-cancel, offer place-vs-accept, pay-vs-finalize, and a contended
   `toggleOffers`. Requires Docker (Testcontainers MariaDB).
2. **If writes ever come from another process.** The row locks already cover auctions and offers.
   Everything on the per-region queue (leases, purchases, setters) would need a DB guard or the
   single-transaction design below.
3. **DB-resident economy (gold standard, if pursued).** If balances move into the database,
   collapse each economy operation into one ACID transaction with `FOR UPDATE`: truly atomic,
   cross-process correct, no dual-write seam.

## Known residual

- **Dual-write crash window.** The queue and row locks stop another operation from *observing* an
  intermediate state, but a JVM crash between a DB commit and an economy transfer can still leave
  the two inconsistent. Since 2.3.0 such cases are detected and surfaced to admins (see above) rather
  than silent. Only a DB-resident economy closes it.

## References
- `realty-paper/.../api/RealtyPaperApiImpl.java`: `serializeByRegion`, `serializeRegion`
- `realty-paper/.../economy/`: `HoldingAccount`, `HoldingWatch`, `SaleSettlement`, `PartyWallets`
- `realty-backend/.../database/RealtyBackendImpl.java`: auction and offer flows
- `realty-backend/.../database/maria/mapper/MariaFreeholdContractAuctionMapper.java`:
  `selectByIdForUpdate`, `selectActiveByRegionForUpdate`
- `realty-backend/.../database/maria/mapper/MariaFreeholdContractMapper.java`:
  `selectByRegionForUpdate`
- `realty-backend/src/test/.../database/ConcurrencyTest.java`
