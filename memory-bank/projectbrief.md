# Project Brief: Realty

## What It Is
Realty is a PaperMC 1.21.8 plugin (Java 21) that layers a full real-estate economy on top of WorldGuard regions. Players and administrators can buy, sell, rent, auction, and make offers on protected regions; money is handled through an economy provider (Treasury preferred, Vault fallback) and all state is persisted in MariaDB. Current version **1.3.2**.

## Core Goals
- Wrap WorldGuard regions as tradeable "realty": **freehold** (owned outright) and **leasehold** (rented).
- Support multiple transaction modes: fixed-price buy, instalment-paid offers, timed auctions with instalment-paid bids, and time-limited leases with renewals.
- Keep WorldGuard owner/member lists and region flags in sync with realty ownership state, and surface state on interactive signs.
- Persist everything durably and migrate the schema forward automatically.
- Integrate with server economy (including government/treasury account routing) and optional property taxation.

## Scope
- **Region lifecycle** — register (freehold/leasehold), transfer, delete, subregions.
- **Sales (freehold)** — fixed-price `buy`; offers (send / accept / pay in instalments / withdraw / reject / toggle, with inbox/outbox); auctions (create / bid / paybid / cancel, with bidding + payment windows and expiry sweeps).
- **Leases (leasehold)** — rent, extend (renewals), unrent (prorated refund), automatic expiry; landlord/tenant/duration/max-renewal admin.
- **Agents** — title holders invite agents (sanctioned auctioneers) per region.
- **Presentation** — interactive region signs, per-state region profiles (WG flags + sign text), localised MiniMessage output, a synchronous `RealtyNotificationEvent` delivered by adapter modules.
- **Admin / QoL** — tags, search (dialog + filters), history, list/me, teleport, info, reload, cleanup.
- **Optional companion modules** — AreaShop importer, Plan analytics extension.

## Non-Goals / Constraints
- Monetary values are `double` (no `BigDecimal` in the domain).
- Economy is single-process (the plugin) today; a planned web UI / REST API will handle auctions/bidding and read-only operations only (no economy, no leases).
