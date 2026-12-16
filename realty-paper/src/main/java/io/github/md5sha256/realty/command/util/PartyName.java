package io.github.md5sha256.realty.command.util;

import io.github.md5sha256.realty.localisation.MessageKeys;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * A party name as a sender typed it: an optional {@link PartyType}, then either a name or an account
 * id. Exactly one of {@code name} and {@code accountId} is set, and an id is given only with no type
 * or an account type.
 *
 * <ul>
 *   <li>{@code Steve}, {@code "Acme Inc."}: a bare name, looked up as every type a command accepts;</li>
 *   <li>{@code gov:Interior}, {@code bus:"Acme Inc."}: a name of one type;</li>
 *   <li>{@code #123}, {@code gov:#123}: an account id, its type checked when a prefix is given.</li>
 * </ul>
 *
 * <p>The text before the first {@code :} is a prefix, unless the argument starts with a quote. Text
 * inside quotes is always a name, never a prefix or an id. No player, firm or account name can
 * contain {@code "}, so there is no escape character. This class is the one reader of that grammar:
 * {@link PartyNameParser} asks {@link #argumentLength} where an argument ends.</p>
 */
public record PartyName(@Nullable PartyType type, @Nullable String name, @Nullable Integer accountId) {

    public PartyName {
        if ((name == null) == (accountId == null)) {
            throw new IllegalArgumentException("A party name has exactly one of a name and an account id");
        }
        if (accountId != null && type != null && type.accountKind() == null) {
            throw new IllegalArgumentException(type + " is named by its name, not by an account id");
        }
    }

    public sealed interface Parsed {
        record Valid(@NotNull PartyName name) implements Parsed {}

        /**
         * @param text         what the message shows as {@code <name>}: the part at fault
         * @param placeholders the message's other placeholders, by the names in {@link PartyPlaceholders}
         */
        record Invalid(@NotNull String messageKey, @NotNull String text,
                       @NotNull Map<String, String> placeholders) implements Parsed {

            public Invalid {
                placeholders = Map.copyOf(placeholders);
            }

            public Invalid(@NotNull String messageKey, @NotNull String text) {
                this(messageKey, text, Map.of());
            }
        }
    }

    /** Parses what a sender typed. Does no I/O. */
    public static @NotNull Parsed parse(@NotNull String typed) {
        int colon = prefixColon(typed);
        if (colon < 0) {
            return parseBody(null, typed, typed);
        }
        String prefix = typed.substring(0, colon);
        PartyType type = PartyType.byPrefix(prefix);
        if (type == null) {
            return new Parsed.Invalid(MessageKeys.PARTY_UNKNOWN_PREFIX, prefix,
                    Map.of(PartyPlaceholders.TYPES, PartyType.prefixes(PartyType.ALL)));
        }
        return parseBody(type, typed.substring(colon + 1), typed);
    }

    /**
     * A party in settings.yml or fees.yml: the type from {@code type:}, and the whole {@code name:}
     * value. A value needs no quotes, even with a space; with no {@code type:}, a prefix in it counts.
     */
    public static @NotNull Parsed fromSetting(@Nullable PartyType type, @NotNull String name) {
        return type == null ? parse(name) : parseBody(type, name, name);
    }

    /**
     * How many characters of {@code remaining} the next argument takes: one word, or a quoted name
     * up to its closing quote, with or without a prefix. A malformed quote is read up to the next
     * space after it, or to the end, so that {@link #parse} refuses it with its own message.
     */
    public static int argumentLength(@NotNull String remaining) {
        int wordEnd = nextWhitespace(remaining, 0);
        String word = remaining.substring(0, wordEnd);
        int quote = prefixColon(word) + 1;
        if (quote >= word.length() || word.charAt(quote) != '"') {
            return wordEnd;
        }
        int close = remaining.indexOf('"', quote + 1);
        return close < 0 ? remaining.length() : nextWhitespace(remaining, close + 1);
    }

    /** How the name shows in a refusal: the name, or {@code #<id>}. */
    public @NotNull String shown() {
        return name != null ? name : "#" + accountId;
    }

    /** Wraps {@code name} in quotes when it has a space, so that it can be typed as one argument. */
    public static @NotNull String quoteIfNeeded(@NotNull String name) {
        return name.contains(" ") ? "\"" + name + "\"" : name;
    }

    /** Where the colon that ends a prefix is, or -1 when there is no prefix. */
    private static int prefixColon(@NotNull String text) {
        return text.startsWith("\"") ? -1 : text.indexOf(':');
    }

    /**
     * The part after any prefix: a quoted name, an id, or a plain name.
     *
     * @param typed the whole text, which an empty name is reported as
     */
    private static @NotNull Parsed parseBody(@Nullable PartyType type, @NotNull String body, @NotNull String typed) {
        if (body.startsWith("\"")) {
            if (body.indexOf('"', 1) != body.length() - 1) {
                return new Parsed.Invalid(MessageKeys.PARTY_UNCLOSED_QUOTE, body);
            }
            String quoted = body.substring(1, body.length() - 1);
            return quoted.isBlank()
                    ? new Parsed.Invalid(MessageKeys.PARTY_EMPTY_NAME, typed)
                    : new Parsed.Valid(new PartyName(type, quoted, null));
        }
        if (body.indexOf('"') >= 0) {
            return new Parsed.Invalid(MessageKeys.PARTY_UNCLOSED_QUOTE, body);
        }
        if (body.isBlank()) {
            return new Parsed.Invalid(MessageKeys.PARTY_EMPTY_NAME, typed);
        }
        if (!body.startsWith("#")) {
            return new Parsed.Valid(new PartyName(type, body, null));
        }
        // No player, group, firm or account name can contain #, so # always means an id.
        if (type != null && type.accountKind() == null) {
            return new Parsed.Invalid(MessageKeys.PARTY_NAME_NOT_ID, body);
        }
        Integer id = parseId(body.substring(1));
        return id == null
                ? new Parsed.Invalid(MessageKeys.PARTY_INVALID_ID, body)
                : new Parsed.Valid(new PartyName(type, null, id));
    }

    /** Digits only, so that {@code #+5} and {@code #-5} are not ids. */
    private static @Nullable Integer parseId(@NotNull String digits) {
        if (digits.isEmpty() || !digits.chars().allMatch(c -> c >= '0' && c <= '9')) {
            return null;
        }
        try {
            return Integer.parseInt(digits);
        } catch (NumberFormatException tooLarge) {
            return null;
        }
    }

    private static int nextWhitespace(@NotNull String text, int from) {
        for (int i = from; i < text.length(); i++) {
            if (Character.isWhitespace(text.charAt(i))) {
                return i;
            }
        }
        return text.length();
    }
}
