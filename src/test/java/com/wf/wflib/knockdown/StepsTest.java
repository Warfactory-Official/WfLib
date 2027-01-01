package com.wf.wflib.knockdown;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StepsTest {

    private static final int DIRECTIONS = 16, LIMIT = 40;
    private static final Steps.Ground FLAT = (x, z, y) -> 64;

    private static Steps shoved(double load, double from, double yaw) {
        Steps s = new Steps(100000.5, 64, -20000.5, yaw);
        s.shove(Math.cos(from) * load, Math.sin(from) * load);
        return s;
    }

    private static int run(Steps s, Steps.Ground ground) {
        int t = 0;
        while (!s.done() && !s.lost() && t++ < LIMIT) {
            s.tick(ground, 0, 0);
        }
        return t;
    }

    @Test
    void everyStaggerIsRecoveredOnOpenGround() {
        for (int d = 0; d < DIRECTIONS; d++) {
            for (double load = Balance.STAGGER; load < Balance.FALL; load += 0.02) {
                Steps s = shoved(load, Math.PI * 2 * d / DIRECTIONS, 30);
                int ticks = run(s, FLAT);
                assertTrue(s.done(), "direction " + d + " load " + load + " lost " + s.lost() + " after " + ticks);
                assertTrue(s.steps() >= 1 && Math.hypot(s.x() - 100000.5, s.z() + 20000.5) > 0.2, "stood still");
            }
        }
    }

    @Test
    void aFootOnTheGroundStaysWhereItIs() {
        Steps s = shoved(0.9, 0.4, 0);
        double[] was = new double[6], is = new double[6];
        while (!s.done()) {
            s.tick(FLAT, 0, 0);
            int moved = 0;
            for (int i = 0; i < 2; i++) {
                s.foot(i, 0, was, i * 3);
                s.foot(i, 1, is, i * 3);
                moved += Math.hypot(is[i * 3] - was[i * 3], is[i * 3 + 2] - was[i * 3 + 2]) > 1e-9 ? 1 : 0;
            }
            assertTrue(moved <= 1, "both feet move");
        }
    }

    @Test
    void aSecondShoveMidStepFloors() {
        Steps s = shoved(0.8, 0, 0);
        for (int i = 0; i < 4; i++) {
            s.tick(FLAT, 0, 0);
        }
        s.shove(0.9, 0);
        run(s, FLAT);
        assertTrue(s.lost());
    }

    @Test
    void noFloorToStepOnMeansOver() {
        Steps s = shoved(0.9, 0, 0);
        run(s, (x, z, y) -> x < 100000.8 ? 64 : Double.NaN);
        assertTrue(s.lost());
        Steps none = shoved(0.9, 0, 0);
        run(none, (x, z, y) -> Double.NaN);
        double[] f = new double[3];
        none.foot(0, 1, f, 0);
        assertTrue(none.lost() && Double.isFinite(none.floor()) && Double.isFinite(f[1]));
    }

    @Test
    void aWallHoldsTheBodyUp() {
        Steps s = shoved(0.95, 0, 0);
        double wall = 100000.7;
        for (int i = 0; i < LIMIT && !s.done(); i++) {
            s.tick((x, z, y) -> x < wall + 0.2 ? 64 : Double.POSITIVE_INFINITY, 0, 0);
            if (s.x() > wall) {
                s.at(true, false, wall, s.z());
            }
        }
        assertFalse(s.lost());
        assertTrue(s.done());
    }

    @Test
    void feetComeBackTogether() {
        Steps s = shoved(0.7, 1.2, 0);
        run(s, FLAT);
        double[] f = new double[6];
        s.foot(0, 1, f, 0);
        s.foot(1, 1, f, 3);
        assertEquals(2 * Steps.STANCE, Math.hypot(f[0] - f[3], f[2] - f[5]), 0.1);
    }
}
