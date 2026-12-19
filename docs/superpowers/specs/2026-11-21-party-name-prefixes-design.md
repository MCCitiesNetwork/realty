# Party Name Prefixes — Design

Date: 2026-11-21
Status: Approved 2026-12-16. Revised 2026-12-16: a bare name is looked up as every type, not
only as a player; names with spaces are quoted.

## Purpose

A command that names a landlord, an authority, a fee recipient, a group's account or a listing's
party takes the name as one word and a separate type flag: `--government`, `--business`,
`--system` or `--group`. With no flag the name is a player. This has three problems:

1. **The flag is needed even when the name already says what it is.** `#123` names one Treasury
   account, whose type Treasury knows, yet `/realty set landlord #123` is refused as a player name
   unless `--business` (or the right flag) is added.
2. **A bare name can pay the wrong wallet.** Treasury's account resolution audit (upstream
   PAR-144, 2026-11-08) found players whose names are also active government accounts, among them
   `DCGovernmentOR` and `DCGovernmentAV`. `/realty set landlord DCGovernmentOR` without
   `--government` silently makes the player's personal wallet the landlord. Treasury now refuses
   such names in `/pay`, Vault, REST and ChestShop. Realty does not.
3. **One flag covers every name in the command.** `create freehold` and `register freehold` read a
   single type flag, so the titleholder and the authority cannot be of different types.

A business account can only be named if it is the sender's own. Treasury now has a global lookup
for a live firm's default account (`BusinessAccountLookup`, provided by the Business plugin), which
Realty does not use.

## Design

### The syntax

The four type flags are removed. A name is written in one of three ways:

- **A bare name** (`Steve`, `Interior`, `Acme`, `mayors`) is looked up as every type the argument
  accepts. If exactly one party matches, that party is used. If more than one matches, the name is
  refused and the message gives the prefixed forms to choose from. See *Bare names*.
- **A prefixed name** (`gov:Interior`) is looked up as that type only.
- **An account id** (`#123`), optionally with a prefix that checks its type (`gov:#123`).

| Typed | Resolves to |
| --- | --- |
| `Steve` | Whichever party has that name: a player, a government account, a firm, one of the sender's own system accounts, or a group. Refused if more than one has it (see *Bare names*). |
| `plr:Steve` | The player Steve, and nothing else. |
| `#123` | Treasury account 123, of whatever type it is. Refused if it is a personal account. |
| `gov:Interior` | The government account named Interior. |
| `gov:#123` | Account 123, which must be a government account. |
| `bus:Acme` | The default account of the live firm Acme, through `BusinessAccountLookup`. Without the Business plugin, the sender's own business account whose display name is Acme. |
| `bus:#123` | Account 123, which must be a business account. This names a firm's other accounts. |
| `sys:Name` | The sender's own system account whose display name is Name. |
| `sys:#123` | Account 123, which must be a system account. |
| `grp:mayors` | The group `mayors`, mapped with `/realty group map`. |
| `"Acme Inc."` | A bare name with a space in it. Looked up as every type, like `Acme`. |
| `bus:"Acme Inc."` | The firm `Acme Inc.`, and nothing else. |

Rules:

- A prefix is matched without regard to case (`GOV:Interior` works). The name after it keeps the
  matching that its lookup already uses.
- Anything before the first `:` is a prefix. Minecraft player names, firm names and account
  display names cannot contain `:` or `#` (Business allows letters, digits, spaces, `_`, `.` and
  `-`), so none of them can be mistaken for a prefix or an id.
- A name with a space in it is written in double quotes: `"Acme Inc."`, or with a prefix,
  `bus:"Acme Inc."`. The prefix goes outside the quotes. Quotes may be used around any name, with
  or without a space.
- Text inside quotes is always a name. It is never read as a prefix or an id, so a group whose
  name contains `:` can be written `grp:"a:b"`. Realty quotes a name it writes for a sender (a
  suggestion, a page link, a choice) when it has a space or a `:`, or starts with `#`, so that it
  reads back as the same name (`PartyName.quoteIfNeeded`).
- There is no escape character. No firm, account or player name can contain `"` or `\`.
- An opening quote with no closing quote is refused with `party.unclosed-quote`. Empty quotes
  (`""`, `bus:""`) are refused as an empty name. The closing quote must end the argument: `"Acme"x`
  is refused.
- An unknown prefix (`x:foo`) is refused, and the message lists the valid prefixes.
- `plr:#123` and `grp:#123` are refused with `party.name-not-id`: a player and a group have a name,
  not an account id. No player or group name can contain `#`, so `#` always means an id.
- An id is written with `#` (`bus:#123`, not `bus:123`), so that a firm whose name is all digits is
  never read as an id. `#` already means an account id in Realty. It is followed by digits only:
  `#abc`, `#+5`, `#-5` and an id too large to be one are refused with `party.invalid-id`.
- A prefix limits the lookup to its type. It is needed only when a bare name matches more than
  one party, or when the sender wants to be sure a name cannot resolve to another type.

**Why three letters each rather than one:** every prefix (`plr:`, `gov:`, `bus:`, `sys:`, `grp:`)
can be read on sight, none can be confused with another, and all have the same shape. In
particular, `g:` could mean either government or group. Before 2.0.0, `g:<group>` named a group in
`/realty add` and `/realty remove`. `g:` is now no prefix at all, so an admin who still types the
old form is refused with `party.unknown-prefix`, which names `grp:`. It never resolves to a
government by mistake. One-letter `p:` and `b:` are not accepted as aliases, so there is one way to write
each type.

**Why the flags are removed rather than kept as aliases:** one syntax is easier to explain, to
suggest and to test. The owner prefers removing an old syntax to keeping two forms (the 2.0.0
removal of `g:` and of `list --player` were the same choice).

### Commands affected

Each of these loses `--government`, `--business`, `--system` and `--group`. The name argument or
`--<role>` flag value accepts a prefixed name instead.

| Command | Name |
| --- | --- |
| `/realty create leasehold … [--landlord <name>]` | landlord |
| `/realty create freehold … [--authority <name>]` | authority |
| `/realty register leasehold … [--landlord <name>]` | landlord |
| `/realty register freehold … [--authority <name>]` | authority |
| `/realty set landlord <name> [region]` | landlord |
| `/realty set authority <name> [region]` | authority |
| `/realty fee approve <recipient> [region]` and `fee reject` | recipient |
| `/realty list [name]` (and its category forms) | the party listed |
| `/realty group map <group> <account>` | the group's account |

The page links of `/realty list` name the party already found in a form one lookup finds again
(`gov:#12`, `grp:mayors`, `plr:Steve`), not the name as typed, which may be a bare name that every
type is searched for on each click. The resolver builds that name with the party: a
`Resolution.Resolved` carries `party` and `name`, the inverse of resolving, made by one factory per
kind of party (`player(uuid, foundBy)`, `account(id, kind)`, `group`), as only the resolver knows
the name a player was found by. `ListCommand` takes it through `PartyArguments.resolveNamedThen` and
shows it with `PartyName.typed()`, the inverse of parsing.

`--titleholder` on `create freehold` and `register freehold` stays a player argument. A non-player
titleholder is stage 2 of treasury parties. Because each name now carries its own type, the
stage 1 rule that one type flag covers the whole command no longer exists, and stage 2 needs no
special rule for it.

`/realty group map` used to require a type flag. It now requires the account argument to resolve to
an account: `#123`, `gov:`, `bus:`, `sys:`, or a bare name. A bare name is looked up there as the
three account types only, because a player or a group cannot be a group's account. `plr:` and
`grp:`, and an untyped `#<id>` of a type the argument does not take, are refused with
`party.not-accepted`, which lists the prefixes the argument takes. Every argument that takes fewer
than all five types refuses the others with this one message.

In the same way, `--titleholder` accepts players only, so a bare name there is looked up as a
player only, as today.

### Bare names

With Treasury present, a bare name is looked up as each type the argument accepts:

| Type | Matches when |
| --- | --- |
| Player | An online player has the name, or a cached offline player who has played before (today's lookup). |
| Government | A non-archived government account has it as its display name (`getGovernmentAccountByName`). |
| Business | A live firm has the name (`BusinessAccountLookup.findDefaultAccount`). Without the Business plugin: one of the sender's own business accounts has it as its display name. |
| System | One of the sender's own system accounts has it as its display name. |
| Group | A group mapped with `/realty group map` has the name. |

- **Exactly one type matches:** the name resolves to that party, unless its account has an
  `AccountProblem` (see below), which is refused with that problem's message. An archived account
  is never a match, so in practice this is an account that requires authorization, or a firm's or
  a group's account that is now of another kind or (for a group) archived.
- **No type matches:** refused with `party.not-found`.
- **More than one type matches:** refused with `party.ambiguous-name`, which lists the prefixed
  form for each match, such as `plr:Acme` or `bus:Acme`.
- **Two of the sender's own accounts of one type share the display name:** refused with today's
  `party.account-ambiguous`, which asks for `#<id>`.

Every accepted type is looked up even after one matches, because a name is safe to use only when
no other type has it. Archived accounts and firms that are no longer live are not matches, so they
never make a name ambiguous. Nor does a group (or firm) whose account is gone, archived or of
another kind, as no form of the name could use it; it gives its own refusal only when nothing else
has the name. An archived account can still be named by `#<id>`, and is refused with
today's `party.archived-account`. An account that requires authorization does count: it is live,
and its owner can lift the requirement, so skipping it would let a bare name it shares with a
player resolve silently to the player, the wrong-wallet case this design exists to prevent. Its
match is refused with `party.requires-authorization`. Suggestions still leave it out, as they offer
only names that can be used now.

Without Treasury, only players are looked up, as today: a bare name is looked up as a player alone,
if the argument takes players, by the same path as with Treasury. A bare name that is no player is therefore refused with `party.not-found`, as it
is with Treasury; `plr:Ghost` is refused with `party.player-not-found`. Where the argument takes no
players, as under `group map`, the name is refused with `party.requires-treasury`.

**Why refuse rather than prefer one type:** Treasury's account resolution policy (upstream
PAR-144) is that an untyped name matching both a known player and an active government account
must be refused unless the integration has a defined routing rule, and that a failed lookup must
never be recovered by paying another account type. Treasury's own `/pay` follows it in the same
way as this design: a bare name pays a known player, or else the government account with that name,
and a name that is both is refused with `treasury.pay.ambiguous` (PAR-142; see PAR-589). Realty
applies the same rule to more types. Looking up every type at once and requiring exactly one match
does not recover from a failed lookup: a name that matches nothing is refused, and so is a name that
matches more than one type.

**Why a confirmation names the type:** a player who has never joined the server is no match,
because Realty's player lookup uses the server's player cache. If an admin types such a player's
name and a firm has the same name, the firm is the only match and is used. The admin sees this,
because `PartyNames.display`, which fills every party placeholder, already shows a party that is
not a player as `<name> (<type>)`, for example `Acme (business)` or `mayors (group)`. No change is
needed for it.

### Code structure

All in `realty-paper`. The party types, which settings, fees, economy and util use as well as the
commands, are in the package `io.github.md5sha256.realty.party`: `PartyType`, `PartyName`,
`ParsedPartyName`, `PartyRefusal`, `PartyPlaceholders`, `PartyResolver`, `FirmLookup` and
`TreasuryAccountKinds`, the one mapping of Treasury's account types to Realty's kinds. Economy
depends on the party package, not the other way round. A party in `settings.yml` or `fees.yml`
resolves through `PartySetting.resolve(key, lookup, errors)`, which both the defaults and the levy
catalog call; each passes the lookup, so the catalog can share one per compile. What only
commands use (`PartyArguments`, `PartyNameParser`, `PartySuggestions`) is in
`io.github.md5sha256.realty.command.util`. The party package depends on no command class.

- **`PartyType`** replaces `PartyFlag`. Values: `PLAYER`, `GOVERNMENT`, `BUSINESS`, `SYSTEM`,
  `GROUP`, each with its prefix (`plr`, `gov`, `bus`, `sys`, `grp`). `settings.yml` keeps reading
  `type: government` and the other lower-case names into it. `player` becomes a valid `type` too.
  Each type states its prefix and its name (`typeName`) itself rather than deriving them from the
  constant's name. `ACCOUNTS` holds the types named by an account id, onto which `of(AccountKind)`
  maps each kind; there is no separate per-type account kind to keep in step with it. `byPrefix`
  returns `Optional`: no public method of this change returns `null`, as the project asks of public
  API.
- **`PartyName`**, a new sealed interface for what the sender typed, with one record per form, so
  that no component is ever `null`: `Bare(name)`, `Typed(type, name)`, `Id(accountId)` and
  `TypedId(type, accountId)`, whose constructor refuses a type that is not an account type.
  `PartyName.parse(String)` returns a sealed `ParsedPartyName`, which is either a `PartyName` or a
  `PartyRefusal(String messageKey, String name, Map placeholders)`, where `name` is the part at
  fault and fills `<name>`. Parsing does no I/O and is unit-tested on its own. The resolver
  switches over the four forms.
  `PartyName.argumentLength(String)` says where an argument ends (see `PartyNameParser`), so that
  one class reads the whole grammar.
- **`PartyResolver.resolve(PartyName, Set<PartyType> accepted, @Nullable UUID sender)`** replaces
  `resolve(String, PartyFlag, UUID)`. `accepted` is the set of types the argument takes: all five
  for most roles, the three account types for `group map`, `PLAYER` for `--titleholder`. A
  prefixed name whose type is not in `accepted` is refused with `party.not-accepted`.
  - an account id, with or without a type: `getAccountById`. No account with the id is
    `party.unknown-id`. A personal account is refused with `party.personal-account-id`, typed or
    not. An account of another type than the prefix says is `party.type-mismatch`. An account whose
    type the argument does not take is `party.not-accepted`. Any other account resolves to
    `Party.account(id, kind)` after the existing archived and requires-authorization checks.
  - Whether an account found can be a party is one rule, `AccountProblem.of(account, kind)`: of
    the kind, then not archived, then needing no authorization. The resolver refuses each problem
    with its message, `PartyWallets` refuses to pay with it, and the suggestions leave out every
    account that has one, so tab completion never offers a name the resolver refuses.
  - no type and a name: the lookup in *Bare names*, over the types in `accepted`. Each type's
    lookup is the same one its prefix uses below, except that "no match" counts the type out
    instead of refusing.
  - `PLAYER`: today's player lookup.
  - `GOVERNMENT` with a name: `getGovernmentAccountByName`, as today.
  - `BUSINESS` with a name: through `FirmLookup`, an interface Realty owns, so that a server
    without Treasury builds `PartyResolver` with `FirmLookup.NONE`. `BusinessFirmLookup`, built only when Treasury is
    present, loads `BusinessAccountLookup` from Bukkit's `ServicesManager` at each
    `FirmLookup.current()` (Business enables after Realty, and may be reloaded); without Treasury,
    `FirmLookup.NONE` is used. One resolution calls `current()` once and uses the firms it returns
    for every lookup, so that all of them see Business in the same state. A Treasury from before
    `BusinessAccountLookup` gets `FirmLookup.NONE` too, with a warning, rather than failing when a
    firm is first named (`BusinessFirmLookup.isSupported`). If
    Business is present and returns an id, that account is used. If it is absent, the sender's own
    accounts are searched by display name, as today. If it is present and finds no firm, the name
    is refused: Treasury does the same, so that a released firm name cannot reach an archived
    firm's accounts.
  - `SYSTEM` with a name: the sender's own accounts, as today.
  - `GROUP`: today's group lookup.
  - A name of a type searched among the sender's own accounts (`sys:`, and `bus:` without
    Business) from the console, which has none, is refused with `party.console-needs-id`, which
    asks for `#<id>`.
  - Each type is found by one method, which a prefixed name and a bare name share. One resolution
    reads the sender's accounts at most once, though a bare name searches them for two types.
  - A refusal is a `PartyRefusal(messageKey, name, placeholders)`, where `placeholders` holds only
    the placeholders its message uses besides `<name>`: `<type>`, `<types>` or `<choices>`, named in
    `PartyPlaceholders`. One record is the refusal case of both `ParsedPartyName` and
    `PartyResolver.Resolution`, so a parse refusal and a lookup refusal are shown by one method
    (`PartyArguments.message`) and logged by one (`PartyRefusal.describe`), each with all its
    placeholders.
    No placeholder repeats the name: a player that is not found is `party.player-not-found`, which
    shows `<name>`.
  - Whether a type is searched among the sender's own accounts is one rule
    (`searchesOwnAccounts`), used both to look the name up and to choose the console's refusal.
  - Without Treasury, every path the resolver and the suggestions can take on such a server runs
    no Treasury code: each Treasury call sits behind a check that Treasury is present. Rather than
    hide Treasury behind a Realty-owned copy of its account model, `PartyWithoutTreasuryTest` runs
    every such path through a class loader that cannot see Treasury.
- **`PartyFlags` is renamed `PartyArguments`.** It keeps `nameFlag`, `resolveOrDefault`,
  `resolveThen`, and `message`, which shows any `PartyRefusal`, and gains `resolveNamedThen`, which
  passes on the whole `Resolved` for a caller that needs its name and stays on the database
  executor, as the list command's next step reads the database; `resolveThen` still continues on
  the main thread. It loses `addTo`, `read` and `Read`. `resolveOrDefault` and
  `resolveThen` lose their `PartyFlag` parameter. `resolveOrDefault` loses the
  type-flag-without-name branch.
- **Suggestions** move to a new class, `PartySuggestions`, with `parties()`, `accounts()` and
  `groups()`. They offer players by name, and the sender's accounts and mapped groups both by their
  bare name and prefixed: `Interior` and `gov:Interior`, `"Acme Inc."` and `bus:"Acme Inc."`,
  `mayors` and `grp:mayors`. The bare name is the one to use unless another party has it; the
  prefixed form settles that case. A text already offered (a player and an account of the same
  name) is offered once. An account with a blank display name is offered as `gov:#id` and so on.
  With Business, a business account is offered as `bus:#id` only, with its display name as the
  tooltip: `bus:` then names a firm by the firm's name, and Business names the firm's account after
  the firm (`Acme Corporate Account`), so the account's display name would find no firm, or
  another firm whose name it is. Without Business, a business account is offered by name, as `bus:`
  then searches the sender's business accounts by display name.
  `accounts()` offers only the account forms. `groups()` serves `/realty group map` and `unmap`,
  whose `<group>` argument is a group's own name, not a party, so it offers the names alone
  (`mayors`), from the same read as the parties' `grp:` forms. As for Realty's other suggestions, a
  player the sender cannot see is left out, and at most 20 that start with the typed argument are
  given. `PartyName.lastArgument` finds that argument, so a quoted name typed past its space still
  matches. Each typed form comes from `PartyType.typed` and
  `typedId`, so suggestions and refusals write a name as `PartyName` reads it. A client asks for
  suggestions at every key typed, so each sender's accounts and the group mappings are kept for 5
  seconds (`ExpiringCache`, in `util`, which `PartyNames` now uses too, and which drops expired
  entries at most once per lifetime). What is kept is the read itself, a future, so that a
  request made while a read is in progress waits for it rather than starting another on the
  database executor, which every database task shares (`ExpiringReads`, in `util`, which owns
  sharing a read in progress and dropping a failed one). A fresh answer
  is given at once. A read that fails offers nothing, leaves the other suggestions, and is dropped
  from the cache, so the next request reads again.
- **`DefaultParties`** (`realty-paper/.../settings/DefaultParties.java`) resolves each setting
  through `PartySetting.resolve`, which builds a `PartyName` from `name`, `uuid` and `type` and
  calls the new `resolve`, as the console. Its own checks of the type
  are gone: a non-player type for a player-only setting is refused by the resolver with
  `party.not-accepted`, and a system account by name with `party.console-needs-id`. `bus:` names a
  firm globally when Business is present. The error line logged for a setting names the message
  key and the refusal's placeholders, such as the choices of an ambiguous name. A `name: "#12"` with no `type`
  is now valid and resolves to account 12 of any type, as on the command line. A `name` with no
  `type` is a bare name, looked up as every type (found as anything but a player, it is used but
  logged as a warning, because before this design it meant a player), with no sender (so no system account, and no
  business account unless the Business plugin is present). `type: player` limits it to players.
  A YAML value is already one whole string, so `name: Acme Inc.` needs no quotes in the file.
  `PartyName.fromSetting` reads the whole value as the name when `type` is set, and reads it as
  typed when it is not, so that `name: gov:Interior` keeps its prefix.
- **`PartyNameParser`** reads a quoted name. Today it reads one word. It now reads one argument,
  as long as `PartyName.argumentLength` says: if the argument starts with `"`, or with a prefix and
  `:` followed by `"`, up to the closing quote and on to the next space or the end of the input.
  Otherwise it reads one word, as today. It returns the argument as typed, quotes included, and
  leaves the rest of the input for the next argument (`"Acme Inc." plot1` leaves `plot1`). An
  unclosed quote reads the rest of the input, and text after a closing quote is read with it
  (`"Acme"x`); `PartyName.parse` then refuses either with `party.unclosed-quote`, a message from
  `messages.yml`, rather than Cloud failing the parse with its own. `PartyName.parse` strips the
  quotes and does the rest, so the quoting rules stay unit-testable without Cloud. The Brigadier mapping is unchanged: a party name
  is already registered as `greedyString()`, which passes `#`, `:`, `"` and spaces through to Cloud.

### Messages

`messages.yml`, under `party:` and `group:`:

| Key | Change |
| --- | --- |
| `party.multiple-type-flags` | removed |
| `party.type-flag-without-name` | removed |
| `group.account-flag-required` | removed, replaced by `party.not-accepted` |
| `party.not-accepted` | new: "`<name>` cannot be used here. Name a party with `<types>`." `<types>` lists the prefixes the argument takes, such as `gov:, bus:, sys:`. |
| `party.unknown-prefix` | new: "`<name>:` is not a type. Use `<types>`, or `#<id>` for any account." `<name>` is the unknown prefix; `<types>` lists every prefix, from `PartyType`, so a server's own copy of the file never lists stale ones. |
| `party.player-not-found` | new: "Player `<name>` has never played on this server." The resolver's own key, so that its refusals all show the name as `<name>`. `common.player-not-found` is unchanged for other commands. |
| `party.name-not-id` | new: "`<name>` is an account id, but a player or a group is named by its name: write `plr:<name>` or `grp:<name>`." |
| `party.invalid-id` | new: "`<name>` is not an account id: write `#` and then digits only." |
| `party.unknown-id` | new: "No account has the id `<name>`." An id is unique across types, so this message has no `<type>`. |
| `party.console-needs-id` | new: "A `<type>` account is found by its name among your own accounts, and the console has none: write `#<id>` instead of `<name>`." |
| `party.unclosed-quote` | new: "A quoted name must end with its closing quote: write `"<name>"`." |
| `party.empty-name` | new: "Write a name after `<name>`." For empty quotes or a prefix with nothing after it; `<name>` is what was typed. |
| `party.personal-account-id` | new: "Account `<name>` is a player's personal account. Name the player instead." |
| `party.ambiguous-name` | new: "`<name>` could mean more than one party: `<choices>`. Write one of them." `<choices>` lists the prefixed form of each match, such as `plr:Acme`, `bus:Acme`. |
| `party.not-found` | new: "No player, account or group named `<name>` was found." |
| `party.unknown-account` | reworded: "For a business or system account that is not yours, write `#<id>`" becomes "For a system account that is not yours, write `sys:#<id>`". `bus:` names any live firm, so the business case goes. |
| `party.type-mismatch` | unchanged text. `<type>` is filled from `PartyType` instead of the flag. |
| `party.unknown-account`, `party.account-ambiguous` | a literal `#<id>` in the text is escaped as `#\<id>`, as in the new keys, so MiniMessage never reads it as a tag. |

Each refusal fills only the placeholders its message uses, so no message shows an unfilled tag; a
test renders every party message with the placeholders the resolver gives it.

Existing `messages.yml` files on servers keep the removed keys harmlessly. The new keys fall back to
the defaults, as the localisation convention already handles.

### Startup order

Business soft-depends on Realty, so it enables after Realty and registers `BusinessAccountLookup`
only then, and again whenever it is reloaded. A firm named by its name in `settings.yml` or
`fees.yml` can only be found once it has.

- **Levies** compile at once while Realty enables, so that no sale can lock its fees before the
  levies are known. When Treasury is installed, `FirmLookupRegisteredListener` listens for
  `ServiceRegisterEvent` of `BusinessAccountLookup`, and the levies compile again at once when it
  fires before the first tick, so that a firm recipient is in the catalog before any player can run
  a command. When it fires later (a Business reload), a catalog is already in use, so the levies
  recompile in the background and report, as a reload of `fees.yml` does.
  `ConfiguredLevyCatalog.compile` returns what is wrong with `fees.yml` as data, beside the
  catalog. One compile resolves each distinct recipient name once, however many levies pay it, as
  a bare name costs up to one lookup per party type and the startup compile blocks the main thread;
  each levy still reports its own error. A compile before the first tick logs nothing, as a firm recipient would be reported
  missing before Business registers. The first tick compiles again in the background and reports,
  as a reload does, so the report is that of a compile that could see every plugin. Only a
  background compile reports, so the report, which reads the levy choices from the database, never
  runs on the main thread.
  Unregistering the lookup compiles nothing: a recipient already resolved keeps its account id,
  which stays valid, and Business unregisters at every shutdown.
- **Default parties** are resolved on the first server tick, by a task Realty schedules while it
  enables (`BukkitScheduler.runTask`, as Realty already does for `Occlusion::learnEveryMaterial`).
  Every plugin has enabled by then. Once the first tick has run, Business registering its lookup
  (a reload) resolves them again. Until they resolve, the commands that need a default refuse, as
  they already do while the background resolution runs.
- Both apply only the newest result (`NewestWins`, in `util`), so that an older run that finishes
  after a newer one on the database executor's several threads is dropped.

### Treasury dependency

No `treasury-api` bump is needed. The pinned build (`2026.11.38.1-gf6a41413b320`) already has
`getGovernmentAccountByName`, `getAccountsByMember`, `getAccountById` and `BusinessAccountLookup`.
An earlier draft of this design bumped the API for `TreasuryApi.hasGovernmentNameCollision(UUID)`
(upstream PR #216) and caught `AbstractMethodError` on older servers. The bare-name lookup checks
government names itself, so neither is needed.

## Conventions that apply

- **Commands** (`paper-plugin-playbook:commands`): flags removed, argument syntax changed,
  suggestions changed. No permission node changes.
- **Localisation** (`paper-plugin-playbook:localisation`): the message keys above. Every new key
  is added to `MessageKeys` and `messages.yml`, and is checked by the existing message-key test.
- **Threading** (`paper-plugin-playbook:threading`): resolution already runs on the database
  executor through `resolveThen`. The new `ServicesManager` and Treasury calls stay there,
  including the up to five lookups for a bare name. They run one after another: running them at
  once would take up to five of the database executor's threads for one command, for little gain.
  The one exception is the levy compile when Business registers its lookup before the first tick,
  which blocks the main thread as the compile at enable already does, for the reason given in
  *Startup order*; it reports nothing, as the first tick does. Once a catalog is in use, a later registration (a Business reload) compiles in the background, as a
  reload of `fees.yml` does.
- **Configuration** (`paper-plugin-playbook:configuration`): `settings.yml` keeps its keys and
  `type:` values, so no server needs to edit it. `player` and an untyped `#<id>` are new accepted
  values. The shipped defaults are added to `settings.yml` by top-level key only
  (`ConfigDefaults.mergeTopLevelKeys`): a default the operator wrote is kept whole. Merging at every
  depth, as before and as `messages.yml` still is, added the shipped default's `type: government`
  to an untyped `{ name: "bus:Acme" }`, or to a player's `{ name: Steve }`, and wrote it back.
- **Release** (`paper-plugin-playbook:release`): removing command flags breaks admins' habits,
  scripts and command blocks. The public API (`realty-paper-api`, `realty-backend-api`) is
  unchanged. Whether that makes the next release 3.0.0 or 2.5.0 is decided at release time. The
  release notes list the removed flags with their prefix replacements either way, and say that
  groups are `grp:`, not the pre-2.0.0 `g:`.

## Error handling

- Parse errors (unknown prefix, `plr:#id` and `grp:#id`, an empty name after a prefix, `#` without
  digits only, an unclosed quote, empty quotes, text after a closing quote) are refused before any
  I/O, with the messages above.
- Lookup failures keep today's messages for prefixed names and ids: unknown account, ambiguous own
  account, archived, requires authorization, type mismatch, group not mapped, player not found. A
  bare name that matches nothing gets `party.not-found`, and one that matches more than one type
  gets `party.ambiguous-name`.
- An exception from Treasury or the database while resolving ends the command with `common.error`,
  as `resolveThen` already does.
- Without Treasury, any prefix other than `plr:`, any `#id`, and a bare name where the argument
  takes no players, is refused with `party.requires-treasury`, as the type flags are today.

## Testing

Unit tests in `realty-paper/src/test/java/io/github/md5sha256/realty/party/` and
`.../command/util/`:

- **`PartyNameTest`** (new): every row of the syntax table, case-insensitive prefixes, an unknown
  prefix, `grp:#1`, `plr:#12`, `bus:`, `#`, `#abc`, `#+5`, `#-5`, an id too large, `bus:#` and a
  name containing a second `:`; the record's invariants; `fromSetting` with and without a type;
  `argumentLength` for each kind of argument. Quoted:
  `"Acme Inc."`, `bus:"Acme Inc."`, `"Acme"` (same as `Acme`), `"#12"` and `"gov:x"` read as
  names, `grp:"a:b"`, `""`, `bus:""`, `"Acme`, `"Acme"x` and `GOV:"Interior"`.
- **`PartyNameParserTest`** (new): the argument boundary. `"Acme Inc." plot1` and
  `bus:"Acme Inc." plot1` each read the quoted argument and leave `plot1`; `Acme plot1` reads one
  word; `"Acme Inc.` with no closing quote reads the rest, for `PartyName` to refuse.
- **`PartyResolverTest`** (moved to the `party` package and extended): an untyped `#id` of each account type; a personal `#id`
  refused; a bare name that matches only a player, only a government, only a firm, only an own
  system account and only a group, each resolved; a bare name that matches a player and a
  government, and one that matches a firm and a group, refused with both prefixed forms listed,
  and each prefixed form then resolved; a bare name that matches nothing refused with
  `party.not-found`; an archived government account with the name not counted as a match; a bare
  name under `group map` not matching a player of the same name; `bus:Name` through a
  `FirmLookup` that finds a firm, finds none, and is absent; `sys:Name`, and `bus:Name` without
  Business, from the console; the sender's accounts read once for a bare name; `party.not-accepted`
  for each restricted argument; the existing government, system, group and archived cases ported
  to `PartyName`.
- **`PartyFlagsTest`** becomes `PartyArgumentsTest`. **`PartyFlagsWithoutTreasuryTest`** becomes
  `PartyWithoutTreasuryTest`, which builds `PartySuggestions` and `PartyResolver`, and resolves a
  name, through a class loader that cannot see Treasury.
- **`PartySuggestionsTest`** (new): the prefixed and bare suggestions, their order, a business
  account offered by id with its name as the tooltip under Business, one failed read leaving the
  rest, each sender's accounts and the groups read once while fresh, and `groups()` offering
  group names without a prefix or quotes.
- **Untyped settings:** `DefaultPartiesTest` and `FeesConfigTest` check the warning for a name found
  as anything but a player, and none for a player or a name with its type.
- **`ConfigDefaultsTest`** (new): a setting the operator wrote gains no key from its default, a
  missing setting is added, and `messages.yml`'s merge still adds a key inside a section.
- **`ExpiringCacheTest`**, **`ExpiringReadsTest`**, **`NewestWinsTest`**, **`BusinessFirmLookupTest`**,
  **`FirmLookupRegisteredListenerTest`**, **`TreasuryAccountKindsTest`**, **`AccountProblemTest`**
  and **`PartyTypeTest`** (new), for the classes of the same names. `PartyTypeTest` also checks that `PartyType.of` maps
  the account kinds one to one onto `PartyType.ACCOUNTS`. `PartyResolverTest` checks that the name
  a resolution carries is the prefixed form one lookup finds again.
- **`FeesConfigTest`** checks the errors `ConfiguredLevyCatalog.compile` returns.
- **`PartyFlagPositionTest`** becomes `PartyNamePositionTest`: the same positions with prefixed and
  quoted names through real Cloud commands, a prefixed quoted name as a `--landlord` value, and an
  old type flag refused.
- The startup order is checked live (step 7 below): the plugin lifecycle does not run under JUnit.
  The parts it is built from (`NewestWins`, the listener, the compile's errors) are unit-tested.
- **`PartyNameBrigadierTest`** gains `bus:Acme`, `gov:#12`, `grp:mayors` and `bus:"Acme Inc."`
  cases for each command that takes a party name, beside its existing `#` cases, including a
  quoted name followed by a region and a quoted name as a `--landlord` or `--authority` value.
- Command tests that pass a type flag today are rewritten to the prefixed form.
- **`DefaultParties`** tests: an untyped `#id`, `type: player`, a business default given by name,
  and an untyped name that matches a government account.

Live checks, because Brigadier parsing and suggestions only show on a real client:

1. `/realty set landlord bus:<firm> <region>`, `gov:<name>`, `#<id>` and `grp:<group>`: each sets the
   landlord, and `/realty info` shows it. The same with the bare `<firm>`, `<name>` and `<group>`,
   where each matches only that party.
2. Tab completion after `/realty set landlord ` offers the prefixed forms.
3. A bare name that is both a player and a government account (such as `DCGovernmentOR`) is
   refused with both prefixed forms listed, and `plr:` and `gov:` with it each succeed.
4. `/realty create freehold <name> --authority gov:<name>` creates the freehold.
5. `/realty group map <group> bus:<firm>` maps the group.
6. `/realty set landlord "<firm with a space>" <region>` and
   `/realty create leasehold … --landlord bus:"<firm with a space>"` each work, and tab completion
   offers the firm's account as `bus:#<id>` with its name as the tooltip.
7. With Business installed, a `settings.yml` default and a `fees.yml` levy recipient given as
   `bus:<firm>`, and as `{ name: <firm>, type: business }`, resolve, and the log shows no error for
   them.

These are `realty-paper-e2e/src/test/e2e/tests/party-names.spec.ts`, run with `-PeconomyDir` naming
a hibernia-economy release folder.

## Known limitations

- **System accounts are found by name only among the sender's own.** Treasury has no global
  lookup for them. From the console, or for someone else's system account, `sys:#<id>` is needed.
- **A player who has never joined is no match.** If such a player's name is also a firm's, a
  government's or a group's, the bare name resolves to that other party. The confirmation shows the
  type (see *Bare names*), and `plr:` cannot help, because the player is not found either way.
- **A bare name can become ambiguous later.** `Acme` resolves today and is refused once a group or
  government account is also named Acme. Typed commands then ask for a prefix. Scripts, command
  blocks and untyped `settings.yml` defaults should use a prefix or `#<id>`.
- **A bare name can resolve differently for two senders**, because system accounts, and business
  accounts without the Business plugin, are found among the sender's own.
- **Prefixes are command syntax only.** Realty's displays (`/realty info`, listings, signs) keep
  showing account display names with their type, as `Acme (business)`, not the prefixed form. With
  Business, a firm's account is shown by the name Business gave it, as
  `Acme Corporate Account (business)`.
- **`--titleholder` stays a player.** A non-player titleholder is stage 2 of treasury parties.
- **Suggestions can be up to 5 seconds old.** An account or group mapping made in that time is
  offered once the cache expires; resolving a name always reads afresh.
- **`fees.yml` errors at startup are logged on the first tick**, not while Realty enables, by a
  compile that runs then, so that every plugin has enabled. The levies therefore compile once more
  at startup than they strictly need to.
- **Business disabling at runtime changes nothing already resolved.** A firm's account id stays in
  the levy catalog and the defaults until the next reload; payments to it go on working, because
  the account itself is in Treasury.
- **Existing parties are not re-checked.** A landlord set before this change to a colliding
  player's personal wallet stays as it is. The `DCGovernmentOR` and `DCGovernmentAV` plots need the
  one-time government UUID fix from the 2.0.0 release notes. That is an operator task outside this
  design.
