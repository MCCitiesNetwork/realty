package io.github.md5sha256.realty.party;

import io.github.md5sha256.realty.api.Party;
import io.github.md5sha256.realty.localisation.MessageKeys;
import io.github.md5sha256.realty.util.Digits;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * A party name as a sender typed it: a name or an account id, with or without a {@link PartyType}.
 *
 * <ul>
 *   <li>{@link Bare}: {@code Steve}, {@code "Acme Inc."}, looked up as every type a command accepts;</li>
 *   <li>{@link Typed}: {@code gov:Interior}, {@code bus:"Acme Inc."}, a name of one type;</li>
 *   <li>{@link Id}: {@code #123}, an account of any type;</li>
 *   <li>{@link TypedId}: {@code gov:#123}, an account that must be of that type.</li>
 * </ul>
 *
 * <p>The text before the first {@code :} is a prefix, unless the argument starts with a quote. Text
 * inside quotes is always a name, never a prefix or an id. No player, firm or account name can
 * contain {@code "}, so there is no escape character. This type is the one reader of that grammar:
 * the command argument parser ({@code PartyNameParser}) asks {@link #argumentLength} where an argument ends.</p>
 */
public sealed interface PartyName extends ParsedPartyName
        permits PartyName.Bare, PartyName.Typed, PartyName.Id, PartyName.TypedId {

    /**
     * Whether two names are the same but for the case of A to Z. Not {@link String#equalsIgnoreCase}, which
     * also takes some other letters for these, such as a dotless i for an i, and so one firm for another.
     */
    static boolean same(@NotNull String first, @NotNull String second) {
        return lowerAscii(first).equals(lowerAscii(second));
    }

    private static @NotNull String lowerAscii(@NotNull String name) {
        StringBuilder lower = new StringBuilder(name);
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if (c >= 'A' && c <= 'Z') {
                lower.setCharAt(i, (char) (c - 'A' + 'a'));
            }
        }
        return lower.toString();
    }

    record Bare(@NotNull String name) implements PartyName {
        @Override
        public @NotNull String shown() {
            return name;
        }

        @Override
        public @NotNull String typed() {
            return quoteIfNeeded(name);
        }
    }

    record Typed(@NotNull PartyType type, @NotNull String name) implements PartyName {
        @Override
        public @NotNull String shown() {
            return name;
        }

        @Override
        public @NotNull String typed() {
            return type.typed(name);
        }
    }

    record Id(int accountId) implements PartyName {
        @Override
        public @NotNull String shown() {
            return "#" + accountId;
        }

        @Override
        public @NotNull String typed() {
            return shown();
        }
    }

    /** @param type an account type: a player or a group is named by its name, not by an id */
    record TypedId(@NotNull PartyType type, int accountId) implements PartyName {

        public TypedId {
            if (!PartyType.ACCOUNTS.contains(type)) {
                throw new IllegalArgumentException(type + " is named by its name, not by an account id");
            }
        }

        @Override
        public @NotNull String shown() {
            return "#" + accountId;
        }

        @Override
        public @NotNull String typed() {
            return type.typedId(accountId);
        }
    }

    /** How the name shows in a refusal: the name, or {@code #<id>}. */
    @NotNull String shown();

    /** What a sender types for this name, which {@link #parse} reads back as it: {@code bus:"Acme Inc."}. */
    @NotNull String typed();

    /**
     * Whether this names {@code party}, for a command that already knows which parties it can act on.
     *
     * @param shown the party's own name, which a name must equal, see {@link #same}
     */
    default boolean fits(@NotNull Party party, @NotNull String shown) {
        PartyType type = switch (party) {
            case Party.Personal _ -> PartyType.PLAYER;
            case Party.Account account -> PartyType.of(account.kind());
            case Party.Group _ -> PartyType.GROUP;
        };
        return switch (this) {
            case Bare bare -> same(bare.name(), shown);
            case Typed typed -> typed.type() == type && same(typed.name(), shown);
            case Id id -> party instanceof Party.Account account && account.accountId() == id.accountId();
            case TypedId id -> id.type() == type && party instanceof Party.Account account
                    && account.accountId() == id.accountId();
        };
    }

    /** Parses what a sender typed. Does no I/O. */
    static @NotNull ParsedPartyName parse(@NotNull String typed) {
        int colon = prefixColon(typed);
        if (colon < 0) {
            return parseBody(null, typed, typed);
        }
        String prefix = typed.substring(0, colon);
        Optional<PartyType> type = PartyType.byPrefix(prefix);
        if (type.isEmpty()) {
            return new PartyRefusal(MessageKeys.PARTY_UNKNOWN_PREFIX, prefix,
                    Map.of(PartyPlaceholders.TYPES, PartyType.prefixes(PartyType.ALL)));
        }
        return parseBody(type.get(), typed.substring(colon + 1), typed);
    }

    /**
     * A party in settings.yml or fees.yml: the type from {@code type:}, and the whole {@code name:}
     * value. A value needs no quotes, even with a space; with no {@code type:}, a prefix in it counts.
     */
    static @NotNull ParsedPartyName fromSetting(@Nullable PartyType type, @NotNull String name) {
        return type == null ? parse(name) : parseBody(type, name, name);
    }

    /**
     * How many characters of {@code remaining} the next argument takes: one word, or a quoted name
     * up to its closing quote, with or without a prefix. A malformed quote is read up to the next
     * space after it, or to the end, so that {@link #parse} refuses it with its own message.
     */
    static int argumentLength(@NotNull String remaining) {
        int wordEnd = nextWhitespace(remaining, 0);
        String word = remaining.substring(0, wordEnd);
        int quote = prefixColon(word) + 1;
        if (quote >= word.length() || word.charAt(quote) != '"') {
            return wordEnd;
        }
        int close = remaining.indexOf('"', quote + 1);
        return close < 0 ? remaining.length() : nextWhitespace(remaining, close + 1);
    }

    /**
     * The argument still being typed at the end of {@code remaining}, which a suggestion completes:
     * empty after a space, and whole when it is an unfinished quoted name.
     */
    static @NotNull String lastArgument(@NotNull String remaining) {
        String rest = remaining;
        int length = argumentLength(rest);
        while (length < rest.length()) {
            rest = rest.substring(length + 1);
            length = argumentLength(rest);
        }
        return rest;
    }

    /**
     * Wraps {@code name} in quotes when it would not read back as that name unquoted: when it has a
     * space, which ends an argument; a {@code :}, which would make what is before it a prefix; or a
     * leading {@code #}, which would make it an id.
     */
    static @NotNull String quoteIfNeeded(@NotNull String name) {
        boolean plain = name.chars().noneMatch(c -> Character.isWhitespace(c) || c == ':') && !name.startsWith("#");
        return plain ? name : "\"" + name + "\"";
    }

    /** Where the colon that ends a prefix is, or -1 when there is no prefix. */
    private static int prefixColon(@NotNull String text) {
        return text.startsWith("\"") ? -1 : text.indexOf(':');
    }

    /**
     * The part after any prefix: a quoted name, an id, or a plain name.
     *
     * @param type  the prefix's type; {@code null} when there is no prefix
     * @param typed the whole text, which an empty name is reported as
     */
    private static @NotNull ParsedPartyName parseBody(@Nullable PartyType type, @NotNull String body,
                                                      @NotNull String typed) {
        if (body.startsWith("\"")) {
            if (body.indexOf('"', 1) != body.length() - 1) {
                return new PartyRefusal(MessageKeys.PARTY_UNCLOSED_QUOTE, body);
            }
            String quoted = body.substring(1, body.length() - 1);
            return quoted.isBlank() ? new PartyRefusal(MessageKeys.PARTY_EMPTY_NAME, typed) : named(type, quoted);
        }
        if (body.indexOf('"') >= 0) {
            return new PartyRefusal(MessageKeys.PARTY_UNCLOSED_QUOTE, body);
        }
        if (body.isBlank()) {
            return new PartyRefusal(MessageKeys.PARTY_EMPTY_NAME, typed);
        }
        if (!body.startsWith("#")) {
            return named(type, body);
        }
        // No player, group, firm or account name can contain #, so # always means an id.
        if (type != null && !PartyType.ACCOUNTS.contains(type)) {
            return new PartyRefusal(MessageKeys.PARTY_NAME_NOT_ID, body);
        }
        OptionalInt id = Digits.parse(body.substring(1));
        if (id.isEmpty()) {
            return new PartyRefusal(MessageKeys.PARTY_INVALID_ID, body);
        }
        return type == null ? new Id(id.getAsInt()) : new TypedId(type, id.getAsInt());
    }

    private static @NotNull PartyName named(@Nullable PartyType type, @NotNull String name) {
        return type == null ? new Bare(name) : new Typed(type, name);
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
