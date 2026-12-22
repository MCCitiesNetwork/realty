package io.github.md5sha256.realty.party;

import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.localisation.MessageKeys;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Map;

class PartyNameTest {

    /** The name a row describes: a prefix, or {@code -} for none, then a name or an id. */
    private static PartyName expected(String prefix, String name, String accountId) {
        PartyType type = prefix == null ? null : PartyType.byPrefix(prefix).orElseThrow();
        if (accountId == null) {
            return type == null ? new PartyName.Bare(name) : new PartyName.Typed(type, name);
        }
        int id = Integer.parseInt(accountId);
        return type == null ? new PartyName.Id(id) : new PartyName.TypedId(type, id);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "-", textBlock = """
            Steve              | -          | Steve     | -
            plr:Steve          | plr        | Steve     | -
            '#123'             | -          | -         | 123
            gov:Interior       | gov        | Interior  | -
            GOV:Interior       | gov        | Interior  | -
            gov:#123           | gov        | -         | 123
            bus:Acme           | bus        | Acme      | -
            bus:#123           | bus        | -         | 123
            sys:Name           | sys        | Name      | -
            sys:#123           | sys        | -         | 123
            grp:mayors         | grp        | mayors    | -
            '"Acme Inc."'      | -          | Acme Inc. | -
            'bus:"Acme Inc."'  | bus        | Acme Inc. | -
            '"Acme"'           | -          | Acme      | -
            '"#12"'            | -          | #12       | -
            '"gov:x"'          | -          | gov:x     | -
            'grp:"a:b"'        | grp        | a:b       | -
            'GOV:"Interior"'   | gov        | Interior  | -
            gov:a:b            | gov        | a:b       | -
            """)
    void parsesAValidName(String typed, String prefix, String name, String accountId) {
        Assertions.assertEquals(expected(prefix, name, accountId), PartyName.parse(typed));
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
        PartyRefusal invalid = (PartyRefusal) PartyName.parse(typed);
        Assertions.assertEquals(messageKey, invalid.messageKey());
        Assertions.assertEquals(text, invalid.name());
    }

    @Test
    void anUnknownPrefix_listsTheValidOnes() {
        Assertions.assertEquals(new PartyRefusal(MessageKeys.PARTY_UNKNOWN_PREFIX, "x",
                        Map.of(PartyPlaceholders.TYPES, "plr:, gov:, bus:, sys:, grp:")),
                PartyName.parse("x:foo"));
    }

    @Test
    void otherRefusals_haveNoOtherPlaceholder() {
        Assertions.assertEquals(new PartyRefusal(MessageKeys.PARTY_INVALID_ID, "#abc"), PartyName.parse("#abc"));
    }

    @Test
    void theMessageKeysAreTheShippedOnes() {
        Assertions.assertEquals("party.unknown-prefix", MessageKeys.PARTY_UNKNOWN_PREFIX);
        Assertions.assertEquals("party.name-not-id", MessageKeys.PARTY_NAME_NOT_ID);
        Assertions.assertEquals("party.empty-name", MessageKeys.PARTY_EMPTY_NAME);
        Assertions.assertEquals("party.unclosed-quote", MessageKeys.PARTY_UNCLOSED_QUOTE);
    }

    @Test
    void aSettingWithASpaceIsOneName() {
        Assertions.assertEquals(new PartyName.Typed(PartyType.GOVERNMENT, "Home Office"),
                PartyName.fromSetting(PartyType.GOVERNMENT, "Home Office"));
    }

    @Test
    void anUntypedSettingCanBeAnId() {
        Assertions.assertEquals(new PartyName.Id(12),
                PartyName.fromSetting(null, "#12"));
    }

    @Test
    void anUntypedSettingKeepsItsPrefixWithOrWithoutASpace() {
        Assertions.assertEquals(new PartyName.Typed(PartyType.GOVERNMENT, "Interior"),
                PartyName.fromSetting(null, "gov:Interior"));
        Assertions.assertEquals(new PartyName.Typed(PartyType.GOVERNMENT, "Interior Dept"),
                PartyName.fromSetting(null, "gov:Interior Dept"));
        Assertions.assertEquals(new PartyName.Bare("Acme Inc."),
                PartyName.fromSetting(null, "Acme Inc."));
    }

    @Test
    void aTypedSettingIsTheWholeName() {
        Assertions.assertEquals(new PartyName.Typed(PartyType.GOVERNMENT, "a:b"),
                PartyName.fromSetting(PartyType.GOVERNMENT, "a:b"));
    }

    @Test
    void onlyAnAccountTypeTakesAnId() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> new PartyName.TypedId(PartyType.GROUP, 1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new PartyName.TypedId(PartyType.PLAYER, 1));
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
        Assertions.assertEquals(length, PartyName.argumentLength(remaining));
    }

    @ParameterizedTest
    @CsvSource(quoteCharacter = '\'', value = {
            "'', ''", "Ste, Ste", "'Steve ', ''", "'--landlord Ste', Ste",
            "'\"Acme I', '\"Acme I'", "'--landlord bus:\"Acme I', 'bus:\"Acme I'", "'\"Acme Inc.\" plot', plot"})
    void lastArgument(String remaining, String last) {
        Assertions.assertEquals(last, PartyName.lastArgument(remaining));
    }

    @Test
    void aPlayerSettingIsAPlayer() {
        Assertions.assertEquals(new PartyName.Typed(PartyType.PLAYER, "Steve"),
                PartyName.fromSetting(PartyType.PLAYER, "Steve"));
    }

    @Test
    void typedQuotesANameWithASpace() {
        Assertions.assertEquals("bus:\"Acme Inc.\"", PartyType.BUSINESS.typed("Acme Inc."));
        Assertions.assertEquals("grp:mayors", PartyType.GROUP.typed("mayors"));
    }

    @Test
    void shownIsTheNameOrTheId() {
        Assertions.assertEquals("Acme", new PartyName.Bare("Acme").shown());
        Assertions.assertEquals("#12", new PartyName.TypedId(PartyType.GOVERNMENT, 12).shown());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            `Steve`
            `"Acme Inc."`
            `gov:Interior`
            `bus:"Acme Inc."`
            `#12`
            `sys:#12`
            `grp:"a:b"`
            `"a:b"`
            `"#12"`
            `grp:"#12"`
            """)
    void typed_readsBackAsTheSameName(String typed) {
        PartyName name = (PartyName) PartyName.parse(typed);
        Assertions.assertEquals(typed, name.typed());
        Assertions.assertEquals(name, PartyName.parse(name.typed()));
    }

    /** A dotless i equals an i to {@code equalsIgnoreCase}, and is another firm's name. */
    @Test
    void aNameFits_whateverTheCaseOfItsLetters_butNotALookalike() {
        Party firm = Party.account(7, AccountKind.BUSINESS);

        Assertions.assertTrue(new PartyName.Typed(PartyType.BUSINESS, "MINT").fits(firm, "Mint"));
        Assertions.assertFalse(new PartyName.Typed(PartyType.BUSINESS, "Mint").fits(firm, "M\u0131nt"));
        Assertions.assertFalse(new PartyName.Bare("Mint").fits(firm, "M\u0131nt"));
    }
}
