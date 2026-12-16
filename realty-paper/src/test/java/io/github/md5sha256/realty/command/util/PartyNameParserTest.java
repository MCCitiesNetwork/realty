package io.github.md5sha256.realty.command.util;

import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.context.CommandInput;
import org.incendo.cloud.parser.ArgumentParseResult;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

/** Where a party name argument ends; see {@link PartyNameParser}. */
class PartyNameParserTest {

    @SuppressWarnings("unchecked")
    private static ArgumentParseResult<String> parse(CommandInput input) {
        return PartyNameParser.<Object>partyName().parser().parse(mock(CommandContext.class), input);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            `"Acme Inc." plot1`       | `"Acme Inc."`       | ` plot1`
            `bus:"Acme Inc." plot1`   | `bus:"Acme Inc."`   | ` plot1`
            `Acme plot1`              | `Acme`              | ` plot1`
            `#105545 --business`      | `#105545`           | ` --business`
            `"Acme Inc.`              | `"Acme Inc.`        | ``
            `"Acme"x plot1`           | `"Acme"x`           | ` plot1`
            `"Acme Inc." --page 2`    | `"Acme Inc."`       | ` --page 2`
            """)
    void readsOneArgument(String typed, String expected, String remaining) {
        CommandInput input = CommandInput.of(typed);
        assertEquals(expected, parse(input).parsedValue().orElseThrow());
        assertEquals(remaining == null ? "" : remaining, input.remainingInput());
    }
}
