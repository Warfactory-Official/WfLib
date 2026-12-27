package com.wf.wflib.carry.client;

import com.wf.wflib.carry.api.client.CarryGrips;
import com.wf.wflib.carry.api.client.CarryLook;
import com.wf.ahf.rig.ArmSolver;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CarryHoldTest {
    /** Receiver 0.5 long, 0.2 deep + barrel 1.1 long, 0.04 thick. */
    private static final float[] GUN = gun();

    private static float[] gun() {
        float[] out = new float[2 * 101 * 3];
        for (int i = 0, at = 0; i <= 100; i++) {
            float z = -0.5F + 1.6F * i / 100, r = z < 0 ? 0.1F : 0.02F;
            for (int s = -1; s <= 1; s += 2, at += 3) {
                out[at] = s * r;
                out[at + 1] = s * r;
                out[at + 2] = z;
            }
        }
        return out;
    }

    private static CarryLook.Load load(float[] xyz) {
        Vector3f front = new Vector3f(), rear = new Vector3f();
        CarryGrips.of(xyz, front, rear);
        return new CarryLook.Load(front, rear, (pose, buffers, light, hand) -> { });
    }

    @Test
    void fistsUnderBarrelAndReceiver() {
        CarryLook.Load l = load(GUN);
        assertEquals(CarryGrips.SPAN, l.front().z() - l.rear().z(), 1e-4F);
        assertEquals(0.01F, l.front().y(), 1e-4F);
        assertEquals(-0.07F, l.rear().y(), 1e-4F);
    }

    @Test
    void shortLoadHeldInsideItsEnds() {
        CarryLook.Load l = load(new float[]{0, 0, -0.2F, 0, 0, 0.2F});
        assertTrue(l.front().z() < 0.2F && l.rear().z() > -0.2F && l.front().z() > l.rear().z());
    }

    /** Bounds of the fists' middle coincide but for rounding. */
    @Test
    void shortLoadsAnywhereOnTheirAxis() {
        for (int i = 1; i < 2000; i++) {
            float rear = -i * 0.00137F, front = rear + 0.05F + i * 0.0005F;
            CarryLook.Load l = load(new float[]{0, 0, rear, 0, 0, front});
            assertTrue(l.front().z() < front && l.rear().z() > rear && l.front().z() > l.rear().z(), "load " + rear + " .. " + front);
        }
    }

    /** Front to the carrier's left, upright, both fists reached without stretching. */
    @Test
    void acrossTheBodyWithinReach() {
        CarryHold hold = new CarryHold();
        CarryLook.Load l = load(GUN);
        for (float walk = 0; walk < 10; walk += 0.5F) {
            hold.body(l, new Vector3f(0, 2 / 16F, 0), 1, walk, 1, 0);
            assertTrue(hold.fist[1].x > 0.3F && hold.fist[0].x < -0.3F, "model +X = left");
            assertTrue(hold.load.transformDirection(new Vector3f(0, 1, 0)).y < -0.9F, "model +Y = down");
            for (int side = 0; side < 2; side++) {
                Matrix4f upper = new Matrix4f(), lower = new Matrix4f();
                ArmSolver.Landmarks arm = ArmSolver.Landmarks.vanilla(side == 1, false);
                new ArmSolver().solve(side == 0 ? -5 : 5, 2, 0, arm, hold.fist[side], new Vector3f(0, 1, 0), upper, lower);
                Vector3f wrist = lower.transformPosition(new Vector3f(0, (arm.wristY() - arm.elbowY()) / 16F, 0));
                assertEquals(0, wrist.distance(hold.fist[side]), 0.02F, "side " + side + " walk " + walk);
            }
        }
        hold.view(l, 1, 0, 0, 0);
        assertTrue(hold.fist[1].x < -0.3F && hold.fist[0].x > 0.3F, "view -X = left");
        assertTrue(hold.load.transformDirection(new Vector3f(0, 1, 0)).y > 0.9F);
    }
}
