package io.github.md5sha256.realty.database.mapper;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.database.entity.GroupMapping;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public interface PartyMapper {

    /** The id of the party's row, inserting the row if needed. A Group is never inserted here. */
    int findOrInsert(@NotNull Party party);

    /** A Group is found by groupName alone. */
    @Nullable Integer findId(@NotNull Party party);

    /**
     * The account party stored for {@code accountId}, whatever kind it was stored under, or
     * {@code null} when no row names it. Never inserts and never throws for a kind mismatch.
     */
    @Nullable Party.Account findAccountParty(int accountId);

    @Nullable Party selectById(int partyId);

    /** Every party that is not PERSONAL, in the order the rows were created. */
    @NotNull List<Party> selectNonPersonal();

    /**
     * The group's mapped party, or {@code null} if the group has no account yet. Group names
     * are stored in lower case; {@code groupName} is looked up case-insensitively.
     */
    @Nullable Party.Group findGroupParty(@NotNull String groupName);

    /**
     * The id of the group's row, locked until the transaction ends so that no contract or
     * history row can start to name the group meanwhile; {@code null} if the group has no
     * account. {@code groupName} must be in lower case. Locks the base row as well as the group's
     * row: a contract or history write that names the group takes a shared lock on the base row,
     * so it waits here rather than slipping in between the counts and the delete.
     */
    @Nullable Integer lockGroupId(@NotNull String groupName);

    /**
     * Creates the group's party, and the account's party first if it has none; returns the group's
     * party id. {@code groupName} must be in lower case. A plain insert, not an {@code INSERT IGNORE}:
     * that would also turn a name too long for the column into a warning and store it cut short.
     */
    int insertGroup(@NotNull String groupName, int accountId, @NotNull AccountKind accountKind);

    /** Points the group at another account's party, created if absent; its own party id does not change. */
    int updateGroupAccount(int partyId, int accountId, @NotNull AccountKind accountKind);

    int deleteGroup(int partyId);

    /**
     * How many contracts, bids, offers and their payments name the party: as landlord, authority,
     * titleholder, bidder or offerer.
     */
    int countContractsNaming(int partyId);

    /** How many history entries, sale fee lines and pending refunds name the party. */
    int countHistoryNaming(int partyId);

    /**
     * How many payments, refunds and fee lines still to be settled name the party: the purchases it
     * is paying for, the refunds it is owed, and the sale lines not yet paid to it.
     */
    int countMoneyMoving(int partyId);

    /** Every group that has an account, ordered by group name. */
    @NotNull List<GroupMapping> selectGroupMappings();

    /**
     * Every business account that something current names: a contract, an authority's levy, a standing
     * fee, a purchase, a fee line or refund not yet paid, or an access entry. Ordered by account id.
     */
    @NotNull List<Party.Account> selectBusinessAccountsInUse();

    /**
     * Every region where a contract, a standing fee, a purchase or an access entry names the account.
     *
     * @param partyId the account's party, or {@code null} when it has none and only entries can name it
     */
    @NotNull List<RealtyBackend.RegionRef> selectRegionsNaming(@Nullable Integer partyId, int accountId);
}
