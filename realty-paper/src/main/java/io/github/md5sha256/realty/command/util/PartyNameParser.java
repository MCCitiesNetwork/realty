package io.github.md5sha256.realty.command.util;

import com.mojang.brigadier.arguments.StringArgumentType;
import io.leangen.geantyref.TypeToken;
import org.incendo.cloud.brigadier.CloudBrigadierManager;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.context.CommandInput;
import org.incendo.cloud.parser.ArgumentParseResult;
import org.incendo.cloud.parser.ArgumentParser;
import org.incendo.cloud.parser.ParserDescriptor;
import org.jetbrains.annotations.NotNull;

/**
 * The name a command is given for a party as an argument of its own, such as the landlord in
 * {@code /realty set landlord <name> [region]}, which {@link PartyResolver} resolves in the handler.
 *
 * <p>The parser has a class of its own so that Brigadier can be told about it. A player's command is
 * parsed by Brigadier before Cloud sees it, and Cloud registers a single-word string as Brigadier's
 * {@code word()}, which stops at {@code #} and refuses the command. {@link #registerBrigadierMappings}
 * registers a party name as a greedy string instead, as Cloud does for flags: Brigadier then accepts
 * whatever follows, and Cloud still reads one argument and parses the rest itself.</p>
 *
 * <p>An argument is one word, or a quoted name with spaces such as {@code "Acme Inc."} or
 * {@code bus:"Acme Inc."}. It is returned as typed, quotes included; {@link PartyName#parse} reads
 * it.</p>
 */
public final class PartyNameParser<C> implements ArgumentParser<C, String> {

    private PartyNameParser() {}

    public static <C> @NotNull ParserDescriptor<C, String> partyName() {
        return ParserDescriptor.of(new PartyNameParser<>(), String.class);
    }

    @Override
    public @NotNull ArgumentParseResult<String> parse(@NotNull CommandContext<C> ctx, @NotNull CommandInput input) {
        String remaining = input.remainingInput();
        int quote = quoteStart(remaining);
        if (quote < 0) {
            return ArgumentParseResult.success(input.readString());
        }
        int close = remaining.indexOf('"', quote + 1);
        int end;
        if (close >= 0 && (close + 1 == remaining.length() || Character.isWhitespace(remaining.charAt(close + 1)))) {
            end = close + 1;
        } else {
            // An unclosed quote, or text straight after the closing quote: read to the next space
            // after the quote and let PartyName refuse it, with a message from messages.yml.
            int from = close >= 0 ? close + 1 : quote + 1;
            end = close >= 0 ? nextWhitespace(remaining, from) : remaining.length();
        }
        return ArgumentParseResult.success(input.read(end));
    }

    /**
     * Where a quoted name starts: 0 for {@code "Acme Inc."}, after the colon for
     * {@code bus:"Acme Inc."}, or -1 when the argument is not quoted.
     */
    private static int quoteStart(@NotNull String remaining) {
        if (remaining.startsWith("\"")) {
            return 0;
        }
        int wordEnd = nextWhitespace(remaining, 0);
        int colon = remaining.indexOf(':');
        if (colon >= 0 && colon + 1 < wordEnd && remaining.charAt(colon + 1) == '"') {
            return colon + 1;
        }
        return -1;
    }

    private static int nextWhitespace(@NotNull String text, int from) {
        for (int i = from; i < text.length(); i++) {
            if (Character.isWhitespace(text.charAt(i))) {
                return i;
            }
        }
        return text.length();
    }

    /**
     * Registers a party name, and a {@link RegionOrFlagParser} around one, as a greedy string.
     * Every other {@link RegionOrFlagParser} stays the single word it would be without a mapping.
     */
    public static <C> void registerBrigadierMappings(@NotNull CloudBrigadierManager<C, ?> brigadier) {
        brigadier.registerMapping(new TypeToken<PartyNameParser<C>>() {},
                builder -> builder.cloudSuggestions().toConstant(StringArgumentType.greedyString()));
        brigadier.registerMapping(new TypeToken<RegionOrFlagParser<C, ?>>() {},
                builder -> builder.cloudSuggestions().to(parser -> parser.delegate() instanceof PartyNameParser
                        ? StringArgumentType.greedyString()
                        : StringArgumentType.word()));
    }
}
