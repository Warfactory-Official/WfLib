package com.wf.wflib.pda.api.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PdaPowerTest {
    /** Past the press by skipping {@link PdaPower#seconds}: no sound engine here. */
    private static PdaPower at(boolean full, float seconds) {
        PdaPower power = new PdaPower();
        power.arm(false);
        power.seconds(seconds);
        if (full) {
            power.arm(true);
            power.finish();
            power.seconds(seconds);
        }
        return power;
    }

    @Test
    void darkUntilPressThenOn() {
        assertEquals(0, at(true, PdaPower.PRESS).level());
        for (boolean full : new boolean[]{true, false}) {
            PdaPower on = at(full, full ? PdaPower.FULL_END : PdaPower.FAST_END);
            assertEquals(1, on.level());
            assertEquals(1, on.content());
            assertFalse(on.running());
            assertEquals(0, on.push());
        }
    }

    @Test
    void atMostTwoFlashes() {
        int rises = 0;
        boolean rising = false;
        float last = 0;
        for (float t = 0; t <= PdaPower.FULL_END; t += 0.002f) {
            float level = at(true, t).level();
            boolean up = level > last + 1e-5f;
            rises += up && !rising ? 1 : 0;
            rising = up || level == last && rising;
            last = level;
        }
        assertTrue(rises <= 2, "rises " + rises);
    }

    @Test
    void drawEndsOnTheHold() {
        assertEquals(0, PdaDraw.over(1), 1e-6);
        assertEquals(0, PdaDraw.over(0), 1e-6);
        assertEquals(0, PdaDraw.lean(1), 1e-6);
    }
}
