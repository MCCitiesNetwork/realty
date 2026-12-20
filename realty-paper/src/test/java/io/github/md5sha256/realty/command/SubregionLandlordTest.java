package io.github.md5sha256.realty.command;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.Party;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.UUID;

/** Who is paid the rent of a subregion made with the wand. */
class SubregionLandlordTest {

    private static final UUID CREATOR = UUID.randomUUID();
    private static final Party FIRM = Party.account(7, AccountKind.BUSINESS);

    @Test
    void subregionByAMember_landlordIsTheFirm() {
        Assertions.assertEquals(FIRM, SubregionDialog.landlordOf(FIRM, CREATOR, true));
    }

    @Test
    void parentWithoutATitleholder_landlordIsTheCreator() {
        Assertions.assertEquals(Party.personal(CREATOR), SubregionDialog.landlordOf(null, CREATOR, true));
    }

    @Test
    void creatorLetInByAnAdminPermission_isTheLandlord() {
        Assertions.assertEquals(Party.personal(CREATOR), SubregionDialog.landlordOf(FIRM, CREATOR, false));
    }
}
