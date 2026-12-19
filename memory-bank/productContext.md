# Product Context: Realty

## Why It Exists
Servers (DemocracyCraft / MCCitiesNetwork) need a player-facing property market on top of WorldGuard: land that can be bought, sold, rented, and auctioned with real in-game money, where ownership is enforced through WorldGuard and surfaced through signs and notifications — without staff manually editing regions.

## Who Uses It
- **Players** — buy/rent property, bid in auctions, make/pay offers in instalments, manage their own regions (`/realty me`, signs, tags).
- **Title holders & agents** — set prices, accept/reject offers, run auctions; invite agents (sanctioned auctioneers) to act on a region.
- **Government / authorities** — hold freehold/leasehold authority, receive income routed to government treasury accounts, levy property tax.
- **Admins** — register regions, transfer/delete, configure profiles/flags/signs and tags, reload config.

## What It Does (user-facing)
- **Freehold (ownership)** — fixed-price `buy`; an `offer` flow (send → accept → pay instalments → auto-finalise) with inbox/outbox; an `auction` flow (create → bid → paybid instalments) with bidding and payment windows.
- **Leasehold (renting)** — `rent` for a fixed duration, `extend` to renew (bounded by max renewals), `unrent` for a prorated refund; automatic lease expiry.
- **Signs** — interactive realty signs show state/price and run click commands; text reflects the region's current state.
- **Economy** — payments via Treasury (preferred, with personal/government/business account routing) or Vault (fallback); optional daily property tax.
- **Notifications** — core renders and fires a `RealtyNotificationEvent`; delivery is via adapter modules (chat for online players, Essentials mail for offline players) for auction wins, payment expiries, lease expiry, etc.
- **Discovery** — `search` (dialog + filters), `list` / `me`, `info`, `history`, region `tag`s.

## Money Handling
All monetary values are `double`. The DB and the external economy are kept consistent by a **DB-first → pay → rollback-on-failure** orchestration, with ownership transfer for instalment purchases deferred until the final payment clears. Concurrent operations are serialized per region (leases, in-process) and per auction row (auctions/bids, at the database). See `systemPatterns.md` and `concurrency-locking-plan.md`.
