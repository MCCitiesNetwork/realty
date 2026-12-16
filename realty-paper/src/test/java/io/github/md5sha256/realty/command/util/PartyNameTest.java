package io.github.md5sha256.realty.command.util;

import io.github.md5sha256.realty.localisation.MessageKeys;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.assertEquals;

class PartyNameTest {

    private static PartyType type(String text) {
        return text == null ? null : PartyType.valueOf(text);
    }

    private static Integer id(String text) {
        return text == null ? null : Integer.valueOf(text);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "-", textBlock = """
            Steve              | -          | Steve     | -
            plr:Steve          | PLAYER     | Steve     | -
            '#123'             | -          | -         | 123
            gov:Interior       | GOVERNMENT | Interior  | -
            GOV:Interior       | GOVERNMENT | Interior  | -
            gov:#123           | GOVERNMENT | -         | 123
            bus:Acme           | BUSINESS   | Acme      | -
            bus:#123           | BUSINESS   | -         | 123
            sys:Name           | SYSTEM     | Name      | -
            sys:#123           | SYSTEM     | -         | 123
            grp:mayors         | GROUP      | mayors    | -
            '"Acme Inc."'      | -          | Acme Inc. | -
            'bus:"Acme Inc."'  | BUSINESS   | Acme Inc. | -
            '"Acme"'           | -          | Acme      | -
            '"#12"'            | -          | #12       | -
            '"gov:x"'          | -          | gov:x     | -
            'grp:"a:b"'        | GROUP      | a:b       | -
            'GOV:"Interior"'   | GOVERNMENT | Interior  | -
            plr:#12            | PLAYER     | #12       | -
            gov:a:b            | GOVERNMENT | a:b       | -
            """)
    void parsesAValidName(String typed, String type, String name, String accountId) {
        assertEquals(new PartyName.Parsed.Valid(new PartyName(type(type), name, id(accountId))),
                PartyName.parse(typed));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            x:foo          | party.unknown-prefix  | x
            g:mayors       | party.unknown-prefix  | g
            grp:#1         | party.group-id        | #1
            bus:           | party.empty-name      | bus:
            '""'           | party.empty-name      | '""'
            'bus:""'       | party.empty-name      | 'bus:""'
            '#'            | party.unknown-account | #
            '#abc'         | party.unknown-account | #abc
            bus:#          | party.unknown-account | #
            '"Acme'        | party.unclosed-quote  | '"Acme'
            '"Acme"x'      | party.unclosed-quote  | '"Acme"x'
            'Ac"me'        | party.unclosed-quote  | 'Ac"me'
            """)
    void refusesAnInvalidName(String typed, String messageKey, String text) {
        assertEquals(new PartyName.Parsed.Invalid(messageKey, text), PartyName.parse(typed));
    }

    @Test
    void theMessageKeysAreTheShippedOnes() {
        assertEquals("party.unknown-prefix", MessageKeys.PARTY_UNKNOWN_PREFIX);
        assertEquals("party.group-id", MessageKeys.PARTY_GROUP_ID);
        assertEquals("party.empty-name", MessageKeys.PARTY_EMPTY_NAME);
        assertEquals("party.unclosed-quote", MessageKeys.PARTY_UNCLOSED_QUOTE);
    }

    @Test
    void aSettingWithASpaceIsOneName() {
        assertEquals(new PartyName.Parsed.Valid(new PartyName(PartyType.GOVERNMENT, "Home Office", null)),
                PartyName.fromSetting(PartyType.GOVERNMENT, "Home Office"));
    }

    @Test
    void anUntypedSettingCanBeAnId() {
        assertEquals(new PartyName.Parsed.Valid(new PartyName(null, null, 12)),
                PartyName.fromSetting(null, "#12"));
    }

    @Test
    void aPlayerSettingIsAPlayer() {
        assertEquals(new PartyName.Parsed.Valid(new PartyName(PartyType.PLAYER, "Steve", null)),
                PartyName.fromSetting(PartyType.PLAYER, "Steve"));
    }

    @Test
    void typedQuotesANameWithASpace() {
        assertEquals("bus:\"Acme Inc.\"", PartyType.BUSINESS.typed("Acme Inc."));
        assertEquals("grp:mayors", PartyType.GROUP.typed("mayors"));
    }

    @Test
    void shownIsTheNameOrTheId() {
        assertEquals("Acme", new PartyName(null, "Acme", null).shown());
        assertEquals("#12", new PartyName(PartyType.GOVERNMENT, null, 12).shown());
    }
}
