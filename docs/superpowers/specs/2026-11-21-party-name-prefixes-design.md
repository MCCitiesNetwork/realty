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
  name contains `:` can be written `grp:"a:b"`.
- There is no escape character. No firm, account or player name can contain `"` or `\`.
- An opening quote with no closing quote is refused with `party.unclosed-quote`. Empty quotes
  (`""`, `bus:""`) are refused as an empty name. The closing quote must end the argument: `"Acme"x`
  is refused.
- An unknown prefix (`x:foo`) is refused, and the message lists the valid prefixes.
- `grp:#123` is refused: a group has a name, not an account id.
- An id is written with `#` (`bus:#123`, not `bus:123`), so that a firm whose name is all digits is
  never read as an id. `#` already means an account id in Realty.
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

`--titleholder` on `create freehold` and `register freehold` stays a player argument. A non-player
titleholder is stage 2 of treasury parties. Because each name now carries its own type, the
stage 1 rule that one type flag covers the whole command no longer exists, and stage 2 needs no
special rule for it.

`/realty group map` used to require a type flag. It now requires the account argument to resolve to
an account: `#123`, `gov:`, `bus:`, `sys:`, or a bare name. A bare name is looked up there as the
three account types only, because a player or a group cannot be a group's account. `plr:` and
`grp:` are refused with `group.account-required`.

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

- **Exactly one type matches:** the name resolves to that party. Today's checks for the type then
  run: archived, requires authorization, group not mapped.
- **No type matches:** refused with `party.not-found`.
- **More than one type matches:** refused with `party.ambiguous-name`, which lists the prefixed
  form for each match, such as `plr:Acme` or `bus:Acme`.
- **Two of the sender's own accounts of one type share the display name:** refused with today's
  `party.account-ambiguous`, which asks for `#<id>`.

Every accepted type is looked up even after one matches, because a name is safe to use only when
no other type has it. Archived accounts and firms that are no longer live are not matches, so they
never make a name ambiguous. An archived account can still be named by `#<id>`, and is refused with
today's `party.archived-account`.

Without Treasury, only players are looked up, as today. A bare name that is no player is refused
with `common.player-not-found`.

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

All in `realty-paper`, package `io.github.md5sha256.realty.command.util` unless noted.

- **`PartyType`** replaces `PartyFlag`. Values: `PLAYER`, `GOVERNMENT`, `BUSINESS`, `SYSTEM`,
  `GROUP`, each with its prefix (`plr`, `gov`, `bus`, `sys`, `grp`). `settings.yml` keeps reading
  `type: government` and the other lower-case names into it. `player` becomes a valid `type` too.
- **`PartyName`**, a new record parsed from what the sender typed:
  `PartyName(@Nullable PartyType type, @Nullable String name, @Nullable Integer accountId)`.
  Exactly one of `name` and `accountId` is set. `PartyName.parse(String)` returns a sealed
  `PartyName.Parsed` with two cases, `Valid(PartyName)` and `Invalid(String messageKey)`. It does no
  I/O and is unit-tested on its own.
- **`PartyResolver.resolve(PartyName, Set<PartyType> accepted, @Nullable UUID sender)`** replaces
  `resolve(String, PartyFlag, UUID)`. `accepted` is the set of types the argument takes: all five
  for most roles, the three account types for `group map`, `PLAYER` for `--titleholder`. A
  prefixed name whose type is not in `accepted` is refused with that role's existing message.
  - no type, an account id: `getAccountById`. A personal account is refused with
    `party.personal-account-id`. Any other type resolves to `Party.account(id, kind)` after the
    existing archived and requires-authorization checks.
  - no type and a name: the lookup in *Bare names*, over the types in `accepted`. Each type's
    lookup is the same one its prefix uses below, except that "no match" counts the type out
    instead of refusing.
  - `PLAYER`: today's player lookup.
  - `GOVERNMENT`, `BUSINESS`, `SYSTEM` with an id: today's `#id` path with the type checked.
  - `GOVERNMENT` with a name: `getGovernmentAccountByName`, as today.
  - `BUSINESS` with a name: `BusinessAccountLookup` from Bukkit's `ServicesManager`, loaded at
    each call (Business may load or unload after Realty). If the service is present and returns an
    id, that account is used. If the service is absent, the sender's own accounts are searched by
    display name, as today. If the service is present and finds no firm, the name is refused:
    Treasury does the same, so that a released firm name cannot reach an archived firm's accounts.
  - `SYSTEM` with a name: the sender's own accounts, as today.
  - `GROUP`: today's group lookup. A group with an id is refused at parse time.
- **`PartyFlags` is renamed `PartyArguments`.** It keeps `nameFlag`, `suggestions`,
  `accountSuggestions`, `groupSuggestions`, `resolveOrDefault`, `resolveThen` and `refusal`. It
  loses `addTo`, `read` and `Read`. `resolveOrDefault` and `resolveThen` lose their `PartyFlag`
  parameter. `resolveOrDefault` loses the type-flag-without-name branch.
- **Suggestions** offer players by name, and the sender's accounts and mapped groups both by their
  bare name and prefixed: `Interior` and `gov:Interior`, `"Acme Inc."` and `bus:"Acme Inc."`,
  `mayors` and `grp:mayors`. The bare name is the one to use unless another party has it; the
  prefixed form settles that case. A text already offered (a player and an account of the same
  name) is offered once. An account with a blank display name is offered as `gov:#id` and so on.
  `accountSuggestions` offers only the account forms.
- **`DefaultParties`** (`realty-paper/.../settings/DefaultParties.java`) builds a `PartyName` from
  `name`, `uuid` and `type` and calls the new `resolve`. The rule that a business or system default
  must be `#<id>` is dropped for business, because `bus:` names a firm globally now. It stays for
  system, because the console has no accounts of its own to search. A `name: "#12"` with no `type`
  is now valid and resolves to account 12 of any type, as on the command line. A `name` with no
  `type` is a bare name, looked up as every type, with no sender (so no system account, and no
  business account unless the Business plugin is present). `type: player` limits it to players.
  A YAML value is already one whole string, so `name: Acme Inc.` needs no quotes in the file.
  `PartyName.parse` is given the value as a quoted name in that case.
- **`PartyNameParser`** reads a quoted name. Today it reads one word. It now reads one argument:
  if the argument starts with `"`, or with a prefix and `:` followed by `"`, it reads up to the
  closing quote, which must be followed by a space or the end of the input. Otherwise it reads one
  word, as today. It returns the argument as typed, quotes included, and leaves the rest of the
  input for the next argument (`"Acme Inc." plot1` leaves `plot1`). An unclosed quote fails the
  parse with `party.unclosed-quote`. `PartyName.parse` strips the quotes and does the rest, so the
  quoting rules stay unit-testable without Cloud. The Brigadier mapping is unchanged: a party name
  is already registered as `greedyString()`, which passes `#`, `:`, `"` and spaces through to Cloud.

### Messages

`messages.yml`, under `party:` and `group:`:

| Key | Change |
| --- | --- |
| `party.multiple-type-flags` | removed |
| `party.type-flag-without-name` | removed |
| `group.account-flag-required` | removed, replaced by `group.account-required` |
| `group.account-required` | new: "A group's account must be an account: write `#<id>`, `gov:<name>`, `bus:<name>` or `sys:<name>`. A player or another group cannot be a group's account." |
| `party.unknown-prefix` | new: "`<prefix>:` is not a type. Use `plr:`, `gov:`, `bus:`, `sys:` or `grp:`, or `#<id>` for any account." |
| `party.group-id` | new: "A group is named by its name, not an id: write `grp:<name>`." |
| `party.unclosed-quote` | new: "A quoted name needs a closing quote: write `"<name>"`." |
| `party.personal-account-id` | new: "Account `<name>` is a player's personal account. Name the player instead." |
| `party.ambiguous-name` | new: "`<name>` could mean more than one party: `<choices>`. Write one of them." `<choices>` lists the prefixed form of each match, such as `plr:Acme`, `bus:Acme`. |
| `party.not-found` | new: "No player, account or group named `<name>` was found." |
| `party.unknown-account` | reworded: "For a business or system account that is not yours, write `#<id>`" becomes "For a system account that is not yours, write `sys:#<id>`". `bus:` names any live firm, so the business case goes. |
| `party.type-mismatch` | unchanged text. `<type>` is filled from `PartyType` instead of the flag. |

Existing `messages.yml` files on servers keep the removed keys harmlessly. The new keys fall back to
the defaults, as the localisation convention already handles.

### Startup order

Business soft-depends on Realty, so it enables after Realty and registers `BusinessAccountLookup`
only then. The default parties and the levies, which Realty resolves while it enables, are resolved
again on `ServerLoadEvent`, once every plugin has enabled, so that a firm named by its name in
`settings.yml` or `fees.yml` is found, and a bare name there is checked against firms too. No player
can join before that event. `PartyResolver` takes the lookup as a loosely typed `Supplier<?>`,
because a lambda typed with `BusinessAccountLookup` loads that Treasury class when it is created,
which would stop Realty from enabling on a server without Treasury.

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
  including the up to five lookups for a bare name.
- **Configuration** (`paper-plugin-playbook:configuration`): `settings.yml` keeps its keys and
  `type:` values, so no server needs to edit it. `player` and an untyped `#<id>` are new accepted
  values.
- **Release** (`paper-plugin-playbook:release`): removing command flags breaks admins' habits,
  scripts and command blocks. The public API (`realty-paper-api`, `realty-backend-api`) is
  unchanged. Whether that makes the next release 3.0.0 or 2.5.0 is decided at release time. The
  release notes list the removed flags with their prefix replacements either way, and say that
  groups are `grp:`, not the pre-2.0.0 `g:`.

## Error handling

- Parse errors (unknown prefix, `grp:#id`, an empty name after a prefix, `#` without digits, an
  unclosed quote, empty quotes, text after a closing quote) are refused before any I/O, with the
  messages above.
- Lookup failures keep today's messages for prefixed names and ids: unknown account, ambiguous own
  account, archived, requires authorization, type mismatch, group not mapped, player not found. A
  bare name that matches nothing gets `party.not-found`, and one that matches more than one type
  gets `party.ambiguous-name`.
- An exception from Treasury or the database while resolving ends the command with `common.error`,
  as `resolveThen` already does.
- Without Treasury, any prefix other than `plr:`, and any `#id`, is refused with
  `party.requires-treasury`, as the type flags are today.

## Testing

Unit tests in `realty-paper/src/test/java/io/github/md5sha256/realty/command/util/`:

- **`PartyNameTest`** (new): every row of the syntax table, case-insensitive prefixes, an unknown
  prefix, `grp:#1`, `bus:`, `#`, `#abc`, `bus:#` and a name containing a second `:`. Quoted:
  `"Acme Inc."`, `bus:"Acme Inc."`, `"Acme"` (same as `Acme`), `"#12"` and `"gov:x"` read as
  names, `grp:"a:b"`, `""`, `bus:""`, `"Acme`, `"Acme"x` and `GOV:"Interior"`.
- **`PartyNameParserTest`** (new): the argument boundary. `"Acme Inc." plot1` and
  `bus:"Acme Inc." plot1` each read the quoted argument and leave `plot1`; `Acme plot1` reads one
  word; `"Acme Inc.` with no closing quote fails the parse.
- **`PartyResolverTest`** (updated): an untyped `#id` of each account type; a personal `#id`
  refused; a bare name that matches only a player, only a government, only a firm, only an own
  system account and only a group, each resolved; a bare name that matches a player and a
  government, and one that matches a firm and a group, refused with both prefixed forms listed,
  and each prefixed form then resolved; a bare name that matches nothing refused with
  `party.not-found`; an archived government account with the name not counted as a match; a bare
  name under `group map` not matching a player of the same name; `bus:Name` through a
  `BusinessAccountLookup` that finds a firm, finds none, and is absent; the existing government,
  system, group and archived cases ported to `PartyName`.
- **`PartyFlagsTest`** and **`PartyFlagsWithoutTreasuryTest`** become `PartyArgumentsTest` and
  `PartyArgumentsWithoutTreasuryTest`, asserting the prefixed suggestions.
- **`PartyFlagPositionTest`** becomes `PartyNamePositionTest`: the same positions with prefixed and
  quoted names, and an old type flag refused.
- **`PartyNameCloudTest`** (new) runs real Cloud commands: a quoted name before a region, and a
  prefixed quoted name as a `--landlord` value.
- **`ServerLoadedListenerTest`** (new): the defaults and levies are resolved again once the server
  has loaded.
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
   offers the quoted form.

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
  showing account display names with their type, as `Acme (business)`, not the prefixed form.
- **`--titleholder` stays a player.** A non-player titleholder is stage 2 of treasury parties.
- **Existing parties are not re-checked.** A landlord set before this change to a colliding
  player's personal wallet stays as it is. The `DCGovernmentOR` and `DCGovernmentAV` plots need the
  one-time government UUID fix from the 2.0.0 release notes. That is an operator task outside this
  design.
