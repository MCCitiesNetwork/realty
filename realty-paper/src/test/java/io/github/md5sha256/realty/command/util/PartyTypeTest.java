package io.github.md5sha256.realty.command.util;

import io.github.md5sha256.realty.api.AccountKind;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Optional;
import java.util.Set;

class PartyTypeTest {

    /** {@link PartyType#of} and each type's account kind state the same pairs, and must agree. */
    @ParameterizedTest
    @EnumSource(AccountKind.class)
    void eachAccountKindMapsToTheTypeThatHasIt(AccountKind kind) {
        Assertions.assertEquals(Optional.of(kind), PartyType.of(kind).accountKind());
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
    void onlyAnAccountTypeHasAnAccountKind() {
        Assertions.assertEquals(Optional.empty(), PartyType.PLAYER.accountKind());
        Assertions.assertEquals(Optional.empty(), PartyType.GROUP.accountKind());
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
