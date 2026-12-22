# Treasury Parties, Stage 2: Titleholders and Buyers — Design

Date: 2026-12-20
Status: Approved

Builds on `2026-09-29-treasury-parties-design.md` (stage 1: landlords and authorities),
`2026-10-31-sale-fees-design.md` (holding account, fee lines) and
`2026-11-21-party-name-prefixes-design.md` (how a party is written). It replaces the stage 2
outline in the first of these.

## Purpose

Since 2.0.0 a government, firm or group can be a landlord or an authority, but only a player can
hold a title or buy one. A firm's plot is therefore held by one of its people, who pays its tax
personally and takes the plot with them when they leave.

After this stage an account or group can:

- hold the title to a freehold, and receive the money when it is sold;
- buy, bid, make offers and pay instalments from its own account;
- pay its own property tax.

It also separates two questions that the WorldGuard owner list answers together today: **who acts
for the owner**, which follows the account and is the same on every plot, and **who may build on
this plot**, which is chosen plot by plot.

## Scope

In scope: the titleholder role, every purchase path, plot access, property tax, and the listings,
notices, REST and API that show them.

Out of scope:

- **Tenants.** A tenant is still a player. That is stage 3.
- **LuckPerms groups on a Treasury account.** Treasury supports them, but its API returns only
  the players listed directly. Using them needs a change in hibernia-economy.
- **Website roles** in economy-explorer. They govern the website and have no in-game meaning.
- **Vault-only servers** keep today's behaviour: only players hold titles and buy.

## Decisions

| Question | Decision |
|---|---|
| One spec or two | One spec and one release, for holding and buying |
| Who manages an account's plot | Account members, or authorizers only, per `account-managers` |
| Who spends, sells or gives up | Authorizers only |
| Who builds on an account's plots | Every member and authorizer, on all of its plots |
| Who else builds | A separate list for each plot |
| How the list names firm staff | `bus:<firm>` and `bus:<firm>/<role>`, using the firm's own roles |
| Property tax | Each account is its own owner; government and system accounts exempt by default |
| When a firm closes | Its plots, and what it is owed, pass to its proprietor personally |

## 1. Who may do what

Three tiers apply to a freehold whose titleholder is an account or a group.

| Tier | Account | Group |
|---|---|---|
| Build | member or authorizer | member of the group |
| Manage | per `account-managers`: members (default) or authorizers only | member of the group |
| Dispose and spend | authorizer | authorizer of the mapped account |

With `account-managers: authorizers`, a plain member can build and nothing else.

For a firm, Business decides who is in each tier. It makes the proprietor and staff with `ADMIN`
authorizers, and staff with `FINANCIAL` members. Other employees are not on the account at all;
they build only where a plot's access list lets them.

The last two tiers are stage 1's `ActorContext.manages` and `ActorContext.reassigns`.

| Action on a titled freehold | Tier |
|---|---|
| Edit plot access, signs, tags, schematics, subregions | manage |
| Unset the price, cancel an auction, reject offers, turn offers on or off | manage |
| Set the price, accept an offer, start an auction | dispose |
| Transfer, set or unset the titleholder | dispose |
| Invite or remove an agent; set, approve or reject a fee for the seller | dispose |
| Buy, bid, offer, withdraw an offer or pay, with `--as` | spend |

**Why the split:** stopping a sale is reversible and starting one is not. An agent can start an
auction, and an approved fee reduces what the owner is paid, so both need an authorizer.

Each command keeps its permission node, and its existing `.others` or bypass node still skips the
ownership check. **No bypass lets an admin spend an account's money:** the spend check tests
`reassigns` membership only. Holding an admin permission is not consent to use a firm's funds.

`/realty auction cancel` has no ownership check today: anyone with its permission can cancel any
auction. It gains one, on every freehold. `realty.command.auction.cancel.others` (default `op`) lets
staff go on cancelling any auction. An operator who gave the existing node to staff who are not ops
must give them the new one too.

A player who acts for the titleholder, as member or authorizer, cannot be its agent: they would keep
an agent's rights after leaving. When the title changes hands, the old titleholder's agents, their
fees and the open invites end.

Two existing rules are unchanged:

- While a freehold has no titleholder, its authority acts for it, and any manager of the
  authority may price, auction or sell it.
- A manager of the authority, or a sanctioned agent, may run the offers and auctions of a titled
  freehold too.

### Replacing the WorldGuard owner checks

These decide ownership by looking for the player's UUID in the WorldGuard owners: `TransferCommand`,
`AgentInviteCommand`, `AgentInviteWithdrawCommand`, `AgentRemoveCommand`, `SchematicCommandGroup`,
`AddCommand`, `RemoveCommand` and `SubregionSelectionValidator.candidateParents`. Account members
now appear in that list so that they can build, so it no longer says who may manage or sell.

For a freehold with a titleholder they use `ActorContext` against the titleholder instead. For any
other region (a leasehold, whose owner is its tenant, or a region with no contract) they keep the
WorldGuard check. A vacant leasehold has no tenant, so there only its landlord counts, and it keeps no
WorldGuard owners of its own. A freehold without a titleholder is also run by its authority. `ActorContexts.forRegion` adds the titleholder to its candidates. Building a
context does I/O, so these commands build it on the database executor and return to the main
thread before touching WorldGuard.

`UnrentCommand` concerns a tenant and waits for stage 3. Region suggestions keep using WorldGuard
ownership: they may offer a member a plot they cannot transfer, and the command then refuses.

### Receiving a title

A non-admin may give a title to an account or group only if they are one of its authorizers, as for
taking one away. Otherwise a plain member could load a firm with plots it must pay tax on, or move
their own plot to a government account that pays none and go on managing it. Giving a title to a player needs no consent, as today.
`transfer` and `set titleholder` follow the same rule; an admin with the command's `.others`
permission, or `set titleholder` from the console, is not held to it.

### Conflict of interest

Stage 1's rule for authorities extends to titleholders. A player who manages the titleholder may
not buy, bid on or offer for its plot, for themselves or for another party.
`realty.bypass.conflict-of-interest` lifts it.

**A party never deals with itself**, even with that permission. Parties are the same when they use
the same money: group `police`, mapped to account 5, and account 5 itself are one party here.
`Party.sharesWallet(Party)` decides this. It compares player UUIDs, or the account ids of accounts
and groups. It is used for:

- buying, bidding on or offering for one's own plot;
- "you are already the highest bidder";
- a fee whose recipient is the buyer, which is skipped;
- the owner a plot counts toward for property tax.

The existing outcomes `IsTitleHolder` and `IsOwner` report both refusals. Their messages are
reworded to cover "you act for the owner".

### Subregions

A subregion's landlord is its parent's titleholder, whatever kind of party that is:

- **On creation,** the landlord is the parent's titleholder, not the player who made the selection.
  Today it is always that player. Left alone, an employee who subdivides a firm's plot would
  collect its rent personally. When the parent has no titleholder, or an admin bypassed the
  ownership check, the creating player is the landlord, as today.
- **On every title change,** including a purchase by an account, the children's landlord becomes the
  new titleholder. `updateChildLandlords` takes a `Party`.
- **In WorldGuard,** a vacant child of a plot held by an account or group gets no owner of its own,
  because it inherits its parent's. A child of a player's plot still gets that player.

`quickCreateSubregion` gains an overload taking the landlord as a `Party`.
`SubregionLandlordUpdater` has no callers and is deleted.

### When a firm closes

Disbanding a firm pays its balance to the proprietor, archives its accounts and unlinks them from
the firm. Business does nothing about land, and Realty must: nothing can be paid to an archived
account, so the firm's plots could not be sold, its tenants could not pay rent, and its property
tax would stop while its people kept the buildings.

**Realty passes the firm's place to its proprietor, as a player.** The land then follows the money.

| What names the firm's account | What happens |
|---|---|
| Titles it holds | The proprietor becomes the titleholder |
| Leases it is landlord of, subregions included | The proprietor becomes the landlord; tenants keep their terms |
| Freeholds it is the authority of, and its authority levies | The proprietor becomes the authority. A levy the proprietor already has wins |
| Standing fees paid to it | Paid to the proprietor. Where the proprietor already has a fee on that plot, the firm's is removed |
| Unpaid fee lines and pending refunds | Paid to the proprietor |
| Its bids, offers and part-paid purchases | Withdrawn, and instalments refunded to the proprietor. A won auction passes to the next bid, as on expiry |
| `bus:` entries naming it, on any plot | Deleted, with the people they added |

This is a change of owner without a sale, so it does not use the title-change path. Price, listing,
auctions, offers received, fee approvals, and people added by name all stay. Agents go, with their fees
and open invites: any authorizer of the firm may have appointed them, and the proprietor may not know. The plot's
WorldGuard owners become the proprietor alone, so former staff lose the access they had through the
firm. Bids and offers the proprietor made personally on the firm's plots are withdrawn and
refunded, because a party never deals with itself.

**Detecting it.** Business announces nothing, so Realty looks at each business account it uses.
The account's firm has closed when the account is archived in Treasury **and** Business no longer
links it to any firm (`getFirmByAccountId` returns `null`). The proprietor is the account's owner in
Treasury, `Account.ownerUuid`. Business keeps that in step with the proprietor, and archiving does
not change it, so Realty stores nothing about firms.

Archived alone is not enough. While Business still links the account to a firm, nothing moves:

- If the firm is open, an admin archived the account. A warning is logged.
- If the firm is disbanded, closing that account failed part-way. Realty waits until the disband is
  run again.

Without Business, or when it cannot answer, nothing moves either.

**When it runs.** At the start of every sync, and before owners are counted in a property tax run,
so that closing a firm just before tax is due does not avoid it. Each region is changed in its own
transaction, in its turn in the region's queue. Doing it twice changes nothing, so a run cut short
is finished by the next.

**Afterwards.** Title and landlord changes are recorded in history as `SET_TITLEHOLDER` and
`SET_LANDLORD`, with no acting player. Older history still names the firm. The proprietor gets one
notice with the number of plots received, and the log lists them. Reopening the account does not
move anything back.

**Not covered.** Government and system accounts have no proprietor. If one is archived, its plots
stay with it, and the log warns until an admin gives them to someone else. The same goes for a
group mapped to a closed firm's account: the group still exists, and an admin can map it to another
account.

### Where the rules are enforced

The backend enforces every tier, as it does in stage 1, so that other plugins get the same answer
as commands. The command checks first only to give a better message.

- Spending without the right returns a new case, `NotAuthorizedToSpend`, on `BuyResult`,
  `BidResult`, `OfferResult`, `PayBidResult`, `PayOfferResult` and `WithdrawOfferResult`.
- Giving a title without the right returns the existing `SetTitleHolderResult.NotAuthorized`.

## 2. Commands

### Buying as an account or group

`--as <party>` is added to:

```
/realty buy [region] --as bus:Acme
/realty auction bid <amount> [region] --as bus:Acme
/realty auction paybid <amount> [region] --as bus:Acme
/realty offer send <price> [region] --as bus:Acme
/realty offer pay <amount> [region] --as bus:Acme
/realty offer withdraw [region] --as bus:Acme
```

- The region argument of these commands uses `RegionOrFlagParser`, as `buy` does already. With the
  plain region parser, `/realty auction bid 100 --as bus:Acme` would read `--as` as a region name.
- The value uses the 2.6.0 grammar through `PartyArguments.nameFlag`. Without it the player acts
  for themselves, as today.
- The named party must be an account or group the player may spend for; otherwise the command
  refuses before anything is written. Naming oneself (`plr:Steve` typed by Steve) is accepted;
  naming another player is refused.
- The confirmation link of a buy with fees repeats `--as`, so confirming cannot switch payer.
- When a player pays or withdraws without `--as`, has no such bid or offer of their own, but may
  spend for a party that has one, the reply names that party. Realty never chooses the payer.

`fee set` and `fee remove` keep their `--authority` flag. When the titleholder is an account or
group, an authorizer who leaves out `--authority` sets the fee as the titleholder, and it is paid to the
titleholder's account rather than to the person typing.

### Titleholder names

`set titleholder`, `transfer`, and `--titleholder` on `create freehold` and `register freehold`
accept every party type. `default-freehold-titleholder` in `settings.yml` does too. A bare name is
looked up as every type and refused when it matches more than one, as for a landlord.

### Plot access

| Typed | Lets these people build |
|---|---|
| `/realty add Steve`, `plr:Steve` | the player |
| `/realty add grp:builders` | the LuckPerms group, which needs no account mapping |
| `/realty add bus:Acme` | everyone Acme employs |
| `/realty add bus:Acme/Architect` | Acme's employees with the role Architect |
| `/realty add bus:"Acme Inc./Site Architect"` | the same, for names with spaces |
| `/realty add gov:Interior` | members and authorizers of that government account |

- `/realty remove` takes the same names. **`--group` is removed from both commands.** 2.6.0 moved
  the other commands to prefixes and missed these two.
- An entry lets people build and gives no say over the plot or the account.
- Any firm may be named, so a contractor's staff can be let in.
- `/` separates firm from role. Firm names cannot contain it, so the text is split at the first
  one. A role needs the `bus:` prefix: `Acme/Architect` is refused with the prefixed form.
- `#<id>` and `bus:#<id>` work. A system account, or a personal account's id, is refused.
- A role must exist in the firm when it is added, matched without regard to case.
- A name without a prefix is only ever a player. One that is a firm, a government account or a mapped
  group is refused with the prefixed form: a firm can take the name of a player the server has
  forgotten, and its whole staff would be let in instead. An unmapped group must be written `grp:`,
  because Realty has no list of them to search.
- An unknown player is refused. Today any text is accepted, so `/realty add grp:builders` reports
  success and adds a player who does not exist.
- Firm names need the Business plugin. Without it they are refused with a message that says so.
- The reply says who was let in: "Added all staff of Acme", "Added Acme's Architects".

In `set landlord bus:Acme` the name means the firm's account, and here it means the firm's staff.
**Why accept that:** only an account can own, only people can build, and the reply spells it out.

A tenant can use these too, for example to let in a contractor. Players and groups can be added to
any WorldGuard region, as today. `bus:` and `gov:` entries need a region registered with Realty,
because they are stored against it, and are refused elsewhere.
Entries are cleared wherever Realty clears a region's members today: on a sale, a transfer, and
the end of a lease.

`/realty remove Steve` is refused when Steve has access only through an entry, and the reply names
it. Removing him would last only until the next sync.

### Sync

`/realty sync` runs the sync of section 4 at once. Permission `realty.command.sync`, default `op`.

## 3. Data model: migration V25

### Titleholders and buyers

| Table | Old column | New column | Acting player |
|---|---|---|---|
| `FreeholdContract` | `titleHolderId UUID NULL` | `titleHolderPartyId INT NULL` | – |
| `FreeholdHistory` | `buyerId UUID NULL` | `buyerPartyId INT NULL` | – |
| `FreeholdContractBid` | `bidderId` | `bidderPartyId INT NOT NULL` | `placedBy UUID NOT NULL` |
| `FreeholdContractBidPayment` | `bidderId` | `bidderPartyId INT NOT NULL` | `placedBy UUID NOT NULL` |
| `FreeholdContractOffer` | `offererId` | `offererPartyId INT NOT NULL` | `placedBy UUID NOT NULL` |
| `FreeholdContractOfferPayment` | `offererId` | `offererPartyId INT NOT NULL` | `placedBy UUID NOT NULL` |
| `SaleFee` | `buyerId` | `buyerPartyId INT NOT NULL` | `placedBy UUID NOT NULL` |
| `PendingRefund` | `buyerId` | `buyerPartyId INT NOT NULL` | `placedBy UUID NOT NULL` |

Every new party column is a foreign key to `Party (partyId)`. A player who buys, bids, makes an
offer or receives a title now needs a `Party` row. It is created before the caller's transaction,
with `partyIdCreatingIfAbsent`, as for landlords; history writes still only look one up.

**Why two columns:** the party says whose money and whose plot it is. The player says who caused
it, for Treasury's ledger and for notices. An instalment may be paid by a different authorizer from
the one who bid; its ledger initiator is whoever paid it.

These stay player UUIDs because they record a person acting: `auctioneerId`, `inviterId`,
`inviteeId`, `acceptedBy`, `setBy`, and the sanctioned auctioneers.

The migration, in SQL only:

1. Create a `Party` and `PersonalParty` row for every distinct UUID in the eight old columns that
   has none. V19 did this only for landlords and authorities.
2. Add each new column as nullable, fill it by joining `PersonalParty`, and set `placedBy` to the
   old UUID. Then make it `NOT NULL` where the table says so, and add the foreign key.
3. Add the new unique keys and indexes **before** dropping the old ones. `unique_offer`,
   `unique_payment`, `unique_freehold_contract` and `unique_bid_payment` start with a column that
   is itself a foreign key, and InnoDB refuses to drop the last index that supports one.
4. Drop the old keys, indexes and columns.

The unique keys keep their meaning: one offer per party and region, and one payment per party and
auction. All existing rows become personal parties with no change in behaviour, including sales
part-way through payment, pending refunds and unpaid fee lines. MariaDB commits each schema change
as it runs, so a failure part-way is recovered from a backup, as for V19.

### Plot access

```sql
CREATE TABLE PlotAccess (
    plotAccessId   INT PRIMARY KEY AUTO_INCREMENT,
    realtyRegionId INT NOT NULL,
    accountId      INT NOT NULL,
    accountKind    ENUM ('BUSINESS','GOVERNMENT') NOT NULL,
    roleName       VARCHAR(64) NOT NULL DEFAULT '',   -- '' means everyone
    addedBy        UUID NULL,                         -- NULL for the console
    addedAt        DATETIME NOT NULL DEFAULT NOW(),
    UNIQUE (realtyRegionId, accountId, roleName),
    FOREIGN KEY (realtyRegionId) REFERENCES RealtyRegion (realtyRegionId) ON DELETE CASCADE
);

CREATE TABLE PlotAccessMember (
    realtyRegionId INT NOT NULL,
    playerUuid     UUID NOT NULL,
    PRIMARY KEY (realtyRegionId, playerUuid),
    FOREIGN KEY (realtyRegionId) REFERENCES RealtyRegion (realtyRegionId) ON DELETE CASCADE
);
```

- `PlotAccess` holds firm and government entries only. Players and groups stay in WorldGuard's
  member list, which is already their only record.
- `PlotAccessMember` records the members Realty added **because of** an entry. Without it, Realty
  could not tell Steve the Architect from Steve who was added by name, and losing the role would
  remove both.
- A player who is already a member is never recorded. Adding a recorded player by name deletes the
  record, so they keep access whatever happens to the entry.
- A firm is stored by account id, which survives a rename. Any of its accounts identifies it.
- `roleName` is `''` rather than `NULL` for everyone, because a unique key treats `NULL`s as
  different.

### Clearing access

Deleting `PlotAccess` rows and clearing members happen in one helper, so that no path clears one
and forgets the other.

## 4. Building access

| What | WorldGuard | Source |
|---|---|---|
| Player titleholder | owner | unchanged |
| Account titleholder | one owner per member and authorizer | Treasury |
| Group titleholder | the group as an owner group | WorldGuard asks the permission plugin; no sync |
| Player or `grp:` entry | member | WorldGuard itself |
| `bus:` entry | one member per employee | Business |
| `gov:` entry | one member per member and authorizer | Treasury |

**Why owners for the titleholder and members for entries:** the two lists have different sources
and lifetimes. For a plot held by an account, the owner list belongs to Realty and is replaced as a
whole, so it needs no record of what Realty put there.

On a plot held by an account or group, an owner added by hand with WorldGuard's own commands is
removed at the next sync. Use `/realty add` instead. Other plots' owners are not touched.

A subregion inherits its parent's owners in WorldGuard, so a firm's members can build in its
subregions, as a player titleholder can today.

### When it runs

On a title change or an access change, for that region; on the first server tick; every
`plot-access-sync-seconds` (default 300); and on `/realty sync`. Treasury and Business announce no
membership changes, so a fired employee can build until the next run.

The stage 1 outline also suggested syncing on join. That is left out: the timer already bounds the
delay, and join is when the server is busiest.

### One run

1. **Closed firms:** pass on the plots of any firm that has closed (section 1).
2. **Database executor:** read the plots held by accounts, and the access entries. Read each
   account's members and each firm's employees once, however many plots use them.
3. **Main thread, a bounded number of regions per tick:** compare with WorldGuard, and collect the
   regions that differ. Normally there are none.
4. **For each region that differs, in its turn in the region's queue** (`serializeRegion`): read
   its titleholder and entries again, then write the difference. Without the second read, a run
   that began before a sale would put the old owner's staff on the new owner's plot.

Only one run is active at a time; a request made during a run starts one more after it.

### When a source cannot be read

| Case | Result |
|---|---|
| Treasury or Business throws, or Business is not installed | Nothing changes for the plots that use it; one warning per run |
| The account is archived or missing, and not because its firm closed | Owners stay as they are; one warning per account until it recovers |
| The firm has closed | Its plots and entries are dealt with as in section 1 |
| The role was renamed or deleted | The entry matches nobody, and the people it added are removed |
| An access entry's account is archived, or its firm is disbanded or gone | The entry lets nobody in, and the people it added are removed; one warning |
| The account has no members listed | Its plots have no owners |

A failure to read is never treated as an empty list: an outage must not lock a firm out of its
buildings.

### Reading staff from Business

`FirmStaff`, an interface Realty owns, returns a firm's current employees with their roles.
`BusinessFirmStaff` implements it with `BusinessApi`: `firms().getFirmByAccountId(accountId)` and
`staff().getEmployees(firmId)`. The proprietor is always included in "all staff".
`FirmStaff.NONE` is used without Business, or when its API lacks these methods.

- `business-api` is added as `compileOnly`, from the repository that already serves
  `treasury-api`. No new version of `treasury-api` is needed.
- `paper-plugin.yml` gains `Business` with `required: false`, `join-classpath: true` and
  `load: OMIT`. Business names Realty in its own `softdepend` and enables after it, so
  `load: BEFORE` would be a cycle.
- The service is looked up on each use, as `BusinessFirmLookup` does, because Business registers
  later and may reload.

**Proven on a live server** on 2026-12-20 (Paper build 273). With this entry, Realty's own class
loader reads `BusinessApi` directly, so no reflection is needed; without it, the same test fails
with `NoClassDefFoundError`. Realty still starts without Business.

## 5. Payments

The buyer passed to `EconomyProvider` becomes the buying party. `PartyWallets` already resolves
accounts and groups, and the initiator is the player who typed the command.

- **Buy.** The database is reserved first, then the seller and each fee recipient are paid from the
  party's account. A failure reverses the transfers made and the reservation, as today.
- **Instalments** go from the buying party to Realty's holding account.
- **Refunds** go back to the buying party. If its account has been archived since, the refund stays
  in `PendingRefund` and is retried, and the log names the account. For a closed firm, the next
  sync makes the proprietor the recipient.
- **Proceeds** go to the titleholder's account, or to the authority when nobody holds the title.
- **Runner-up.** An expired auction payment moves to the next bid. The new payment copies that
  bid's party and `placedBy`.
- **Levy brackets** count the titles held by the buying party's wallet, not by the player typing. An
  account and every group mapped to it are one wallet, as they are for property tax.
- **Mapping a group to another account** is refused while money is on its way: while the group is
  paying for a bid or an offer, or is owed a refund or a line of a sale. Otherwise a refund would
  reach an account that never paid. It is allowed when the group's present account is archived, as
  that money cannot move until the group has another account.
- Payments begun under the rules before sale fees still pay the seller directly.

Accounts that require authorization stay refused as parties. Treasury wants an authorizer for money
going into such an account as well as out of it, and scheduled refunds and payouts have no player.

**Realty's own holding account can no longer be named as a party.** Nothing refuses it today when
it is given by id, and a sale to or from it would mix a party's money with other buyers'
instalments. `PartyResolver` and the API both refuse it.

### Fees when a title changes

Fees set as the titleholder are deleted on a title change by their role alone. Today they are
found by the previous titleholder's UUID, which would leave a firm's fee behind when the person who
set it was not the titleholder. Other seller-paid fees need approval again, unless the new
titleholder receives the fee, or is a player who set it.

### Property tax

- An owner is a wallet. A player's plots count together, and so do an account's, along with those
  of any group mapped to it. Each owner is charged by the existing rules, from its own account.
- A player's deduplication key keeps its exact form, so an upgrade during a tax period cannot
  charge anyone twice. An account uses `realty:property_tax:account:<id>:<period>`.
- The account that receives the tax is never charged.
- Closed firms are dealt with first, so the proprietor is charged for the plots received.
- An account that is still missing, archived or requires authorization is skipped with a warning.

`taxes.yml` gains:

```yaml
# Which kinds of account pay no property tax. A group follows the account it is mapped to.
exempt-account-types:
  business: false
  government: true
  system: true
# Parties that pay no property tax, such as "bus:Acme" or "#42". Players may be listed here too.
exempt-parties: []
```

**Why true or false for each kind instead of a list:** empty keys in this file are refilled from
the defaults at startup, so a list could never be emptied to tax every kind. `exempt-uuids` keeps
working. A name in `exempt-parties` that cannot be resolved is logged, and its owner is taxed.

## 6. Configuration

`settings.yml` gains `plot-access-sync-seconds: 300`. Values below 60 are raised to 60, and it takes
effect on `/realty reload`. The comments on `default-freehold-titleholder` and `account-managers`
are updated. New keys reach an existing file as they do now, and `defaults/` shows the current form.

## 7. Notices, listings and display

- **Notices** to a seller or buyer go through `PartyRecipients`, which already expands accounts and
  groups. Notices about a bid, an offer or its payment also go to the player in `placedBy`.
  Recipients are de-duplicated and expanded off the main thread.
- **Offer inbox and outbox** include offers to or from every party the player manages, and name it.
- **`/realty list <party>`** fills `owned` for accounts and groups. `/realty list me` stays personal.
- **`/realty info`** shows the titleholder with its type, and lists entries as they are written
  (`bus:Acme/Architect`). The people added through an entry are not listed one by one.
- **Leaderboard, history, search, signs and placeholders** show the party's display name. The Plan
  extension still counts players only.
- **`/realty group unmap`** is also refused while a title, bid, offer, payment, fee line or pending
  refund names the group.

New messages cover: not allowed to spend for a party, not allowed to give a title to a party, the
hint to use `--as`, each kind of access added and removed, access held only through an entry,
unknown role, Business required, plots received from a closed firm, holding account refused, and
sync started and finished. Each has a `MessageKeys` constant and a line in `messages.yml`. Party, firm and role names are inserted as
plain text. Help loses `--group` and gains the new forms.

## 8. REST and the explorer

- `realty-rest` expects schema 25, so it is upgraded together with the plugin.
- Party fields keep their JSON shape. `titleholder`, buyer and leaderboard entries already use
  `PartyRef`; they can now hold any `kind`, so a client must read `kind` before parsing `id`.
- `GET /v1/parties/{kind}/{id}/regions` returns `owned` regions for accounts and groups.
- **The members endpoint must not publish staff lists.** It returns a region's WorldGuard owners and
  members without a login, and those lists now hold a firm's or government's people. economy-explorer
  shows a firm's roster only to the firm's own members. So the endpoint leaves out:
  - the owners, when the titleholder is an account;
  - every member recorded in `PlotAccessMember`.

  It gains an `access` list with the entries themselves, such as `bus:Acme/Architect`. People added
  by name, and groups, are returned as today. The filter is in `realty-rest`, which can read both
  tables. The query-service module still returns the full lists over its private, authenticated
  endpoint.

## 9. Public API and other plugins

- `buy`, `performBid`, `payBid`, `placeOffer`, `payOffer` and `withdrawOffer` gain overloads that
  take the buying `Party` beside the `ActorContext`. The existing forms buy as the player.
- The methods that assign a titleholder accept every party kind instead of failing. New overloads
  of `transferTitleHolder` take an `ActorContext` and apply section 1. The existing forms check
  nothing, as now, because a calling plugin is trusted.
- `ActorContext` gains `maySpend(Party)`, with no new record component.
- `RealtyBackend` results and records that carry a buyer's or titleholder's UUID carry a `Party`.
  Events gain `Party` constructors and getters. The old UUID getters stay deprecated and return
  `null` for a party that is not a player.
- **`FreeholdContractEntity.titleHolderId()` stays as a method**, returning the player's UUID or
  `null`. Treasury's web API plugin calls it by reflection and casts the result to `UUID`. Its
  group sync will not see plots held by accounts until it reads `titleHolder()`.

Changing the `RealtyBackend` records breaks plugins compiled against them. So does the new
`NotAuthorizedToSpend` case, for a plugin that switches over those results. The upgrade also needs an
operator. By the project's release rules that is a major version. The number is decided at release
time, along with whether to remove the forms 2.0.0 deprecated for 3.0.0.

### Types and files touched

| Area | Files |
|---|---|
| Parties and actors | `Party`, `ActorContext`, `ActorContexts`, `PartyResolver`, `AccountProblem` |
| Persistence | `V25`, its `MigrationStep`, the freehold, history, bid, offer, payment, sale fee and refund mappers and entities, new `PlotAccessMapper` and `PlotAccessMemberMapper` |
| Backend | `RealtyBackend`, `RealtyBackendImpl`, `SaleFeeResolver`, `FeeCalculator` |
| Paper API | `RealtyPaperApi`, `RealtyPaperApiImpl`, the purchase, offer, auction and title events |
| Plot access | new `PlotAccessName`, `FirmStaff`, `BusinessFirmStaff`, `PlotAccessSync`, `SyncCommand` |
| Closed firms | new `FirmClosure`, and `RealtyBackend.succeedParty` (one region at a time) and `succeedPartyElsewhere` |
| Commands | the purchase, title, agent, fee, subregion, `add`, `remove`, `info` and `list` commands |
| Money | `SaleSettlement`, `PropertyTaxListener`, `TaxSettings` |
| Resources | `settings.yml`, `taxes.yml`, `messages.yml`, `paper-plugin.yml` |
| Web | `SchemaVersionCheck`, `RegionHandler`, `RegionMembersHandler`, `OwnersLeaderboardHandler`, the OpenAPI document, the explorer |

## 10. Error handling

- **Refusals are sealed results** with a message each. Only a broken database or Treasury is an
  exception; it ends the command with `common.error` and is logged.
- **A payment that fails leaves nothing behind**, for an account as for a player (section 5).
- **An account unusable for payment** (archived, missing, changed kind, or requiring authorization)
  fails with the existing `PartyWallets` message, before any money moves.
- **An account unusable for a refund** leaves the refund pending and retried.
- **A sync that cannot read a source** changes nothing for the plots that use it (section 4).
- **V25 failing** disables the plugin, as any migration does. The operator restores the backup.

## 11. Upgrade

1. Stop `realty-rest` and the game server, and back up the Realty database.
2. Replace the plugin and its modules, and start the game server. V25 runs on startup.
3. Replace and start `realty-rest`.
4. Change scripts that use `/realty add` or `/realty remove` with `--group` to `grp:<name>`.
5. Check `exempt-account-types` in `taxes.yml` before transferring plots to accounts.
6. Give `realty.command.auction.cancel.others` to staff who are not ops but cancel others' auctions.

No plot changes owner in the upgrade. Plots held by a player for a firm are moved with
`/realty transfer bus:<firm> <region>`, or by an admin with `set titleholder`.

## 12. Conventions that apply

`database` (V25, mapper pairs), `threading` (Treasury and Business reads off the main thread),
`commands`, `configuration`, `currency`, `localisation`, `testing`, `live-server-testing` and
`release`, from `paper-plugin-playbook`. Where the project differs, the project wins: commands use
Cloud, amounts are rounded through `Money`, and new keys are merged into the operator's file.

## 13. Testing

- **Migration,** with Testcontainers: V25 on seeded data that includes a sale part-way through
  payment, a payment under the old rules, a pending refund, a `paying` fee line, a history entry
  with no buyer, and a UUID that already has a party. Every row keeps its owner, and the unique
  keys still refuse duplicates.
- **Backend:** each row of the action table in section 1 for a member, an authorizer, an outsider
  and an admin; spending refused under bypass; `sharesWallet` for a group and its account;
  conflicts with and without the permission; fees after a title change.
- **Payments:** buy, instalment, expiry, refund and runner-up for an account and a group; a failed
  fee transfer leaves nothing behind; an account archived between payment and refund.
- **Subregions:** the landlord after a member creates one on an account's plot, and after an account
  buys the parent.
- **Names:** `bus:Acme/Architect`, quoted forms, a role without a prefix, an unknown role, `sys:`
  refused, an unknown player refused.
- **Sync,** with fakes for Treasury, Business and WorldGuard: no change writes nothing; a role lost;
  a player both named and in a role; a source that throws; a title sold during a run.
- **Closed firms:** each row of the table in section 1; an account archived while its firm is open;
  a partly drained firm; Business missing or failing; a run cut short and repeated; the tax run
  charges the proprietor; price and people added by name survive, agents do not.
- **Tax:** exempt kinds and parties; a group and its account counted together; the destination
  skipped; the player's deduplication key unchanged, byte for byte.
- **REST:** the members endpoint for a plot held by an account and for one with entries names no
  staff, and still returns people added by name.
- **API:** a test that calls `titleHolderId()` by reflection, as Treasury's plugin does.
- **Guards:** the shipped `settings.yml`, `taxes.yml` and `messages.yml` load, and message keys
  match in both directions.
- **Live server,** where Treasury and Business already run: a firm buys a plot; an employee cannot
  build until `/realty add bus:<firm>`, and cannot again after being fired and a sync; a bid placed
  with `--as` is refunded to the firm; after `/firm disband` and a sync, the proprietor holds the
  plot and a tenant can pay rent to them.

## 14. Delivery

One release, built from one plan (`docs/superpowers/plans/2026-12-20-treasury-parties-stage-2.md`)
as a stack of six pull requests:

1. Reading a firm's staff from Business
2. V25, entities, mappers and API types, with behaviour unchanged
3. Authorization tiers, the owner checks, and accounts and groups as titleholders
4. Plot access and its sync, closed firms, and property tax
5. `--as` for buy, offers and auctions
6. Notices, listings, REST and explorer, help and release notes

Each builds and passes its tests alone. Nothing is released until all six are merged: from the
third to the last, the public members endpoint would publish a firm's staff.

## Known limitations

- **A member can still get money out of an account through Treasury.** Treasury lets any member
  spend, so staff with `FINANCIAL` could pay themselves and buy personally. Realty's
  authorizer rule covers only what is done through Realty.
- **Plots split over several firms pay less tax**, since each firm has its own free plots. The same
  is true of several accounts of one firm. An operator can lower `exempt-threshold`.
- **Access lags by up to one sync interval** after someone is hired, fired or promoted.
- **People who reach an account only through a LuckPerms group are not seen**, as in stage 1. Such
  a government can add the group to each plot with `grp:`.
- **A renamed firm role loses its entries**, because Business identifies a role by name. Add it
  again under the new name.
- **An authority's managers can still auction a titled plot** and accept offers on it. This
  predates the stage and now also applies to firms' plots.
- **One person can bid for two parties in the same auction**, for example personally and for a firm
  that does not own the plot. Realty treats them as separate bidders.
- **A firm's plots pass on at the next sync, not at once.** Until then, payments to the firm are
  refused before any money moves.
- **Closing one account of an open firm has the same effect.** When a proprietor archives a spare
  account, its balance goes to the firm's default account, but its plots go to the proprietor.
  Realty cannot tell this from a disband. The proprietor can transfer them back to the firm.
- **Closing a firm drops its bids.** A firm that won an auction can escape paying by disbanding. It
  gains nothing over not paying, which also passes the auction on.
- **Staff can be seen in the game.** WorldGuard's `/rg info` lists a region's owners and members to
  anyone allowed to use it. Since any firm can be added to a plot, a plot's manager could add a firm
  to see who works there.
- **A crash just after a title moves to a player can leave WorldGuard with the last holder's people.**
  WorldGuard saves its regions every 30 seconds, so the change can be lost even once it was made. The
  sync leaves a player's plot alone, as its owners may be edited by hand and it cannot tell a stale
  list from an edited one, and setting the same titleholder again changes nothing. An admin puts it
  right with WorldGuard's own commands. The REST API hides such a list unless the new holder was among the last holder's people.
- **Business's headquarters setting is separate.** Owning a plot does not set a firm's HQ.
