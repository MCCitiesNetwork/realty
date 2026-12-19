# Active Context: Realty

_Last updated 2026-12-19._

## Current Work Focus
`main` is `2.5.1-SNAPSHOT`, after the 2.5.0 release (extension caps, members removed when a lease
ends, PlayerNotifications push delivery, lighter chunk loading). Work in flight:

- **Party names (PR #186)**: replaces the `--government` / `--business` / `--system` / `--group`
  flags with prefixes (`plr:`, `gov:`, `bus:`, `sys:`, `grp:`, `#id`, quoted names). A bare name is
  looked up as every type and refused when more than one type has it. Fixes PAR-144 (a bare
  government name assigning a player's personal wallet). Chosen over #187, which only refused
  player/government collisions. Breaking for commands, `settings.yml`/`fees.yml` entries without a
  `type`, and three message keys.
- **Import checks (PR #185)**: Checkstyle gate for unused, star, redundant and misordered imports.
  Needs a rebase: `DurationCompletionTest` from #184 breaks the rules.
- **Live-server tests**: `realty-paper-e2e` runs a real Paper server with bots; specs so far cover
  the test harness and sign chunk loading.

## Architecture at a Glance
- Modules: `realty-backend-api` → `realty-backend` → `realty-paper-api` → `realty-paper`, plus
  adapter modules, the Plan extension and the read-only web half (`realty-rest`,
  `realty-explorer`). Details in `systemPatterns.md` / `techContext.md`.
- Flow: Cloud command → `RealtyPaperApi` (per-region queue, executors, WG sync, economy, signs,
  events) → `RealtyBackend` (`RealtyBackendImpl` + MyBatis) → MariaDB.

## Active Decisions & Considerations
- **The web half is read-only.** All writes and all economy calls stay in the plugin process, so
  the in-heap per-region queue is sufficient for economy-bearing flows; row locks cover auctions,
  offers, sales and fees in the database.
- **Treasury preferred over Vault.** Only Treasury supports account parties and ledger sources;
  Vault moves money between players only, so its holding account is a named `escrow` player.
- **Instalment sales go through the holding account**, and title transfers only once the buyer has
  paid in full.
- **Money is `double`**, rounded to cents through `Money`.
- **Every config file ships a `defaults/` reference copy**, rewritten on every start.

## Important Patterns & Preferences
- Java 25. **No wildcard or static imports**: explicit single-class imports only
  (`Assertions.assertEquals(...)`).
- **SQL in MyBatis mappers uses Java text blocks** (`"""`), never `+` concatenation.
- New SQL migrations must be registered in `MariaSchemaMigrator.DEFAULT_MIGRATIONS`.
- Bukkit permission checks (`hasPermission`) run on the main thread, never async.
- Use `DurationFormatter` for command output (never `Duration.toString()`).
- Optional region argument: `WorldGuardRegionResolver` (explicit argument or player location).
- Delete pattern: issue the DELETE and check the row count; no prior SELECT.
- Update `paper-plugin.yml` permissions whenever commands or permissions change.

See `CLAUDE.md` at the repository root for build commands, module rules and the full conventions.
