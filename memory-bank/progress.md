# Progress: Realty

## Current Status
**2.5.0 released; `main` is `2.5.1-SNAPSHOT`.** The freehold and leasehold economy, parties,
sale fees, region rename/redefine, the read-only web half and live-server tests are in place.
About 2,070 annotated test methods across the modules, plus plugwright live-server specs. Release
notes for every version since 2.0.0 are in `docs/release-notes/`.

## What Works
- **Region lifecycle**: register freehold/leasehold, transfer, rename, redefine (admin WorldEdit
  selection, or landlord subregion wand with dialogs), delete (with optional WG removal);
  subregion create, redefine and delete-when-the-lease-ends.
- **Freehold sales**: fixed-price `buy`; offers (toggle, which is off by default since 2.2.0 /
  send / accept / pay instalments / withdraw / reject / rejectall, inbox/outbox); auctions (create /
  bid / paybid instalments / cancel) with bidding and payment windows. A missed payment passes the
  auction to the next bidder down.
- **Leaseholds**: rent, extend (bounded renewals; landlord extension caps by permission since
  2.5.0), unrent (prorated refund), landlord termination with notice, automatic expiry; an ended
  lease removes the region's members.
- **Terms and parties** (2.0.0): `/realty set` / `unset` replace the old `modify` term commands; a
  change to a rented region waits for the tenant's next renewal unless `--now` is used; a tenant's
  change is a request the landlord accepts with `/realty modify accept`. Parties can be players,
  Treasury accounts or mapped groups.
- **Sale fees** (2.3.0): levies in `fees.yml` and player-attached fees; instalments wait in a
  holding account; payouts and refunds are retried.
- **Agents**: invite / accept / reject / withdraw / remove sanctioned auctioneers per region.
- **Economy**: Hibernia Treasury (preferred, ledger sources) or Vault (fallback); optional daily
  property tax.
- **Presentation**: interactive signs (batched chunk loading since 2.5.0), per-state region
  profiles reapplied whenever a shown value changes, MiniMessage localisation, lifecycle events,
  `RealtyNotificationEvent` delivered by adapter modules.
- **Notification delivery modules**: chat, EssentialsX mail, PlayerNotifications (five categories,
  pushed at once).
- **Web**: `realty-rest` read-only `/v1` API, `realty-explorer` front end, `query-service` module
  for live geometry and names, schematic capture for previews.
- **Discovery and admin**: search (dialog and filters), list / me, info, history, tags, cleanup,
  teleport, reload, module list / reload, version.
- **Persistence**: MyBatis mappers and migrations `V1…V24` (`MariaSchemaMigrator`).
- **Scheduled sweeps** (every minute): holding-account check, expired auctions and payments with
  refunds, finalisation and payout retries, lease expiry and termination, subregion deletion.
- **Companions**: Plan extension. The AreaShop importer is excluded from the build (does not
  compile against the current AreaShop dependency).

## Concurrency & Locking (see `concurrency-locking-plan.md`)
- [x] Per-region queue (`serializeByRegion`) over leases, purchases, setters, transfers,
  create/delete, rename/redefine, auction and offer writes, and the scheduler's lease work.
- [x] Auction row locks for bids, cancel and settlement, with under-lock re-validation.
- [x] Freehold-row locks for the offer and bid-payment lifecycles, buy, title transfer, deletion,
  fees and levies; offer/auction exclusivity enforced from both sides.
- [x] Holding account turns crash and payout failures into recorded, retried or admin-visible
  cases.
- [ ] `ConcurrencyTest` cases for bid-vs-settlement, bid-vs-cancel, offer place-vs-accept,
  pay-vs-finalize, contended `toggleOffers`.
- [ ] Keep the region → contract → auction lock order as guards are added.

## Known Issues / Open Items
- Backend tests require a running Docker daemon (Testcontainers MariaDB); live-server tests need
  Docker and Node.
- Open PRs as of 2026-12-19: #186 (party name prefixes in place of type flags, chosen over #187),
  #185 (Checkstyle gate for imports), #187 (narrower PAR-144 fix, to be closed once #186 merges).
- The AreaShop importer needs its dependency sorted out before it can rejoin the build.

## Notable Decisions (history)
- Interface-first domain API in `realty-backend-api`; `RealtyBackend` is the single
  business-logic contract.
- `double` for money, rounded to cents through `Money`.
- MyBatis (annotation mappers, text-block SQL) over JPA/Hibernate for SQL control.
- Incendo Cloud for commands; Configurate for YAML config.
- Treasury preferred over Vault (account parties, ledger metadata).
- Notifications delivered by separately installed modules, not by core (since 1.5.0 the
  PlayerNotifications category set is an enum).
- Web half is read-only; every write and every economy call stays in the plugin.
