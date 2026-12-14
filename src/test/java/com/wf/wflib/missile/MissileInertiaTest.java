package com.wf.wflib.missile;

import com.wf.wflib.missile.api.MissileEntity.Medium;
import com.wf.wflib.missile.api.MissileMotor;
import com.wf.wflib.missile.flight.SubmergedRunStage;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MissileInertiaTest {

    @Test
    void airIsUnity() {
        assertEquals(1.0, Medium.AIR.inertia(), 0.0);
        assertTrue(Medium.WATER.inertia() > 1.0);
    }

    @Test
    void unityFactorMatchesSixArgStep() {
        assertEquals(MissileMotor.stepSpeed(0.4, 1.5, 0.0, 0.0, 0.15, 0.25),
                MissileMotor.stepSpeed(0.4, 1.5, 0.0, 0.0, 0.15, 0.25, 1.0), 0.0);
        assertEquals(MissileMotor.stepSpeed(1.4, 0.2, 0.0, 0.0, 0.15, 0.25),
                MissileMotor.stepSpeed(1.4, 0.2, 0.0, 0.0, 0.15, 0.25, 1.0), 0.0);
    }

    @Test
    void accelerationLimitDividesByFactor() {
        double f = Medium.WATER.inertia();
        assertEquals(0.15 / f, MissileMotor.stepSpeed(0.0, 1.5, 0.0, 0.0, 0.15, 0.25, f), 1e-12);
        assertEquals(0.15, MissileMotor.stepSpeed(0.0, 1.5, 0.0, 0.0, 0.15, 0.25, Medium.AIR.inertia()), 1e-12);
    }

    @Test
    void decelerationLimitDividesByFactor() {
        double f = Medium.WATER.inertia();
        assertEquals(1.5 - 0.25 / f, MissileMotor.stepSpeed(1.5, 0.0, 0.0, 0.0, 0.15, 0.25, f), 1e-12);
        assertEquals(1.5 - 0.25, MissileMotor.stepSpeed(1.5, 0.0, 0.0, 0.0, 0.15, 0.25, 1.0), 1e-12);
    }

    @Test
    void withinRateSnapsToTargetRegardlessOfFactor() {
        assertEquals(1.0, MissileMotor.stepSpeed(0.99, 1.0, 0.0, 0.0, 0.15, 0.25, Medium.WATER.inertia()), 1e-12);
    }

    @Test
    void smoothingWeightAtUnityIsOldBlend() {
        assertEquals(0.3, SubmergedRunStage.smoothingWeight(1.0), 0.0);
    }

    @Test
    void waterSmoothingWeightIsLower() {
        double w = SubmergedRunStage.smoothingWeight(Medium.WATER.inertia());
        assertEquals(0.3 / Medium.WATER.inertia(), w, 1e-12);
        assertTrue(w < 0.3 && w > 0.0);
    }
}
