package com.wf.wflib.world.reveal;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PackedGridTest {

    /** Spreads 1, 2, 4.. 65536 => every bit width, straddled words included; 37x21 => partial edge tiles. */
    @Test
    void everyWidthReadsBack() {
        Random r = new Random(7);
        for (int spread = 1; spread <= 1 << 16; spread <<= 1) {
            for (int[] size : new int[][] {{64, 48}, {37, 21}}) {
                short[] cells = new short[size[0] * size[1]];
                for (int k = 0; k < cells.length; k++) {
                    cells[k] = (short) (Short.MIN_VALUE + r.nextInt(spread));
                }
                check(cells, size[0], size[1], false);
                check(cells, size[0], size[1], true);
            }
        }
    }

    private static void check(short[] cells, int w, int d, boolean indexed) {
        PackedGrid g = PackedGrid.of(cells, w, d, indexed);
        for (int k = 0; k < cells.length; k++) {
            assertEquals(cells[k], g.get(k % w, k / w), indexed + " " + k);
        }
    }
}
