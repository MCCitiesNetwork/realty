package io.github.md5sha256.realty.command.util;

import io.github.md5sha256.realty.api.AccountKind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PartyTypeTest {

    /** {@link PartyType#of} and each type's account kind state the same pairs, and must agree. */
    @ParameterizedTest
    @EnumSource(AccountKind.class)
    void eachAccountKindMapsToTheTypeThatHasIt(AccountKind kind) {
        assertEquals(kind, PartyType.of(kind).accountKind());
    }

    @Test
    void typed_quotesANameWithASpace() {
        assertEquals("bus:Acme", PartyType.BUSINESS.typed("Acme"));
        assertEquals("bus:\"Acme Inc.\"", PartyType.BUSINESS.typed("Acme Inc."));
    }

    @Test
    void typedId_isThePrefixAndTheId() {
        assertEquals("gov:#12", PartyType.GOVERNMENT.typedId(12));
    }

    @Test
    void prefixes_listsTheTypesInOrder() {
        assertEquals("gov:, bus:, sys:", PartyType.prefixes(PartyType.ACCOUNTS));
        assertEquals("plr:", PartyType.prefixes(Set.of(PartyType.PLAYER)));
        assertEquals("plr:, gov:, bus:, sys:, grp:", PartyType.prefixes(PartyType.ALL));
    }

    @Test
    void onlyAPlayer_isFoundWithoutTreasury() {
        for (PartyType type : PartyType.values()) {
            assertEquals(type != PartyType.PLAYER, type.needsTreasury(), type.name());
        }
    }
}
