package com.wf.wflib.missile;

import com.wf.wflib.missile.api.MissileMotor;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MissileGovernorTest {

    @Test
    void levelNoDragHoldsStageSpeed() {
        assertEquals(1.5, MissileMotor.governedSpeed(1.5, 0.0, 0.0), 0.0);
    }

    @Test
    void climbSlowsDiveSpeedsUp() {
        assertTrue(MissileMotor.governedSpeed(1.5, 1.0, 0.0) < 1.5);
        assertTrue(MissileMotor.governedSpeed(1.5, -1.0, 0.0) > 1.5);
    }

    @Test
    void dragSlowsLevelFlight() {
        assertTrue(MissileMotor.governedSpeed(1.5, 0.0, 0.002) < 1.5);
    }

    @Test
    void steepClimbKeepsFloor() {
        assertEquals(0.25, MissileMotor.governedSpeed(1.0, 1.0, 100.0), 1e-12);
    }

    private static final double G = com.wf.wflib.round.api.KineticPreset.DEFAULT_GRAVITY;

    @Test
    void firstTickFromRestClimbsSlowerAndDivesFaster() {
        double up = MissileMotor.stepSpeed(0.0, 1.5, 1.0, 0.0, 0.15, 0.25);
        double level = MissileMotor.stepSpeed(0.0, 1.5, 0.0, 0.0, 0.15, 0.25);
        double down = MissileMotor.stepSpeed(0.0, 1.5, -1.0, 0.0, 0.15, 0.25);
        assertEquals(0.15 - G, up, 1e-12);
        assertEquals(0.15, level, 1e-12);
        assertEquals(0.15 + G, down, 1e-12);
    }

    @Test
    void brakingIsHelpedByClimbAndHinderedByDive() {
        double up = MissileMotor.stepSpeed(2.0, 1.0, 1.0, 0.0, 0.15, 0.25);
        double down = MissileMotor.stepSpeed(2.0, 1.0, -1.0, 0.0, 0.15, 0.25);
        assertEquals(2.0 - (0.25 + G), up, 1e-12);
        assertEquals(2.0 - (0.25 - G), down, 1e-12);
    }

    @Test
    void rampFromRestSettlesAtGovernedSpeed() {
        for (double climb : new double[] {1.0, -1.0}) {
            double v = 0.0;
            for (int i = 0; i < 40; i++) {
                v = MissileMotor.stepSpeed(v, 1.5, climb, 0.0, 0.15, 0.25);
            }
            assertEquals(MissileMotor.governedSpeed(1.5, climb, 0.0), v, 1e-12);
        }
    }

    @Test
    void liftOffNeedsThrustAboveGravity() {
        assertEquals(0.0, MissileMotor.stepSpeed(0.0, 1.5, 1.0, 0.0, G * 0.5, 0.25), 0.0);
    }
}
