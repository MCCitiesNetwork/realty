package io.github.md5sha256.realty.access;

import io.github.md5sha256.realty.localisation.MessageKeys;
import io.github.md5sha256.realty.party.PartyName;
import io.github.md5sha256.realty.party.PartyPlaceholders;
import io.github.md5sha256.realty.party.PartyRefusal;
import io.github.md5sha256.realty.party.PartyType;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Map;

class PlotAccessNameTest {

    private static PlotAccessName parsed(String typed) {
        return Assertions.assertInstanceOf(PlotAccessName.Parsed.Ok.class, PlotAccessName.parse(typed)).name();
    }

    private static PartyRefusal refused(String typed) {
        return Assertions.assertInstanceOf(PlotAccessName.Parsed.Refused.class, PlotAccessName.parse(typed)).refusal();
    }

    @ParameterizedTest
    @CsvSource(quoteCharacter = '\'', value = {
            "bus:Acme, Acme, ''",
            "bus:Acme/Architect, Acme, Architect",
            "bus:\"Acme Inc./Site Architect\", Acme Inc., Site Architect",
            "bus:Acme/A/B, Acme, A/B",
    })
    void aFirmAndItsRole(String typed, String firm, String role) {
        Assertions.assertEquals(new PlotAccessName(new PartyName.Typed(PartyType.BUSINESS, firm), role), parsed(typed));
    }

    @Test
    void aFirmByItsId_andItsRole() {
        PartyName.TypedId firm = new PartyName.TypedId(PartyType.BUSINESS, 12);

        Assertions.assertEquals(new PlotAccessName(firm, ""), parsed("bus:#12"));
        Assertions.assertEquals(new PlotAccessName(firm, "Architect"), parsed("bus:#12/Architect"));
        Assertions.assertEquals(MessageKeys.PARTY_INVALID_ID, refused("bus:#x/Architect").messageKey());
    }

    @Test
    void everyOtherName_isReadAsAPartyName() {
        Assertions.assertEquals(new PlotAccessName(new PartyName.Bare("Steve"), ""), parsed("Steve"));
        Assertions.assertEquals(new PlotAccessName(new PartyName.Typed(PartyType.GOVERNMENT, "Roads/Rail"), ""),
                parsed("gov:Roads/Rail"));
        Assertions.assertEquals(MessageKeys.PARTY_UNKNOWN_PREFIX, refused("abc:Steve").messageKey());
    }

    @ParameterizedTest
    @CsvSource(quoteCharacter = '\'', value = {
            "Acme/Architect, bus:Acme/Architect",
            "\"Acme Inc./Site Architect\", bus:\"Acme Inc./Site Architect\"",
            "#12/Architect, bus:#12/Architect",
    })
    void aRoleWithoutAPrefix_isRefusedWithThePrefixedForm(String typed, String example) {
        PartyRefusal refusal = refused(typed);

        Assertions.assertEquals(MessageKeys.ACCESS_ROLE_NEEDS_PREFIX, refusal.messageKey());
        Assertions.assertEquals(Map.of(PartyPlaceholders.EXAMPLE, example), refusal.placeholders());
    }

    @ParameterizedTest
    @ValueSource(strings = {"bus:Acme/", "bus:/Architect", "bus:#12/"})
    void aMissingFirmOrRole_isRefused(String typed) {
        Assertions.assertEquals(new PartyRefusal(MessageKeys.PARTY_EMPTY_NAME, typed), refused(typed));
    }

    @ParameterizedTest
    @ValueSource(strings = {"bus:Acme", "bus:Acme/Architect", "bus:\"Acme Inc./Site Architect\"", "bus:#12/Architect",
            "gov:Interior", "Steve"})
    void typed_readsBackAsItself(String typed) {
        Assertions.assertEquals(typed, parsed(typed).typed());
    }
}
