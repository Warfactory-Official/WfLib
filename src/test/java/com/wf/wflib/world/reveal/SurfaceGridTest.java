package com.wf.wflib.world.reveal;

import org.junit.jupiter.api.Test;

import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.IntBinaryOperator;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SurfaceGridTest {

    static final int W = 128, D = 96, STEP = 8, SHORE = 62;

    final AtomicInteger asked = new AtomicInteger();

    SurfaceGrid grid(IntBinaryOperator height, IntBinaryOperator biome, int threads, BooleanSupplier cancelled) {
        return new SurfaceGrid(W, D, SHORE, new SurfaceGrid.Ground() {
            @Override
            public boolean wanted(int i, int j) {
                return i < 100;
            }

            @Override
            public int at(int i, int j) {
                asked.incrementAndGet();
                return height.applyAsInt(i, j) << 16 | biome.applyAsInt(i, j);
            }
        }, new ForkJoinPool(threads), cancelled);
    }

    static int hills(int i, int j) {
        return (int) (60 + 30 * Math.sin(i * 0.09) * Math.cos(j * 0.07) + 6 * Math.sin(i * 0.9 + j));
    }

    @Test
    void levelGroundIsFilledIn() {
        SurfaceGrid g = grid((i, j) -> -20, (i, j) -> 3, 4, () -> false);
        assertTrue(g.coarse(STEP) && g.refine(STEP));
        for (int j = 0; j < D; j++) {
            for (int i = 0; i < 100; i++) {
                assertEquals(-20, g.height[j * W + i]);
                assertEquals(3, g.biome[j * W + i]);
            }
        }
        assertTrue(asked.get() < W * D / 4, asked + " samples worked out");
    }

    @Test
    void coarseSamplesStay() {
        SurfaceGrid g = grid(SurfaceGridTest::hills, (i, j) -> i / 40, 4, () -> false);
        assertTrue(g.coarse(STEP));
        short[] before = g.height.clone();
        assertTrue(g.refine(STEP));
        for (int j = 0; j < D; j += STEP) {
            for (int i = 0; i < W; i += STEP) {
                assertEquals(before[j * W + i], g.height[j * W + i]);
            }
        }
    }

    @Test
    void sameCellsOnAnyThreads() {
        SurfaceGrid a = grid(SurfaceGridTest::hills, (i, j) -> i / 40, 1, () -> false);
        SurfaceGrid b = grid(SurfaceGridTest::hills, (i, j) -> i / 40, 8, () -> false);
        assertTrue(a.coarse(STEP) && a.refine(STEP) && b.coarse(STEP) && b.refine(STEP));
        assertArrayEquals(a.height, b.height);
        assertArrayEquals(a.biome, b.biome);
    }

    @Test
    void steepGroundIsWorkedOut() {
        SurfaceGrid g = grid((i, j) -> 70 + (i + j) * 3, (i, j) -> 0, 2, () -> false);
        assertTrue(g.coarse(STEP) && g.refine(STEP));
        assertEquals(100 * D, asked.get());
    }

    @Test
    void shoresAndBiomeBordersStayWhereTheyAre() {
        SurfaceGrid g = grid((i, j) -> i < 51 ? SHORE : SHORE - 1, (i, j) -> j / 21, 2, () -> false);
        assertTrue(g.coarse(STEP) && g.refine(STEP));
        for (int k = 0; k < g.biome.length; k++) {
            if (k % W < 100) {
                assertEquals(k % W < 51 ? SHORE : SHORE - 1, g.height[k]);
                assertEquals(k / W / 21, g.biome[k]);
            }
        }
    }

    /** One sample wide, winding between the first pass's samples: two of them hit it. */
    @Test
    void aRiverIsFollowed() {
        IntBinaryOperator river = (i, j) -> Math.abs(i - 44 - Math.round(4 * Math.cos(j * 0.07))) < 1 ? SHORE - 3 : SHORE + 20;
        SurfaceGrid g = grid(river, (i, j) -> 0, 4, () -> false);
        assertTrue(g.coarse(STEP) && g.refine(STEP));
        for (int k = 0; k < g.height.length; k++) {
            if (k % W < 100) {
                assertEquals(river.applyAsInt(k % W, k / W), g.height[k], k % W + ", " + k / W);
            }
        }
    }

    @Test
    void unwantedSamplesStayEmpty() {
        SurfaceGrid g = grid((i, j) -> 80, (i, j) -> 1, 2, () -> false);
        assertTrue(g.coarse(STEP) && g.refine(STEP));
        for (int k = 0; k < g.biome.length; k++) {
            assertEquals(k % W < 100 ? 1 : SurfaceGrid.NONE, g.biome[k]);
        }
    }

    @Test
    void cancelled() {
        assertFalse(grid((i, j) -> 80, (i, j) -> 1, 2, () -> true).coarse(STEP));
        assertEquals(0, asked.get());
    }
}
