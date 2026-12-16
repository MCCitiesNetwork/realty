package io.github.md5sha256.realty.command;

import io.github.md5sha256.realty.localisation.MessageContainer;
import io.github.md5sha256.realty.localisation.MessageKeys;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PartyNameMessagesTest {

    private static final MessageContainer MESSAGES = ShippedMessages.load();

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            MessageKeys.PARTY_UNKNOWN_PREFIX,
            MessageKeys.PARTY_NAME_NOT_ID,
            MessageKeys.PARTY_UNCLOSED_QUOTE,
            MessageKeys.PARTY_EMPTY_NAME,
            MessageKeys.PARTY_PERSONAL_ACCOUNT_ID,
            MessageKeys.PARTY_AMBIGUOUS_NAME,
            MessageKeys.PARTY_NOT_FOUND,
            MessageKeys.PARTY_INVALID_ID,
            MessageKeys.PARTY_UNKNOWN_ID,
            MessageKeys.PARTY_NOT_ACCEPTED,
            MessageKeys.PARTY_CONSOLE_NEEDS_ID,
            MessageKeys.PARTY_PLAYER_NOT_FOUND
    })
    void keyIsShipped(String key) {
        ShippedMessages.assertShipped(MESSAGES, key);
    }

    @Test
    void unknownPrefixListsTheValidOnes() {
        String text = plain(MESSAGES.messageFor(MessageKeys.PARTY_UNKNOWN_PREFIX,
                Placeholder.unparsed("name", "g"),
                Placeholder.unparsed("types", "plr:, gov:, bus:, sys:, grp:")));
        Assertions.assertTrue(text.contains("g:"), text);
        Assertions.assertTrue(text.contains("grp:"), text);
        Assertions.assertTrue(text.contains("gov:"), text);
    }

    @Test
    void literalPlaceholdersShowAsText() {
        String text = plain(MESSAGES.messageFor(MessageKeys.PARTY_NAME_NOT_ID,
                Placeholder.unparsed("name", "#1")));
        Assertions.assertTrue(text.contains("#1"), text);
        Assertions.assertTrue(text.contains("grp:<name>"), text);
    }

    @Test
    void ambiguousNameListsTheChoices() {
        String text = plain(MESSAGES.messageFor(MessageKeys.PARTY_AMBIGUOUS_NAME,
                Placeholder.unparsed("name", "Acme"),
                Placeholder.unparsed("choices", "plr:Acme, bus:Acme")));
        Assertions.assertTrue(text.contains("plr:Acme, bus:Acme"), text);
    }

    @Test
    void notAcceptedListsTheTypes() {
        String text = plain(MESSAGES.messageFor(MessageKeys.PARTY_NOT_ACCEPTED,
                Placeholder.unparsed("name", "Steve"),
                Placeholder.unparsed("types", "gov:, bus:, sys:")));
        Assertions.assertTrue(text.contains("Steve"), text);
        Assertions.assertTrue(text.contains("gov:, bus:, sys:"), text);
    }

    @Test
    void consoleNeedsIdShowsTheType() {
        String text = plain(MESSAGES.messageFor(MessageKeys.PARTY_CONSOLE_NEEDS_ID,
                Placeholder.unparsed("name", "Mint"),
                Placeholder.unparsed("type", "system")));
        Assertions.assertTrue(text.contains("system"), text);
        Assertions.assertTrue(text.contains("#<id>"), text);
    }

    /** Every refusal's message, filled as the resolver fills it, leaves no tag unfilled. */
    @ParameterizedTest
    @ValueSource(strings = {
            MessageKeys.PARTY_UNKNOWN_ACCOUNT,
            MessageKeys.PARTY_ACCOUNT_AMBIGUOUS,
            MessageKeys.PARTY_TYPE_MISMATCH,
            MessageKeys.PARTY_CONSOLE_NEEDS_ID
    })
    void typedRefusalsHaveNoUnfilledTag(String key) {
        String text = plain(MESSAGES.messageFor(key,
                Placeholder.unparsed("name", "Acme"),
                Placeholder.unparsed("type", "business")));
        Assertions.assertFalse(text.contains("<type>") || text.contains("<name>"), text);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            MessageKeys.PARTY_UNKNOWN_ID,
            MessageKeys.PARTY_INVALID_ID,
            MessageKeys.PARTY_PERSONAL_ACCOUNT_ID,
            MessageKeys.PARTY_NAME_NOT_ID,
            MessageKeys.PARTY_NOT_FOUND,
            MessageKeys.PARTY_PLAYER_NOT_FOUND
    })
    void nameOnlyRefusalsHaveNoUnfilledTag(String key) {
        String text = plain(MESSAGES.messageFor(key, Placeholder.unparsed("name", "#5")));
        // Some show <name> as text, to say what to write; none needs another placeholder.
        Assertions.assertFalse(text.contains("<type>") || text.contains("<choices>"), text);
    }
}
