package io.github.md5sha256.realty.localisation;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

/** A component's text without styling, for tests that check what a message says. */
public final class PlainText {

    private PlainText() {
    }

    public static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }
}
