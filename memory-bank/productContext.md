# Product Context: Realty

## Why It Exists
Servers (DemocracyCraft / MCCitiesNetwork) need a player-facing property market on top of
WorldGuard: land that can be bought, sold, rented and auctioned with real in-game money, where
ownership is enforced through WorldGuard and shown through signs, notifications and a web map,
without staff editing regions by hand.

## Who Uses It
- **Players**: buy and rent property, bid in auctions, make and pay offers in instalments, manage
  their own regions (`/realty me`, signs, tags), set the terms of land they hold.
- **Titleholders and agents**: set prices, accept or reject offers, run auctions, invite agents
  (sanctioned auctioneers).
- **Landlords**: set lease terms, answer tenants' requests to change terms, terminate leases,
  carve out and sublet subregions.
- **Accounts and groups**: a Treasury government, business or system account, or a permission
  group mapped to one, can hold land. Who acts for it is set by `account-managers` (members or
  authorizers).
- **Admins**: register, transfer, rename, redefine and delete regions; configure profiles, flags,
  signs, tags, fees and taxes; reload config; settle payments that need a hand.

## What It Does (user-facing)
- **Freehold (ownership)**: fixed-price `buy`; an offer flow (toggle on → send → accept → pay
  instalments → finalise) with inbox/outbox; an auction flow (create → bid → paybid instalments)
  with bidding and payment windows. A buyer who misses a deadline is refunded from the holding
  account and the auction passes to the next bidder down.
- **Leasehold (renting)**: `rent` for a fixed duration, `extend` to renew (bounded by max
  renewals and the landlord's extension cap), `unrent` for a prorated refund, landlord termination
  with a notice period, automatic expiry. A tenant's change of terms is a request the landlord
  accepts or rejects (`/realty modify`).
- **Fees**: operator levies and player-attached fees, quoted to the buyer before they pay and paid
  out from the holding account when the sale completes.
- **Signs**: interactive realty signs show state and price and run click commands.
- **Economy**: Hibernia Treasury (preferred, ledger metadata, account parties) or Vault
  (fallback, players only); optional daily property tax.
- **Notifications**: core renders a message and fires `RealtyNotificationEvent`; an adapter module
  delivers it (chat, EssentialsX mail or PlayerNotifications). Without one, players are told
  nothing.
- **Discovery**: `search` (dialog and filters), `list` / `me`, `info`, `history`, region tags, and
  the web explorer with a map and schematic previews.

## Money Handling
All amounts are `double`, rounded to cents by `Money`. Direct purchases and rentals go DB-first →
pay → roll back on failure. Auction and offer instalments are paid into the holding account; when
the last arrives the title transfers and the holding account pays the seller and each fee. Failed
payouts and refunds are retried every scheduler run, up to 24 times. Operations on one region run
one at a time. See `systemPatterns.md` and `concurrency-locking-plan.md`.
