package com.wf.wflib.world.alloc;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

class SpacedDartsTest {

    private static List<int[]> place(long base, int count, double spacing) {
        return SpacedDarts.place(base, -100, -100, 200, 200, count, spacing, 100_000, c -> c * 16 + 8.0,
                (cx, cz, x, z) -> x > 0);
    }

    @Test
    void exactCountAcceptedAndSpaced() {
        for (long seed : new long[] {1L, 2L, 3L}) {
            var cells = place(seed, 4, 800);
            assertEquals(4, cells.size());
            for (int i = 0; i < cells.size(); i++) {
                assertTrue(cells.get(i)[0] >= 0);
                for (int j = 0; j < i; j++) {
                    assertTrue(Math.hypot(cells.get(i)[0] - cells.get(j)[0], cells.get(i)[1] - cells.get(j)[1]) * 16
                            >= 800);
                }
            }
        }
    }

    @Test
    void deterministic() {
        assertArrayEquals(place(7L, 5, 100).toArray(int[][]::new), place(7L, 5, 100).toArray(int[][]::new));
    }

    @Test
    void shortWhenNothingFits() {
        assertEquals(1, place(1L, 3, 1.0e6).size());
    }

    private static int[] perQuarter(int count, SpacedDarts.Accept accept) {
        int[] held = new int[4];
        for (int[] c : SpacedDarts.place(5L, -100, -100, 200, 200, count, 1.0, 20_000, c -> c * 16 + 8.0, accept, 4,
                SpacedDartsTest::quarter)) {
            held[quarter(c[0] * 16 + 8.0, c[1] * 16 + 8.0)]++;
        }
        return held;
    }

    private static int quarter(double x, double z) {
        return (x > 0 ? 1 : 0) + (z > 0 ? 2 : 0);
    }

    @Test
    void regionsShareEvenly() {
        assertArrayEquals(new int[] {2, 2, 2, 2}, perQuarter(8, (cx, cz, x, z) -> true));
        int[] six = perQuarter(6, (cx, cz, x, z) -> true);
        assertTrue(Arrays.stream(six).allMatch(n -> n == 1 || n == 2), Arrays.toString(six));
    }

    @Test
    void barrenRegionPassesItsShareOn() {
        assertArrayEquals(new int[] {0, 2, 2, 2}, perQuarter(6, (cx, cz, x, z) -> quarter(x, z) != 0));
    }
}
