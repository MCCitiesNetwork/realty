package io.github.md5sha256.realty.party;

import io.github.md5sha256.realty.api.AccountKind;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

class PartyTypeTest {

    /** Every account kind maps to a type named by an account id, and no two kinds to the same one. */
    @Test
    void of_mapsTheAccountKindsOntoTheAccountTypes() {
        Set<PartyType> mapped = Arrays.stream(AccountKind.values())
                .map(PartyType::of)
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(PartyType.class)));
        Assertions.assertEquals(PartyType.ACCOUNTS, mapped);
    }

    @Test
    void typed_quotesANameWithASpace() {
        Assertions.assertEquals("bus:Acme", PartyType.BUSINESS.typed("Acme"));
        Assertions.assertEquals("bus:\"Acme Inc.\"", PartyType.BUSINESS.typed("Acme Inc."));
    }

    @Test
    void typedId_isThePrefixAndTheId() {
        Assertions.assertEquals("gov:#12", PartyType.GOVERNMENT.typedId(12));
    }

    @Test
    void prefixes_listsTheTypesInOrder() {
        Assertions.assertEquals("gov:, bus:, sys:", PartyType.prefixes(PartyType.ACCOUNTS));
        Assertions.assertEquals("plr:", PartyType.prefixes(Set.of(PartyType.PLAYER)));
        Assertions.assertEquals("plr:, gov:, bus:, sys:, grp:", PartyType.prefixes(PartyType.ALL));
    }

    @Test
    void byPrefix_ignoresCase_andIsEmptyForAnUnknownPrefix() {
        Assertions.assertEquals(Optional.of(PartyType.GOVERNMENT), PartyType.byPrefix("GOV"));
        Assertions.assertEquals(Optional.empty(), PartyType.byPrefix("g"));
    }

    @Test
    void typeName_isHowMessagesNameTheType() {
        Assertions.assertEquals("player", PartyType.PLAYER.typeName());
        Assertions.assertEquals("government", PartyType.GOVERNMENT.typeName());
        Assertions.assertEquals("business", PartyType.BUSINESS.typeName());
        Assertions.assertEquals("system", PartyType.SYSTEM.typeName());
        Assertions.assertEquals("group", PartyType.GROUP.typeName());
    }
}
