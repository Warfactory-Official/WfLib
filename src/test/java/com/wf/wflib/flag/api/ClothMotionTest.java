package com.wf.wflib.flag.api;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ClothMotionTest {
    private static ClothMotion after(int ticks, Vector3f wind, boolean still) {
        ClothMotion cloth = new ClothMotion();
        for (int i = 0; i < ticks; i++) {
            cloth.tick(wind, still);
        }
        return cloth;
    }

    private static float[] columns(ClothMotion cloth) {
        float[] state = new float[ClothMotion.COLUMNS * 10];
        cloth.write(1, 1.5f, 1, state, 0, 10);
        return state;
    }

    @Test
    void streamsDownwindAndTauterWithSpeed() {
        Vector3f wind = new Vector3f(0, 0, 0.6f);
        float[] fast = columns(after(200, wind, false));
        int last = (ClothMotion.COLUMNS - 1) * 10;
        assertTrue(fast[last + 2] > 1, "fly end z " + fast[last + 2]);
        float[] slow = columns(after(200, new Vector3f(0, 0, 0.05f), false));
        assertTrue(slow[last + 1] < fast[last + 1] - 0.3f, "slack cloth sags: " + slow[last + 1] + " vs " + fast[last + 1]);
    }

    @Test
    void limpClothStaysOffTheHull() {
        float[] limp = columns(after(400, new Vector3f(), true));
        for (int i = 0; i < ClothMotion.COLUMNS; i++) {
            assertTrue(limp[i * 10 + 1] - limp[i * 10 + 8] >= 0, "column " + i);
        }
    }

    @Test
    void aWreckDoesNotWave() {
        ClothMotion cloth = after(100, new Vector3f(0.3f, 0, 0), false);
        for (int i = 0; i < 200; i++) {
            cloth.tick(new Vector3f(), true);
        }
        float[] before = columns(cloth);
        cloth.tick(new Vector3f(), true);
        assertArrayEquals(before, columns(cloth), 1e-3f);
    }
}
