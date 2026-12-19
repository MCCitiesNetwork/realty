package io.github.md5sha256.realty.command.util;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DurationCompletionTest {
    @Test
    void onlySuggestParsedUnitsInsideTheConfiguredRange() {
        var minimum = Duration.ofHours(1);
        var maximum = Duration.ofDays(1);
        var values = DurationParser.units("2", minimum, maximum);
        assertTrue(values.contains("2h"));
        assertFalse(values.contains("2d"));
        assertFalse(values.contains("2s"));
        assertTrue(DurationParser.units("", minimum, maximum).isEmpty());
        assertTrue(DurationParser.units("-2", minimum, maximum).isEmpty());
    }
}
