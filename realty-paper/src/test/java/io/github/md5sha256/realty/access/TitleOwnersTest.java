package io.github.md5sha256.realty.access;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldguard.protection.regions.ProtectedCuboidRegion;
import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.Party;
import io.paradaux.treasury.api.TreasuryApi;
import io.paradaux.treasury.model.economy.Account;
import io.paradaux.treasury.model.economy.AccountMember;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

class TitleOwnersTest {

    private static final int FIRM_ID = 7;
    private static final Party FIRM = Party.account(FIRM_ID, AccountKind.BUSINESS);
    private static final UUID MEMBER = UUID.randomUUID();
    private static final UUID AUTHORIZER = UUID.randomUUID();

    private TreasuryApi treasury;
    private Account account;
    private TitleOwners owners;

    @BeforeEach
    void setUp() {
        treasury = Mockito.mock(TreasuryApi.class);
        account = Mockito.mock(Account.class);
        owners = new TitleOwners(treasury);
    }

    private static AccountMember row(UUID player) {
        return new AccountMember(FIRM_ID, player, player, Instant.EPOCH);
    }

    @Test
    void player_ownsInPerson() {
        Assertions.assertEquals(new TitleOwners.Owners.Known(Set.of(MEMBER), Set.of()),
                owners.of(Party.personal(MEMBER)));
        Mockito.verifyNoInteractions(treasury);
    }

    @Test
    void group_ownsAsAGroup() {
        Assertions.assertEquals(new TitleOwners.Owners.Known(Set.of(), Set.of("police")),
                owners.of(Party.group("police", 5, AccountKind.GOVERNMENT)));
    }

    @Test
    void account_itsMembersAndAuthorizersOwn() {
        Mockito.when(treasury.getAccountById(FIRM_ID)).thenReturn(account);
        Mockito.when(treasury.getMembers(FIRM_ID)).thenReturn(List.of(row(MEMBER)));
        Mockito.when(treasury.getAuthorizers(FIRM_ID)).thenReturn(List.of(row(AUTHORIZER), row(MEMBER)));

        Assertions.assertEquals(new TitleOwners.Owners.Known(Set.of(MEMBER, AUTHORIZER), Set.of()), owners.of(FIRM));
    }

    @Test
    void nobody_hasNoOwners() {
        Assertions.assertEquals(new TitleOwners.Owners.Known(Set.of(), Set.of()), owners.of(null));
    }

    @Test
    void treasuryThrowing_isUnknown() {
        Mockito.when(treasury.getAccountById(FIRM_ID)).thenThrow(new IllegalStateException("no connection"));

        Assertions.assertEquals(new TitleOwners.Owners.Unknown("no connection"), owners.of(FIRM));
    }

    @Test
    void archivedAccount_isToldFromOneThatCannotBeRead() {
        Mockito.when(treasury.getAccountById(FIRM_ID)).thenReturn(account);
        Mockito.when(account.isArchived()).thenReturn(true);

        Assertions.assertInstanceOf(TitleOwners.Owners.Archived.class, owners.of(FIRM));
    }

    @Test
    void missingAccount_isUnknown() {
        Assertions.assertInstanceOf(TitleOwners.Owners.Unknown.class, owners.of(FIRM));
    }

    @Test
    void withoutTreasury_anAccountIsUnknown_andAPlayerIsNot() {
        TitleOwners without = new TitleOwners(null);

        Assertions.assertInstanceOf(TitleOwners.Owners.Unknown.class, without.of(FIRM));
        Assertions.assertInstanceOf(TitleOwners.Owners.Known.class, without.of(Party.personal(MEMBER)));
    }

    @Test
    void apply_replacesTheOwnersAsAWhole() {
        ProtectedCuboidRegion region = new ProtectedCuboidRegion("plot", BlockVector3.ZERO, BlockVector3.ONE);
        region.getOwners().addPlayer(UUID.randomUUID());
        region.getOwners().addGroup("old");
        region.getMembers().addPlayer(MEMBER);

        TitleOwners.apply(region, new TitleOwners.Owners.Known(Set.of(AUTHORIZER), Set.of("police")));

        Assertions.assertEquals(Set.of(AUTHORIZER), region.getOwners().getUniqueIds());
        Assertions.assertEquals(Set.of("police"), region.getOwners().getGroups());
        Assertions.assertTrue(region.getMembers().contains(MEMBER), "the members are not its business");
    }
}
