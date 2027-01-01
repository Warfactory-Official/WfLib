package com.wf.wflib.orbital.spacemap;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ConsoleLineTest {
    private static final List<String> SATS = List.of("KH-1", "ROD-2");

    @Test
    void aNameOrNumberInFrontPicksTheSatellite() {
        ConsoleLine.Order order = ConsoleLine.parse("  rod-2 FIRE 10 -20 ", SATS);
        assertEquals(1, order.index());
        assertEquals("fire", order.verb());
        assertArrayEquals(new String[]{"10", "-20"}, order.args());
        assertEquals(0, ConsoleLine.parse("#1 status", SATS).index());
    }

    @Test
    void withoutOneTheWholeLineIsForTheSelected() {
        ConsoleLine.Order order = ConsoleLine.parse("park 5 6", SATS);
        assertEquals(-1, order.index());
        assertEquals("park", order.verb());
        assertArrayEquals(new String[]{"5", "6"}, order.args());
        assertEquals("pos", ConsoleLine.parse("pos", SATS).verb());
        assertNull(ConsoleLine.parse("   ", SATS));
    }
}
