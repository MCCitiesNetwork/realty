package io.github.md5sha256.realty.util;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NewestWinsTest {

    private final NewestWins newest = new NewestWins();
    private final List<String> applied = new ArrayList<>();

    @Test
    void theNewestWorkIsApplied() {
        long ticket = newest.start();

        assertEquals(Optional.of(true), newest.applyIfNewest(ticket, () -> applied.add("only")));
        assertEquals(List.of("only"), applied);
    }

    @Test
    void olderWorkThatFinishesLaterIsDropped() {
        long older = newest.start();
        long newer = newest.start();

        assertEquals(Optional.of(true), newest.applyIfNewest(newer, () -> applied.add("newer")));
        assertEquals(Optional.empty(), newest.applyIfNewest(older, () -> applied.add("older")));
        assertEquals(List.of("newer"), applied);
    }

    @Test
    void olderWorkThatFinishesFirstIsDroppedToo() {
        long older = newest.start();
        newest.start();

        assertEquals(Optional.empty(), newest.applyIfNewest(older, () -> applied.add("older")));
        assertEquals(List.of(), applied);
    }
}
