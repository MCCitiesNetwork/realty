# Project Brief: Realty

## What It Is
Realty is a real-estate economy for Paper servers, built on WorldGuard regions. Players and
administrators buy, sell, rent, auction and make offers on protected regions; money moves through
an economy provider (Hibernia Treasury preferred, Vault fallback) and all state is persisted in
MariaDB. Current line: **2.5.x** (`2.5.1-SNAPSHOT` on `main`).

The plugin declares `api-version: 26.1.2` and runs on Paper **26.3** (WorldGuard 7.0.20 needs it).
It compiles to **Java 25**.

The repository also holds a read-only web half: `realty-rest` (a standalone `/v1` HTTP API over
the Realty database) and `realty-explorer` (its React front end).

## Core Goals
- Wrap WorldGuard regions as tradeable "realty": **freehold** (owned outright) and **leasehold**
  (rented).
- Support several ways to trade: fixed-price buy, instalment-paid offers, timed auctions with
  instalment-paid bids, and time-limited leases with renewals.
- Let any **party** hold land: a player, a Treasury account (government, business or system) or a
  permission group mapped to an account.
- Keep WorldGuard owner/member lists and region flags in sync with realty state, and show that
  state on interactive signs.
- Persist everything durably and migrate the schema forward automatically.
- Integrate with the server economy, sale fees and levies, and optional property tax.

## Scope
- **Region lifecycle**: register (freehold/leasehold), transfer, rename, redefine, delete,
  subregions (create, redefine, delete when the lease ends).
- **Sales (freehold)**: fixed-price `buy`; offers (send / accept / pay in instalments / withdraw /
  reject / toggle, with inbox/outbox); auctions (create / bid / paybid / cancel, with bidding and
  payment windows and expiry sweeps). Instalments wait in a **holding account** until the sale
  completes.
- **Leases (leasehold)**: rent, extend (renewals, capped by permission), unrent (prorated refund),
  landlord termination with notice, automatic expiry, tenant requests to change terms.
- **Terms and parties**: `/realty set` / `unset` for price, duration, max renewals, titleholder,
  tenant, landlord and authority, acting for the party that holds the region.
- **Fees**: levies configured in `fees.yml`, and fees players attach to a sale.
- **Agents**: titleholders invite agents (sanctioned auctioneers) per region.
- **Presentation**: interactive signs, per-state region profiles (WG flags and sign text),
  MiniMessage localisation, and a synchronous `RealtyNotificationEvent` delivered by adapter modules.
- **Admin / QoL**: tags, search (dialog and filters), history, list/me, teleport, info, reload,
  cleanup, schematic capture for the web preview.
- **Companions**: adapter modules (chat, EssentialsX mail, PlayerNotifications, query-service),
  the Plan extension, the web half. The AreaShop importer is excluded from the build.

## Non-Goals / Constraints
- Monetary values are `double`, rounded to whole cents through `Money` (no `BigDecimal` in the
  domain API).
- Every economy operation runs in the plugin process. The web half reads the database only.
