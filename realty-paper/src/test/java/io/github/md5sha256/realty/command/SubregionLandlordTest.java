package io.github.md5sha256.realty.command;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.Party;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;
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

    private static SubregionDialog.Landlord named(String name) {
        return new SubregionDialog.Landlord(FIRM, name, FIRM);
    }

    @Test
    void theDialogNamesTheLandlord_andEachParentsWhenTheyDiffer() {
        Map<String, SubregionDialog.Landlord> landlords = new LinkedHashMap<>();
        landlords.put("a", named("Acme (business)"));
        landlords.put("b", named("Acme (business)"));
        Assertions.assertEquals("Landlord: Acme (business)", SubregionDialog.landlordText(landlords));

        landlords.put("c", named("Bob"));
        Assertions.assertEquals("""
                Landlord in a: Acme (business)
                Landlord in b: Acme (business)
                Landlord in c: Bob""", SubregionDialog.landlordText(landlords));
    }
}
