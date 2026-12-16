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
            MessageKeys.PARTY_GROUP_ID,
            MessageKeys.PARTY_UNCLOSED_QUOTE,
            MessageKeys.PARTY_EMPTY_NAME
    })
    void keyIsShipped(String key) {
        ShippedMessages.assertShipped(MESSAGES, key);
    }

    @Test
    void unknownPrefixListsTheValidOnes() {
        String text = plain(MESSAGES.messageFor(MessageKeys.PARTY_UNKNOWN_PREFIX,
                Placeholder.unparsed("type-prefix", "g")));
        Assertions.assertTrue(text.contains("g:"), text);
        Assertions.assertTrue(text.contains("grp:"), text);
        Assertions.assertTrue(text.contains("gov:"), text);
    }

    @Test
    void literalPlaceholdersShowAsText() {
        String text = plain(MESSAGES.messageFor(MessageKeys.PARTY_GROUP_ID));
        Assertions.assertTrue(text.contains("grp:<name>"), text);
    }
}
