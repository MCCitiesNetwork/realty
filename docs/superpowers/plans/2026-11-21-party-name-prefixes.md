# Party Name Prefixes Implementation Plan

**Goal:** Replace the `--government`, `--business`, `--system` and `--group` type flags with name prefixes (`plr:`, `gov:`, `bus:`, `sys:`, `grp:`), resolve a bare name across every accepted type and refuse it only when more than one type matches, and accept quoted names with spaces.
**Spec:** `docs/superpowers/specs/2026-11-21-party-name-prefixes-design.md`

All paths below are under `realty-paper/src/` unless they start with `docs/`. Java packages:
`command/util` means `main/java/io/github/md5sha256/realty/command/util/`, and so on. A `--tests`
run that matches nothing still reports success, so check the test count after each run.

Two small additions to the spec, both needed for an error the spec names but gives no key:

- `party.empty-name` for an empty name after a prefix or inside quotes (`bus:`, `""`).
- `party.unclosed-quote` also covers text after a closing quote (`"Acme"x`). Its text becomes
  "A quoted name must end with its closing quote: write `"<name>"`." so it fits both cases.

`PartyFlag` stays until Task 5 so that every task compiles and passes on its own.

## Task 1: `PartyType` and `PartyName`

**Files:**
- Create `main/java/.../command/util/PartyType.java`
- Create `main/java/.../command/util/PartyName.java`
- Modify `main/java/.../localisation/MessageKeys.java` (beside the other `PARTY_*` keys)
- Modify `main/resources/messages.yml` (`party:` section)
- Test: create `test/java/.../command/util/PartyNameTest.java`
- Test: create `test/java/.../command/PartyNameMessagesTest.java`

**Interfaces:**

```java
/** The kind of party a name is, and the prefix that names it. */
public enum PartyType {
    PLAYER("plr"), GOVERNMENT("gov"), BUSINESS("bus"), SYSTEM("sys"), GROUP("grp");

    public static final Set<PartyType> ALL = Collections.unmodifiableSet(EnumSet.allOf(PartyType.class));
    public static final Set<PartyType> ACCOUNTS = Collections.unmodifiableSet(EnumSet.of(GOVERNMENT, BUSINESS, SYSTEM));
    public static final Set<PartyType> PLAYERS = Collections.unmodifiableSet(EnumSet.of(PLAYER));

    public @NotNull String prefix();
    /** Lower case, for the {@code <type>} placeholder and for settings.yml: "government". */
    public @NotNull String typeName();
    /** The account kind, or null for PLAYER and GROUP. */
    public @Nullable AccountKind accountKind();
    /** Matched without regard to case; null if no type has this prefix. */
    public static @Nullable PartyType byPrefix(@NotNull String prefix);
    public static @NotNull PartyType of(@NotNull AccountKind kind);
    /** The form a sender types to name {@code name} as this type: {@code bus:"Acme Inc."}. */
    public @NotNull String typed(@NotNull String name);
}
```

```java
/** A party name as typed: an optional type, then a name or an account id (exactly one is set). */
public record PartyName(@Nullable PartyType type, @Nullable String name, @Nullable Integer accountId) {

    public sealed interface Parsed {
        record Valid(@NotNull PartyName name) implements Parsed {}
        /** @param text what the message's {@code <name>} or {@code <prefix>} shows */
        record Invalid(@NotNull String messageKey, @NotNull String text) implements Parsed {}
    }

    /** Parses what a sender typed. Does no I/O. */
    public static @NotNull Parsed parse(@NotNull String typed);

    /** A settings.yml value: the type from {@code type:}, and the whole {@code name:} string. */
    public static @NotNull Parsed fromSetting(@Nullable PartyType type, @NotNull String name);

    /** How the name shows in a refusal: the name, or {@code #<id>}. */
    public @NotNull String shown();

    /** Wraps {@code name} in quotes when it has a space, so it can be typed back as one argument. */
    public static @NotNull String quoteIfNeeded(@NotNull String name);
}
```

```java
// MessageKeys
public static final String PARTY_UNKNOWN_PREFIX = "party.unknown-prefix";
public static final String PARTY_GROUP_ID = "party.group-id";
public static final String PARTY_UNCLOSED_QUOTE = "party.unclosed-quote";
public static final String PARTY_EMPTY_NAME = "party.empty-name";
```

`parse` works in this order:

1. If `typed` starts with `"`, there is no prefix and the rest is all of `typed`. Otherwise, if
   `typed` contains `:`, the text before the first `:` is the prefix and the rest follows it. An
   unknown prefix gives `Invalid(PARTY_UNKNOWN_PREFIX, prefix)`. With no `:`, there is no prefix.
2. If the rest starts with `"`: it must end with `"`, be at least two characters long and have no
   other `"`, else `Invalid(PARTY_UNCLOSED_QUOTE, rest)`. The text between the quotes is the name.
   A blank name gives `Invalid(PARTY_EMPTY_NAME, typed)`. Quoted text is never an id.
3. Otherwise: a `"` anywhere in the rest gives `Invalid(PARTY_UNCLOSED_QUOTE, rest)`. An empty rest
   gives `Invalid(PARTY_EMPTY_NAME, typed)`. A rest starting with `#`, when the type is not
   `PLAYER`, is an id: digits that do not parse give `Invalid(PARTY_UNKNOWN_ACCOUNT, rest)` and a
   `GROUP` type gives `Invalid(PARTY_GROUP_ID, rest)`. (`plr:#12` is a player name, which no player
   can have, so the player lookup refuses it.) Anything else is the name.

`fromSetting(type, name)`: a value with a space is quoted first, and a type is written as its
prefix, then the result goes through `parse`. So `fromSetting(GOVERNMENT, "Home Office")` parses
`gov:"Home Office"` and `fromSetting(null, "#12")` parses `#12`.

- [ ] Write the failing tests in `PartyNameTest`, one `@ParameterizedTest` with `@CsvSource` for
  the valid rows and one for the invalid rows, each asserting the whole result:
  - Valid: `Steve` → `(null, "Steve", null)`; `plr:Steve` → `(PLAYER, "Steve", null)`; `#123` →
    `(null, null, 123)`; `gov:Interior`; `GOV:Interior` → `GOVERNMENT`; `gov:#123` →
    `(GOVERNMENT, null, 123)`; `bus:Acme`; `bus:#123`; `sys:Name`; `sys:#123`; `grp:mayors`;
    `"Acme Inc."` → `(null, "Acme Inc.", null)`; `bus:"Acme Inc."`; `"Acme"` → `(null, "Acme",
    null)`; `"#12"` → `(null, "#12", null)`; `"gov:x"` → `(null, "gov:x", null)`; `grp:"a:b"` →
    `(GROUP, "a:b", null)`; `GOV:"Interior"`; `plr:#12` → `(PLAYER, "#12", null)`.
  - Invalid: `x:foo` → `PARTY_UNKNOWN_PREFIX`, text `x`; `g:mayors` → `PARTY_UNKNOWN_PREFIX`;
    `grp:#1` → `PARTY_GROUP_ID`; `bus:` → `PARTY_EMPTY_NAME`; `""` and `bus:""` →
    `PARTY_EMPTY_NAME`; `#` and `#abc` and `bus:#` → `PARTY_UNKNOWN_ACCOUNT`; `"Acme` →
    `PARTY_UNCLOSED_QUOTE`; `"Acme"x` → `PARTY_UNCLOSED_QUOTE`; `Ac"me` → `PARTY_UNCLOSED_QUOTE`;
    `gov:a:b` → valid `(GOVERNMENT, "a:b", null)` (only the first `:` is a prefix; this one sits
    in the valid source).
  - `fromSetting`: `(GOVERNMENT, "Home Office")` → `(GOVERNMENT, "Home Office", null)`;
    `(null, "#12")` → `(null, null, 12)`; `(PLAYER, "Steve")` → `(PLAYER, "Steve", null)`.
  - `PartyType.typed`: `BUSINESS.typed("Acme Inc.")` is `bus:"Acme Inc."`; `GROUP.typed("mayors")`
    is `grp:mayors`.
- [ ] Write `PartyNameMessagesTest`, shaped like `ExtensionCapMessagesTest`: `keyIsShipped` for
  the four new keys, and `unknownPrefixListsTheValidOnes`, which renders `PARTY_UNKNOWN_PREFIX`
  with `<type-prefix>` = `g` and asserts the text contains `grp:` and `gov:`.
- [ ] Run `./gradlew :realty-paper:test --tests "*PartyNameTest" --tests "*PartyNameMessagesTest"`
  and expect FAIL: the classes and keys do not exist.
- [ ] Implement `PartyType`, `PartyName` and the keys. `messages.yml`, under `party:`:
  ```yaml
  unknown-prefix: '<prefix> <red><yellow><type-prefix>:</yellow> is not a type. Use <yellow>plr:</yellow>, <yellow>gov:</yellow>, <yellow>bus:</yellow>, <yellow>sys:</yellow> or <yellow>grp:</yellow>, or <yellow>#\<id></yellow> for any account.'
  group-id: '<prefix> <red>A group is named by its name, not an id: write <yellow>grp:\<name></yellow>.'
  unclosed-quote: '<prefix> <red>A quoted name must end with its closing quote: write <yellow>"\<name>"</yellow>.'
  empty-name: '<prefix> <red>Write a name after <yellow><name></yellow>.'
  ```
  The typed prefix is `<type-prefix>`, because `<prefix>` is the plugin's own tag. The literal
  `\<id>` and `\<name>` are escaped so MiniMessage shows them as text. Before relying on the
  escape, check how existing lines in `messages.yml` show a literal `<id>`, and match them.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(party): parse prefixed and quoted party names`.

## Task 2: Quoted names in `PartyNameParser` and in `--<role>` flags

**Files:**
- Modify `main/java/.../command/util/PartyNameParser.java` (`parse`, class Javadoc)
- Modify `main/java/.../command/util/PartyFlags.java` (`nameFlag`: value parser)
- Test: create `test/java/.../command/util/PartyNameParserTest.java`
- Test: modify `test/java/.../command/util/PartyNameBrigadierTest.java`

**Interfaces:** `PartyNameParser.parse` keeps its signature. It returns the argument as typed,
quotes included.

`parse` reads `input.remainingInput()`:

- It finds where a quote would start: index 0 if the input starts with `"`; otherwise, if the first
  word contains `:` and the character after that first `:` is `"`, that index; otherwise there is
  no quote, and it returns `input.readString()` as today.
- With a quote, it looks for the next `"`. If there is one and it is followed by whitespace or the
  end, it reads up to and including it with `input.read(n)`. If there is none, or text follows it
  without a space, it reads up to the next whitespace after the quote that closes the text, or the
  rest of the input when there is none. `PartyName.parse` then refuses that token with
  `party.unclosed-quote`. This reports the error through `messages.yml` rather than as Cloud's
  generic syntax error. Every party name argument is followed only by optional arguments or flags,
  so reading the rest of the input on an unclosed quote takes no required argument with it.

- [ ] Write the failing tests in `PartyNameParserTest`. Each calls
  `PartyNameParser.<Object>partyName().parser().parse(mock(CommandContext.class), input)` with
  `input = CommandInput.of(...)`, then checks the parsed value and `input.remainingInput()`:
  - `"Acme Inc." plot1` → `"Acme Inc."`, remaining ` plot1`.
  - `bus:"Acme Inc." plot1` → `bus:"Acme Inc."`, remaining ` plot1`.
  - `Acme plot1` → `Acme`, remaining ` plot1`.
  - `#105545 --business` → `#105545`.
  - `"Acme Inc.` → `"Acme Inc.`, remaining empty.
  - `"Acme"x plot1` → `"Acme"x`, remaining ` plot1`.
- [ ] Add to `PartyNameBrigadierTest.brigadierAcceptsTheCommand`:
  `realty set landlord "Acme Inc." sia1_10b`, `realty set landlord bus:"Acme Inc."`,
  `realty set landlord bus:Acme sia1_10b`, `realty set landlord gov:#12`,
  `realty group map mayors bus:"Acme Inc."`, `realty list grp:mayors --page 2`. (The type flags
  stay in its setup until Task 4.)
- [ ] Run `./gradlew :realty-paper:test --tests "*PartyNameParserTest" --tests "*PartyNameBrigadierTest"`
  and expect FAIL: the quoted cases read only `"Acme`.
- [ ] Implement `parse` as above. In `PartyFlags.nameFlag`, replace `StringParser.stringParser()`
  with `PartyNameParser.partyName()`, so `--landlord bus:"Acme Inc."` reads the quoted value.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(party): read quoted party names`.

## Task 3: `PartyResolver` resolves a `PartyName` across the accepted types

**Files:**
- Modify `main/java/.../command/util/PartyResolver.java`
- Modify `main/java/.../Realty.java:378` (constructor call) and add a helper beside the other
  `getServicesManager()` lookups
- Modify `main/java/.../localisation/MessageKeys.java`, `main/resources/messages.yml`
- Test: modify `test/java/.../command/util/PartyResolverTest.java`
- Test: modify `test/java/.../command/PartyNameMessagesTest.java`

**Interfaces:**

```java
public PartyResolver(@NotNull Server server, @Nullable TreasuryApi treasury, @NotNull RealtyBackend backend,
                     @NotNull Supplier<@Nullable BusinessAccountLookup> businessLookup);

public sealed interface Resolution {
    record Resolved(@NotNull Party party) implements Resolution {}
    /**
     * @param type    the type the refusal is about, for the {@code <type>} placeholder; null if none
     * @param choices for an ambiguous name, the prefixed form of each match
     */
    record Refused(@NotNull String messageKey, @NotNull String name, @Nullable PartyType type,
                   @NotNull List<String> choices) implements Resolution {}
}

/** Blocking I/O; call it on the database executor. */
public @NotNull Resolution resolve(@NotNull PartyName name, @NotNull Set<PartyType> accepted, @Nullable UUID sender);

/** Kept until Task 5 for DefaultParties and the commands: the old flag semantics. */
@Deprecated
public @NotNull Resolution resolve(@NotNull String name, @Nullable PartyFlag flag, @Nullable UUID sender);
```

```java
// MessageKeys
public static final String PARTY_PERSONAL_ACCOUNT_ID = "party.personal-account-id";
public static final String PARTY_AMBIGUOUS_NAME = "party.ambiguous-name";
public static final String PARTY_NOT_FOUND = "party.not-found";
public static final String GROUP_ACCOUNT_REQUIRED = "group.account-required";
```

`resolve(PartyName, accepted, sender)`:

- A type that is not in `accepted`: `GROUP_ACCOUNT_REQUIRED` when `accepted` is `ACCOUNTS`, else
  `PARTY_TYPE_MISMATCH` with that type.
- Without Treasury: a bare name or `plr:` name goes to the player lookup when `PLAYER` is
  accepted. Anything else is `PARTY_REQUIRES_TREASURY`.
- An id with no type: `getAccountById`; null is `PARTY_UNKNOWN_ACCOUNT`; `PERSONAL` is
  `PARTY_PERSONAL_ACCOUNT_ID`; a kind not in `accepted` is refused as above; otherwise
  `checkAccount` with the account's own kind.
- An id with a type: today's `#id` path, with `type.accountKind()` as the wanted kind.
- `PLAYER` with a name: today's `resolvePlayer`.
- `GOVERNMENT` with a name: today's path.
- `BUSINESS` with a name: `businessLookup.get()`. If present, `findDefaultAccount(name)`; null is
  `PARTY_UNKNOWN_ACCOUNT`, else `getAccountById` and `checkAccount(BUSINESS)`. If absent, today's
  search of the sender's own accounts.
- `SYSTEM` with a name: today's search of the sender's own accounts.
- `GROUP` with a name: today's `resolveGroup`.
- A bare name: for each type in `accepted`, in enum order, a private
  `@Nullable Resolution match(PartyType, String, UUID)` returns null for no match, else the
  resolution for that type. Every accepted type is tried. No match is `PARTY_NOT_FOUND`. One match
  is that resolution. More than one is `PARTY_AMBIGUOUS_NAME` with `choices` =
  `type.typed(name)` for each match. `match`:
  - `PLAYER`: `findPlayer(name)` (the body of today's `resolvePlayer`, returning the UUID or null).
  - `GOVERNMENT`: `getGovernmentAccountByName`; null or archived is no match; otherwise
    `checkAccount`.
  - `BUSINESS`: through the lookup when present (an archived account is no match), else among the
    sender's own non-archived business accounts with that display name: none is no match, two or
    more is `PARTY_ACCOUNT_AMBIGUOUS`.
  - `SYSTEM`: as `BUSINESS` without the lookup.
  - `GROUP`: `backend.findGroupParty(name)`; null is no match; otherwise `resolveGroup(name)`.

`Realty.java`: build the supplier in a private static method that is only called when
`this.treasury != null`, as `PartyFlags.treasurySuggestions` does, so that the
`BusinessAccountLookup` class is never loaded on a server without Treasury:

```java
private static @NotNull Supplier<@Nullable BusinessAccountLookup> businessLookup(@NotNull Server server) {
    return () -> server.getServicesManager().load(BusinessAccountLookup.class);
}
// at line 378:
this.partyResolver = new PartyResolver(getServer(), this.treasury, this.logic,
        this.treasury != null ? businessLookup(getServer()) : () -> null);
```

The deprecated `resolve(String, PartyFlag, UUID)` turns its arguments into a `PartyName` (no flag
is `PLAYER`; a name starting with `#` under a flag is an id) and calls the new method with `ALL`,
which keeps today's behaviour for its callers.

- [ ] Port `PartyResolverTest` to the new method. Construct the resolver with
  `() -> businessLookup` where `@Mock BusinessAccountLookup businessLookup`, and in tests that need
  no lookup, `() -> null`. Every existing test keeps its meaning with a `PartyName` in place of
  name and flag, and `PartyType.ALL` as `accepted`. Add:
  - `bareName_onlyAPlayer_isThePlayer`, `bareName_onlyAGovernment_isTheGovernment`,
    `bareName_onlyAFirm_isTheFirm` (lookup returns 7, `getAccountById(7)` is a business account),
    `bareName_onlyAnOwnSystemAccount_isIt`, `bareName_onlyAGroup_isTheGroup`.
  - `bareName_playerAndGovernment_isAmbiguous`: refused with `PARTY_AMBIGUOUS_NAME` and choices
    `["plr:DCGovernmentOR", "gov:DCGovernmentOR"]`.
  - `bareName_firmAndGroup_isAmbiguous`: choices `["bus:Acme", "grp:Acme"]`.
  - `bareName_matchesNothing_isNotFound`: `PARTY_NOT_FOUND`.
  - `bareName_archivedGovernment_isNoMatch`: a player and an archived government account with
    the name; resolves to the player.
  - `bareName_withSpace_isLookedUpWhole`: `PartyName(null, "Acme Inc.", null)` reaches
    `findDefaultAccount("Acme Inc.")`.
  - `bareName_underAccountsOnly_skipsPlayers`: `accepted = ACCOUNTS`, a player and a government
    account share the name; resolves to the government account and never calls
    `server.getPlayerExact`.
  - `playerPrefix_underAccountsOnly_needsAnAccount`: refused with `GROUP_ACCOUNT_REQUIRED`.
  - `untypedId_ofEachAccountType_resolves` (parameterized over the three kinds) and
    `untypedId_personal_isRefused` (`PARTY_PERSONAL_ACCOUNT_ID`).
  - `business_byName_throughTheLookup` and `business_byName_lookupFindsNone_isUnknown` and
    `business_byName_noLookup_searchesOwnAccounts`.
  - `bareName_withoutTreasury_isAPlayer`, `prefixedName_withoutTreasury_needsTreasury`.
- [ ] Add the four keys to `PartyNameMessagesTest.keyIsShipped`, and `ambiguousNameListsTheChoices`,
  which renders `PARTY_AMBIGUOUS_NAME` with `<choices>` = `plr:Acme, bus:Acme` and asserts both
  appear.
- [ ] Run `./gradlew :realty-paper:test --tests "*PartyResolverTest" --tests "*PartyNameMessagesTest"`
  and expect FAIL: the method, constructor and keys do not exist.
- [ ] Implement as above. `messages.yml`:
  ```yaml
  # under party:
  personal-account-id: '<prefix> <red>Account <yellow><name></yellow> is a player''s personal account. Name the player instead.'
  ambiguous-name: '<prefix> <red><yellow><name></yellow> could mean more than one party: <yellow><choices></yellow>. Write one of them.'
  not-found: '<prefix> <red>No player, account or group named <yellow><name></yellow> was found.'
  # under group:
  account-required: '<prefix> <red>A group''s account must be an account: write <yellow>#\<id></yellow>, <yellow>gov:\<name></yellow>, <yellow>bus:\<name></yellow> or <yellow>sys:\<name></yellow>. A player or another group cannot be a group''s account.'
  ```
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(party): resolve bare names across every type`.

## Task 4: Remove the type flags from the commands

**Files:**
- Rename `main/java/.../command/util/PartyFlags.java` to `PartyArguments.java`
- Modify `main/java/.../command/SetCommandGroup.java` (`landlord` and `authority` builders near
  lines 131 and 153; `executeSetLandlord` near 334; `executeSetAuthority` near 532; class Javadoc
  near 72)
- Modify `main/java/.../command/CreateCommand.java` (builders near 98 and 108; handlers near 130
  and 213)
- Modify `main/java/.../command/RegisterCommand.java` (builders near 86 and 96; handlers near 109
  and 167)
- Modify `main/java/.../command/FeeCommandGroup.java` (builders near 98 and 104; handler near 253)
- Modify `main/java/.../command/GroupCommandGroup.java` (builder near 60; `executeMap` near 75)
- Modify `main/java/.../command/ListCommand.java` (`Target`, `withName`, `execute`, `pageLink`)
- Modify `main/java/.../Realty.java` (lines 1075, 1106, 1107: `PartyFlags` → `PartyArguments`)
- Modify `main/java/.../localisation/MessageKeys.java`, `main/resources/messages.yml`
- Test: rename `PartyFlagsTest` → `PartyArgumentsTest`, `PartyFlagsWithoutTreasuryTest` →
  `PartyArgumentsWithoutTreasuryTest`; delete `PartyFlagPositionTest`; modify
  `PartyNameBrigadierTest`, `test/java/.../command/NowFlagPositionTest.java`,
  `test/java/.../command/ListCommandNamesTest.java`

**Interfaces:**

```java
public final class PartyArguments {
    public static @NotNull CommandFlag<String> nameFlag(@NotNull String role, @NotNull SuggestionProvider<Source> suggestions);
    public static @NotNull SuggestionProvider<Source> suggestions(@Nullable TreasuryApi treasury, @NotNull RealtyBackend backend, @NotNull Executor lookupExecutor);
    public static @NotNull SuggestionProvider<Source> accountSuggestions(@Nullable TreasuryApi treasury, @NotNull Executor lookupExecutor);
    public static @NotNull SuggestionProvider<Source> groupSuggestions(@NotNull RealtyBackend backend, @NotNull Executor lookupExecutor);
    public static boolean refuseUnresolvedTitleholder(@NotNull MessageContainer messages, @NotNull CommandSender sender, @NotNull DefaultParties defaults);

    /** Parses {@code typed} on the calling thread, then resolves it as resolveThen did. */
    public static void resolveThen(@NotNull PartyResolver resolver, @NotNull ExecutorState executorState,
                                   @NotNull MessageContainer messages, @NotNull CommandSender sender,
                                   @NotNull String typed, @NotNull Set<PartyType> accepted,
                                   @NotNull Consumer<Party> onResolved);

    public static void resolveOrDefault(@NotNull PartyResolver resolver, @NotNull ExecutorState executorState,
                                        @NotNull MessageContainer messages, @NotNull CommandSender sender,
                                        @NotNull String role, @Nullable String typed, @Nullable Party fallback,
                                        @NotNull Consumer<Party> onResolved);

    public static @NotNull Component refusal(@NotNull MessageContainer messages, @NotNull PartyResolver.Resolution.Refused refused);
    public static @NotNull Component invalid(@NotNull MessageContainer messages, @NotNull PartyName.Parsed.Invalid invalid);
}
```

Removed: `addTo`, `read`, `Read`, and the `PartyFlag` parameters. `refusal` fills `<name>`,
`<player>`, `<type>` (from `refused.type()`, lower case, or empty) and `<choices>` (joined with
`, `). `invalid` fills `<name>` and `<type-prefix>` with `invalid.text()`.

Suggestions: players bare; the sender's non-personal, non-archived accounts as
`PartyType.of(kind).typed(displayName)`, or `gov:#<id>` (and so on) when the display name is blank;
groups as `PartyType.GROUP.typed(groupName)`. `accountSuggestions` offers the account forms only.

Each command:

- Remove the `PartyFlags.addTo(...)` wrapper around the builder, and the
  `if (!(PartyFlags.read(ctx) instanceof ...)) { ... PARTY_MULTIPLE_TYPE_FLAGS ... }` block.
- Pass `PartyType.ALL` to `resolveThen` (`set landlord`, `set authority`, `fee approve`,
  `fee reject`, `list`), and drop the flag argument from `resolveOrDefault` (`create` and
  `register`, leasehold and freehold).
- `GroupCommandGroup.executeMap`: remove the `flag == null || flag == PartyFlag.GROUP` check and
  pass `PartyType.ACCOUNTS`.
- `ListCommand`: `Target` loses `flag`; `pageLink` loses its `PartyFlag` parameter and no longer
  appends `--<type>`. The name goes into the link as typed, quotes and prefix included. Remove the
  `PARTY_TYPE_FLAG_WITHOUT_NAME` branch.

Messages:

- Remove `PARTY_MULTIPLE_TYPE_FLAGS`, `PARTY_TYPE_FLAG_WITHOUT_NAME`, `GROUP_ACCOUNT_FLAG_REQUIRED`
  and their `messages.yml` entries.
- `party.unknown-account`: replace "For a business or system account that is not yours, write
  `#<id>`" with "For a system account that is not yours, write `sys:#<id>`".
- Help text (`messages.yml` lines near 303, 350, 352, 357, 359, 365, 375, 400): drop
  `[type flag]` and `[--government|--business|--system|--group]`. Replace the line near 365 with:
  "A name can be a player, an account or a group. Add `plr:`, `gov:`, `bus:`, `sys:` or `grp:`
  when a name could mean more than one, `#<id>` for any account, and quotes for a name with a
  space." The `/realty add` and `/realty remove` `--group` lines (317 to 320) are a different
  flag and stay.

- [ ] Rewrite the tests first:
  - `PartyArgumentsTest`: today's suggestion tests, now expecting `gov:Name`, `bus:"Acme Inc."`
    (an account with a space, which today expects `#id`), `gov:#12` for a blank display name,
    and `grp:mayors`.
  - `PartyArgumentsWithoutTreasuryTest`: players only, as today.
  - Delete `PartyFlagPositionTest`.
  - `NowFlagPositionTest`: build `set landlord` without `PartyFlags.addTo`; drop any type flag
    from its inputs.
  - `PartyNameBrigadierTest`: remove `PartyFlags.addTo` from the setup and the type flags from
    every input (`realty set landlord #105545 sia1_10b`, `realty list #105545 --page 2`, ...).
  - `ListCommandNamesTest`: `pageLink(..., name, 2)` without the flag; the expected command for a
    `gov:GovSecurity` name is `/realty list gov:GovSecurity --page 2`.
  - Add `refusalFillsTheChoices` to `PartyArgumentsTest`: `refusal` of a `Refused` with
    `PARTY_AMBIGUOUS_NAME` and two choices renders both.
- [ ] Run `./gradlew :realty-paper:test --tests "*PartyArguments*" --tests "*PartyNameBrigadierTest" --tests "*NowFlagPositionTest" --tests "*ListCommandNamesTest"`
  and expect FAIL to compile: `PartyArguments` does not exist.
- [ ] Implement the rename, the commands, the messages and the help text as above.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`, and `grep -rn -- '--government\|--business\|--system\|PartyFlags' realty-paper/src`
  to confirm only the `PartyFlag` enum (removed in Task 5) and the add/remove `--group` remain.
- [ ] Commit: `feat(party)!: name a party's type with a prefix instead of a flag`.

## Task 5: settings.yml and fees.yml parties, and remove `PartyFlag`

**Files:**
- Modify `main/java/.../settings/PartySetting.java` (`type` becomes `@Nullable PartyType`)
- Modify `main/java/.../settings/DefaultParties.java` (`resolveSetting`, `resolvePlayer`)
- Modify `main/java/.../fees/ConfiguredLevyCatalog.java` (no API change; it calls `resolveSetting`)
- Modify `main/java/.../command/util/PartyResolver.java` (delete the deprecated method)
- Delete `main/java/.../command/util/PartyFlag.java`
- Modify `main/resources/settings.yml` (header comment, lines 3 to 5)
- Test: modify `test/java/.../settings/DefaultPartiesTest.java`, `SettingsConfigTest.java`,
  `FeesConfigTest.java` (if it names `PartyFlag`)

**Interfaces:** `DefaultParties.resolveSetting(String key, PartySetting setting, PartyResolver resolver, List<String> errors)`
keeps its signature and gains a private overload taking `Set<PartyType> accepted`.

- `resolveSetting`: a `uuid` with no type, or with `type: player`, is `Party.personal(uuid)` as
  today. Otherwise `PartyName.fromSetting(setting.type(), name)`; an `Invalid` result adds
  `key + " could not be parsed: '" + name + "' (" + messageKey + ")"` to `errors`. A valid name is
  resolved with `resolver.resolve(partyName, accepted, null)`.
- The rule that a business or system default must be `#<id>` is kept for `SYSTEM` only.
- `resolvePlayer` (titleholder, escrow): accepts no type or `type: player`, and resolves with
  `PartyType.PLAYERS`. Any other type keeps today's error.
- `settings.yml` header:
  ```yaml
  # type: player | government | business | system | group. Without a type, the name is looked up
  # as every type and must match exactly one; give a type, or #<id>, to be sure.
  # For a player, `uuid: <uuid>` may be given instead of `name`.
  # A system account is named as #<id>. A name with a space needs no quotes here.
  ```

- [ ] Update the tests first:
  - `DefaultPartiesTest`: replace `PartyFlag` with `PartyType`, and stub
    `resolver.resolve(eq(new PartyName(GOVERNMENT, "GovSecurity", null)), eq(PartyType.ALL), isNull())`
    and so on in place of the string-and-flag stubs. Add `untypedId_resolvesAnyAccount`
    (`name: "#12"`, no type), `typePlayer_isAccepted` (as authority and as titleholder),
    `businessByName_isAccepted` (replacing the test that expected it refused),
    `untypedName_matchingAGovernment_resolves`, and `systemByName_isRefused`.
  - `SettingsConfigTest`: `PartyFlag.GOVERNMENT` → `PartyType.GOVERNMENT`; add a case reading
    `type: player`.
- [ ] Run `./gradlew :realty-paper:test --tests "*DefaultPartiesTest" --tests "*SettingsConfigTest" --tests "*FeesConfigTest"`
  and expect FAIL to compile: `PartySetting` still takes a `PartyFlag`.
- [ ] Implement as above, then delete `PartyFlag.java` and the deprecated `resolve` overload.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`, and `grep -rn 'PartyFlag\b' realty-paper/src` to confirm nothing remains.
- [ ] Commit: `feat(party): parties in settings use prefixes and bare-name lookup`.

## Task 6: Live checks

Brigadier parsing and tab completion only show on a real client, so this task has no test command.
Start the dev server with Treasury and Business (`./gradlew :realty-paper:runServer`), and with an
operator account:

1. `/realty set landlord bus:<firm> <region>`, then `gov:<name>`, `#<id>` and `grp:<group>`: each
   sets the landlord, and the reply and `/realty info` show `<name> (<type>)`. Repeat with the bare
   `<firm>`, `<name>` and `<group>`, each of which matches only that party.
2. Type `/realty set landlord ` and check that tab completion offers players bare and accounts
   and groups prefixed, with a name that has a space in quotes.
3. Create a government account with the same name as a player who has joined. The bare name is
   refused with both prefixed forms listed; `plr:` and `gov:` with it each succeed.
4. `/realty create freehold <name> --authority gov:<name>` creates the freehold.
5. `/realty group map <group> bus:<firm>` maps the group; `/realty group map <group> <player>` is
   refused with `group.account-required`.
6. With a firm whose name has a space: `/realty set landlord "<firm>" <region>` and
   `/realty create leasehold … --landlord bus:"<firm>"` each work. `/realty set landlord "<firm>`
   (no closing quote) is refused with `party.unclosed-quote`.
7. `/realty set landlord Steve <region> --government` is refused as an unknown flag.

Record the results in the pull request description. There is no `CLAUDE.md` in this repository, so
no documentation task follows. The release notes, written at release time, list the removed flags
with their prefix replacements (spec, *Conventions that apply*).
