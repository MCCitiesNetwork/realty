package io.github.md5sha256.realty.command.util;

import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.TreeMap;

/**
 * Why a party name was not accepted, whether it could not be read ({@link PartyName#parse}) or
 * could not be resolved ({@link PartyResolver#resolve}): the message key, what the message shows
 * as {@code <name>}, and the message's other placeholders.
 *
 * @param name         what the message shows as {@code <name>}: the part at fault
 * @param placeholders the message's other placeholders, by the names in {@link PartyPlaceholders}:
 *                     only those it uses
 */
public record PartyRefusal(@NotNull String messageKey, @NotNull String name,
                           @NotNull Map<String, String> placeholders)
        implements PartyName.Parsed, PartyResolver.Resolution {

    public PartyRefusal {
        placeholders = Map.copyOf(placeholders);
    }

    public PartyRefusal(@NotNull String messageKey, @NotNull String name) {
        this(messageKey, name, Map.of());
    }

    /**
     * The refusal for a log line, without the localised sentence, whose chat prefix and styling
     * do not belong there: {@code 'name' (key); placeholder: value}, placeholders in name order.
     */
    public @NotNull String describe() {
        StringBuilder text = new StringBuilder("'").append(name).append("' (").append(messageKey).append(')');
        new TreeMap<>(placeholders).forEach((placeholder, value) ->
                text.append("; ").append(placeholder).append(": ").append(value));
        return text.toString();
    }
}
