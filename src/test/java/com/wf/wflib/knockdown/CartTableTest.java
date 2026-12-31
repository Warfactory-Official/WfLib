package com.wf.wflib.knockdown;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CartTableTest {

    private static final int STEP = 32, WALK = 400;

    /** Paper's walk: 0.3 m strides, feet 0.2 m apart, 0.8 s a step. */
    private static double foot(int axis, int sample) {
        int step = Math.clamp(sample / STEP - 1, 0, 6);
        return step == 0 ? 0 : axis == 0 ? 0.3 * (step - 1) : step == 6 ? 0 : step % 2 == 0 ? -0.1 : 0.1;
    }

    @Test
    void thePressurePointFollowsGivenFootsteps() {
        CartTable body = new CartTable();
        double[][] ref = new double[2][CartTable.PREVIEW + 1];
        double[] everywhere = {-10, 0, 10, 0};
        double square = 0;
        for (int k = 0; k < WALK; k++) {
            for (int i = 0; i < 2; i++) {
                for (int n = 0; n < ref[i].length; n++) {
                    ref[i][n] = foot(i, k + n);
                }
            }
            body.step(ref, 1, everywhere, 10);
            double ex = body.pressure(0) - foot(0, k + 1), ez = body.pressure(1) - foot(1, k + 1);
            // The jump itself is one sample wide.
            if ((k + 1) % STEP > 3 && (k + 1) % STEP < STEP - 3) {
                assertTrue(Math.hypot(ex, ez) < 0.04, "sample " + k + ": " + ex + ", " + ez);
            }
            square += ex * ex + ez * ez;
        }
        assertTrue(Math.sqrt(square / WALK) < 0.04, "rms " + Math.sqrt(square / WALK));
        assertEquals(1.5, body.x[0], 0.01);
        assertEquals(0, body.v[0], 0.01);
    }
}
