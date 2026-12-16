package io.github.md5sha256.realty.command.util;

import io.github.md5sha256.realty.localisation.MessageKeys;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A party name as a sender typed it: an optional {@link PartyType}, then either a name or an account
 * id. Exactly one of {@code name} and {@code accountId} is set.
 *
 * <ul>
 *   <li>{@code Steve}, {@code "Acme Inc."}: a bare name, looked up as every type a command accepts;</li>
 *   <li>{@code gov:Interior}, {@code bus:"Acme Inc."}: a name of one type;</li>
 *   <li>{@code #123}, {@code gov:#123}: an account id, its type checked when a prefix is given.</li>
 * </ul>
 *
 * <p>Text inside quotes is always a name, never a prefix or an id. No player, firm or account name
 * can contain {@code "}, so there is no escape character.</p>
 */
public record PartyName(@Nullable PartyType type, @Nullable String name, @Nullable Integer accountId) {

    public sealed interface Parsed {
        record Valid(@NotNull PartyName name) implements Parsed {}

        /** @param text what the message shows as the name or prefix at fault */
        record Invalid(@NotNull String messageKey, @NotNull String text) implements Parsed {}
    }

    /** Parses what a sender typed. Does no I/O. */
    public static @NotNull Parsed parse(@NotNull String typed) {
        PartyType type = null;
        String rest = typed;
        int colon = typed.indexOf(':');
        if (!typed.startsWith("\"") && colon >= 0) {
            String prefix = typed.substring(0, colon);
            type = PartyType.byPrefix(prefix);
            if (type == null) {
                return new Parsed.Invalid(MessageKeys.PARTY_UNKNOWN_PREFIX, prefix);
            }
            rest = typed.substring(colon + 1);
        }
        if (rest.startsWith("\"")) {
            if (rest.length() < 2 || !rest.endsWith("\"") || rest.indexOf('"', 1) != rest.length() - 1) {
                return new Parsed.Invalid(MessageKeys.PARTY_UNCLOSED_QUOTE, rest);
            }
            String quoted = rest.substring(1, rest.length() - 1);
            if (quoted.isBlank()) {
                return new Parsed.Invalid(MessageKeys.PARTY_EMPTY_NAME, typed);
            }
            return new Parsed.Valid(new PartyName(type, quoted, null));
        }
        if (rest.indexOf('"') >= 0) {
            return new Parsed.Invalid(MessageKeys.PARTY_UNCLOSED_QUOTE, rest);
        }
        if (rest.isEmpty()) {
            return new Parsed.Invalid(MessageKeys.PARTY_EMPTY_NAME, typed);
        }
        // No player name can contain #, so plr:#12 is a name that the player lookup will not find.
        if (rest.startsWith("#") && type != PartyType.PLAYER) {
            Integer id = parseId(rest.substring(1));
            if (id == null) {
                return new Parsed.Invalid(MessageKeys.PARTY_UNKNOWN_ACCOUNT, rest);
            }
            if (type == PartyType.GROUP) {
                return new Parsed.Invalid(MessageKeys.PARTY_GROUP_ID, rest);
            }
            return new Parsed.Valid(new PartyName(type, null, id));
        }
        return new Parsed.Valid(new PartyName(type, rest, null));
    }

    /**
     * A party in settings.yml: the type from {@code type:}, and the whole {@code name:} value, which
     * needs no quotes there even when it has a space.
     */
    public static @NotNull Parsed fromSetting(@Nullable PartyType type, @NotNull String name) {
        String quoted = quoteIfNeeded(name);
        return parse(type != null ? type.prefix() + ":" + quoted : quoted);
    }

    /** How the name shows in a refusal: the name, or {@code #<id>}. */
    public @NotNull String shown() {
        return name != null ? name : "#" + accountId;
    }

    /** Wraps {@code name} in quotes when it has a space, so that it can be typed as one argument. */
    public static @NotNull String quoteIfNeeded(@NotNull String name) {
        return name.contains(" ") ? "\"" + name + "\"" : name;
    }

    private static @Nullable Integer parseId(@NotNull String digits) {
        if (digits.isEmpty()) {
            return null;
        }
        try {
            return Integer.parseInt(digits);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
