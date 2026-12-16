package io.github.md5sha256.realty.command.util;

import io.github.md5sha256.realty.localisation.MessageKeys;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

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
            grp:#1         | party.name-not-id     | #1
            plr:#12        | party.name-not-id     | #12
            '#+5'          | party.invalid-id      | #+5
            '#-5'          | party.invalid-id      | #-5
            '#99999999999' | party.invalid-id      | #99999999999
            'x"y:"a b"'    | party.unknown-prefix  | 'x"y'
            bus:           | party.empty-name      | bus:
            '""'           | party.empty-name      | '""'
            'bus:""'       | party.empty-name      | 'bus:""'
            '#'            | party.invalid-id      | #
            '#abc'         | party.invalid-id      | #abc
            bus:#          | party.invalid-id      | #
            '"Acme'        | party.unclosed-quote  | '"Acme'
            '"Acme"x'      | party.unclosed-quote  | '"Acme"x'
            'Ac"me'        | party.unclosed-quote  | 'Ac"me'
            """)
    void refusesAnInvalidName(String typed, String messageKey, String text) {
        PartyName.Parsed.Invalid invalid = (PartyName.Parsed.Invalid) PartyName.parse(typed);
        assertEquals(messageKey, invalid.messageKey());
        assertEquals(text, invalid.text());
    }

    @Test
    void anUnknownPrefix_listsTheValidOnes() {
        assertEquals(new PartyName.Parsed.Invalid(MessageKeys.PARTY_UNKNOWN_PREFIX, "x",
                        Map.of(PartyPlaceholders.TYPES, "plr:, gov:, bus:, sys:, grp:")),
                PartyName.parse("x:foo"));
    }

    @Test
    void otherRefusals_haveNoOtherPlaceholder() {
        assertEquals(new PartyName.Parsed.Invalid(MessageKeys.PARTY_INVALID_ID, "#abc"), PartyName.parse("#abc"));
    }

    @Test
    void theMessageKeysAreTheShippedOnes() {
        assertEquals("party.unknown-prefix", MessageKeys.PARTY_UNKNOWN_PREFIX);
        assertEquals("party.name-not-id", MessageKeys.PARTY_NAME_NOT_ID);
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
    void anUntypedSettingKeepsItsPrefixWithOrWithoutASpace() {
        assertEquals(new PartyName.Parsed.Valid(new PartyName(PartyType.GOVERNMENT, "Interior", null)),
                PartyName.fromSetting(null, "gov:Interior"));
        assertEquals(new PartyName.Parsed.Valid(new PartyName(PartyType.GOVERNMENT, "Interior Dept", null)),
                PartyName.fromSetting(null, "gov:Interior Dept"));
        assertEquals(new PartyName.Parsed.Valid(new PartyName(null, "Acme Inc.", null)),
                PartyName.fromSetting(null, "Acme Inc."));
    }

    @Test
    void aTypedSettingIsTheWholeName() {
        assertEquals(new PartyName.Parsed.Valid(new PartyName(PartyType.GOVERNMENT, "a:b", null)),
                PartyName.fromSetting(PartyType.GOVERNMENT, "a:b"));
    }

    @Test
    void exactlyOneOfNameAndIdIsSet() {
        assertThrows(IllegalArgumentException.class, () -> new PartyName(null, null, null));
        assertThrows(IllegalArgumentException.class, () -> new PartyName(null, "Acme", 1));
    }

    @Test
    void onlyAnAccountTypeTakesAnId() {
        assertThrows(IllegalArgumentException.class, () -> new PartyName(PartyType.GROUP, null, 1));
        assertThrows(IllegalArgumentException.class, () -> new PartyName(PartyType.PLAYER, null, 1));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            `"Acme Inc." plot1`       | 11
            `bus:"Acme Inc." plot1`   | 15
            `Acme plot1`              | 4
            `"Acme Inc.`              | 10
            `"Acme"x plot1`           | 7
            `x"y:"a b" plot1`         | 9
            `Acme`                    | 4
            """)
    void argumentLength(String remaining, int length) {
        assertEquals(length, PartyName.argumentLength(remaining));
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
