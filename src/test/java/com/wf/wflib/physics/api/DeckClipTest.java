package com.wf.wflib.physics.api;

import com.wf.wflib.geom.api.Capsule;
import org.joml.Quaternionf;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DeckClipTest {
    /** Standing rider (feet 0, head 1.8) under a hull box overhanging from +x (bottom 1.5): shallowest axis = down. */
    private static final float[] OVERHANG = {-0.2f, 1.5f, -2, 2, 3, 2};
    private static final float[] OVERHANG_FRAME = {0.9f, 2.25f, 0, 1.1f, 0.75f, 2, 0, 0, 0, 1};

    /** Ramp slab 4 long (z), 0.2 thick, pitched 30 deg: high end at z<0, lip at z>0 on y=0. */
    private static final double SLOPE = Math.toRadians(30);
    private static final float[] RAMP_FRAME = new float[DeckSnapshot.FRAME];
    private static final float[] RAMP = new float[6];

    static {
        Quaternionf q = new Quaternionf().rotateX((float) SLOPE);
        RAMP_FRAME[0] = 0;
        RAMP_FRAME[1] = (float) (Math.sin(SLOPE) * 2 - 0.1);
        RAMP_FRAME[2] = 0;
        RAMP_FRAME[3] = 1;
        RAMP_FRAME[4] = 0.1f;
        RAMP_FRAME[5] = 2;
        RAMP_FRAME[6] = q.x;
        RAMP_FRAME[7] = q.y;
        RAMP_FRAME[8] = q.z;
        RAMP_FRAME[9] = q.w;
        // Carrier-frame AABB of the slab, as AbstractVehicle publishes it.
        double ry = Math.cos(SLOPE) * 0.1 + Math.sin(SLOPE) * 2;
        double rz = Math.sin(SLOPE) * 0.1 + Math.cos(SLOPE) * 2;
        RAMP[0] = -1;
        RAMP[1] = (float) (RAMP_FRAME[1] - ry);
        RAMP[2] = (float) -rz;
        RAMP[3] = 1;
        RAMP[4] = (float) (RAMP_FRAME[1] + ry);
        RAMP[5] = (float) rz;
    }

    /** Slab top surface height at z (frame centre on the ramp's mid-line). */
    private static double rampTop(double z) {
        return RAMP_FRAME[1] - Math.tan(SLOPE) * z + 0.1 / Math.cos(SLOPE);
    }

    private static double[] push(boolean mayDescend) {
        double[] out = new double[3];
        DeckClip.depenetrate(OVERHANG, OVERHANG_FRAME, 1, 0, 0.9, 0, 0.3, 0.9, 0.3, mayDescend, 4, out);
        return out;
    }

    @Test
    void airborneRiderIsPushedDown() {
        double[] out = push(true);
        assertEquals(-0.3, out[1], 1e-5);
        assertEquals(0, out[0]);
    }

    @Test
    void groundedRiderIsPushedSidewaysNotIntoTheGround() {
        double[] out = push(false);
        assertEquals(0, out[1]);
        assertEquals(-0.5, out[0], 1e-5);
    }

    @Test
    void riderFallsOntoTheSlopeNotTheBoundingBoxTop() {
        // Feet 0.5 above the slab at z=1; AABB top is ~1.0 higher than the surface there.
        double feet = rampTop(1) + 0.5;
        double got = DeckClip.clipY(RAMP, RAMP_FRAME, 1, 0, feet + 0.9, 1, 0.3, 0.9, 0.3, -2);
        assertTrue(feet + got > RAMP[4] - 2, "fell through");
        // Uphill box edge (z = 0.7) lands.
        assertEquals(rampTop(0.7), feet + got, 1e-4);
    }

    @Test
    void walkingUphillStepsAlongTheSlope() {
        double feet = rampTop(0.7) + 2 * DeckClip.EPSILON;
        double[] out = new double[3];
        DeckClip.sweep(RAMP, RAMP_FRAME, 1, 0, feet + 0.9, 1, 0.3, 0.9, 0.3,
                0, -0.08, -0.2, 0, -0.2, 0.6, true, out);
        assertEquals(-0.2, out[2], 1e-9);
        assertTrue(out[1] > 0, "climbed " + out[1]);
    }

    /** C-5 open right clamshell (hull-fitted box, carrier frame); its inner face overhangs the ground at y -5. */
    private static final float[] CLAMSHELL = {0.3355372f, -5.1435924f, -34.58246f, 4.828332f, 2.0423121f, -19.2325f};
    private static final float[] CLAMSHELL_FRAME = {2.5819345f, -1.5506401f, -26.907478f, 7.4360733f, 0.73608875f,
            1.8330393f, 0.67653215f, -0.40653098f, 0.53457826f, 0.30209753f};

    @Test
    void groundedRiderTouchingASlopedUndersideIsLeftAlone() {
        // Walked into the inner face: clip stops at contact; carrier-frame float rounding leaves it ~1e-6 inside.
        double[] out = new double[3];
        assertFalse(DeckClip.depenetrate(CLAMSHELL, CLAMSHELL_FRAME, 1, 2.3128, -4.1, -25.658,
                0.3, 0.9, 0.3, false, 4, out), "pushed " + out[0] + " " + out[2]);
    }

    @Test
    void groundedRiderUnderASlopedUndersideExitsUnderIt() {
        double[] out = new double[3];
        assertTrue(DeckClip.depenetrate(CLAMSHELL, CLAMSHELL_FRAME, 1, 2.5, -4.1, -26.5,
                0.3, 0.9, 0.3, false, 4, out));
        assertEquals(0, out[1]);
        assertTrue(out[0] < 0 && Math.hypot(out[0], out[2]) < 0.2, "pushed " + out[0] + " " + out[2]);
        assertFalse(DeckClip.depenetrate(CLAMSHELL, CLAMSHELL_FRAME, 1, 2.5 + out[0], -4.1, -26.5 + out[2],
                0.3, 0.9, 0.3, false, 4, new double[3]));
    }

    @Test
    void underTheRaisedEndIsOpen() {
        // Rider 0.9 tall on the ground under the high end: inside the AABB, clear of the slab.
        assertFalse(DeckClip.overlapsAny(RAMP, RAMP_FRAME, 1, 0, 0.45, -1.5, 0.3, 0.45, 0.3));
        double[] got = new double[2];
        DeckClip.slide(RAMP, RAMP_FRAME, 1, 0, 0.45, -1.5, 0.3, 0.45, 0.3, 0, 0.2, got);
        assertEquals(0.2, got[1], 0);
    }

    /** Unit box x, z in [0, 1], y in [0, 2]. */
    private static final float[] POST = {0, 0, 0, 1, 2, 1};
    private static final float[] POST_FRAME = {0.5f, 1, 0.5f, 0.5f, 1, 0.5f, 0, 0, 0, 1};

    @Test
    void sideSlipsPastACornerASquareFootprintWouldCatch() {
        // Square 0.6 footprint reaches z 0.05 > 0 => stopped at x = -0.1; disc chord at dz 0.25 is 0.166.
        double[] got = new double[2];
        DeckClip.slide(POST, POST_FRAME, 1, -0.4, 0.9, -0.25, 0.3, 0.9, 0.3, 0.2, 0, got);
        assertEquals(0.2, got[0], 0);
        double[] hit = new double[3];
        double t = DeckClip.contact(POST, POST_FRAME, 1, -0.4, 0.9, -0.25, 0.3, 0.9, 0.3, 0.5, 0, hit);
        assertEquals(0.4 - Math.sqrt(0.3 * 0.3 - 0.25 * 0.25), t * 0.5, 1e-9);
        // Past contact: deflected round the corner, not stopped.
        DeckClip.slide(POST, POST_FRAME, 1, -0.4, 0.9, -0.25, 0.3, 0.9, 0.3, 0.5, 0, got);
        assertTrue(got[0] > t * 0.5 + 0.05 && got[1] < 0, "slid " + got[0] + " " + got[1]);
    }

    @Test
    void walksRoundTheEndOfAThinRail() {
        // Nimitz bridge rail: 0.08 thick, ends at z = 0; rider north-east of the end heading south-west past it.
        float[] rail = {-0.04f, 0, -4, 0.04f, 1.05f, 0};
        double x = 0.17, z = 0.29;
        double[] got = new double[2];
        for (int tick = 0; tick < 40 && Math.hypot(-0.7 - x, -1.3 - z) > 0.12; tick++) {
            double dx = -0.7 - x, dz = -1.3 - z, far = Math.hypot(dx, dz), pace = Math.min(0.18, far);
            DeckClip.slide(rail, POST_FRAME, 1, x, 0.9, z, 0.3, 0.9, 0.3, dx / far * pace, dz / far * pace, got);
            x += got[0];
            z += got[1];
        }
        assertTrue(Math.hypot(-0.7 - x, -1.3 - z) <= 0.12, "stuck at " + x + " " + z);
    }

    @Test
    void crownSlidesUnderAnOverhangEdge() {
        // Box bottom 1.75, rider top 1.8: square head hits; crown at the box edge (d 0.29) is ~1.57 high.
        float[] lintel = {0, 1.75f, -1, 1, 3, 1};
        double[] got = new double[2];
        DeckClip.slide(lintel, POST_FRAME, 1, -0.49, 0.9, 0, 0.3, 0.9, 0.3, 0.2, 0, got);
        assertEquals(0.2, got[0], 1e-9);
    }

    @Test
    void sameContactWhateverTheHullYaw() {
        // Wall 2 thick, its face 1 from the rider's axis along the face normal; yaw only turns the frame.
        Capsule body = new Capsule().set(0, 0.9, 0, 0.3, 0.9, 0.3);
        Capsule.Box wall = new Capsule.Box();
        for (int deg = 0; deg < 90; deg += 7) {
            double yaw = Math.toRadians(deg);
            Quaternionf q = new Quaternionf().rotateY((float) yaw);
            double nx = Math.sin(yaw), nz = Math.cos(yaw);
            wall.set(2 * nx, 1, 2 * nz, 4, 1, 1, q.x, q.y, q.z, q.w);
            assertEquals(0.7, 2 * body.entry(wall, 2 * nx, 0, 2 * nz), 1e-6, "yaw " + deg);
        }
    }

    @Test
    void gjkMatchesTheClosedForm() {
        Random random = new Random(7);
        Capsule body = new Capsule();
        Capsule.Box box = new Capsule.Box().set(0.5, 1, 0.5, 0.5, 1, 0.5, 0, 0, 0, 1);
        for (int i = 0; i < 4000; i++) {
            double cx = random.nextDouble(-1, 2), cy = random.nextDouble(-1, 3.5), cz = random.nextDouble(-1, 2);
            double r = random.nextDouble(0.1, 0.5), hy = random.nextDouble(0.1, 1);
            double k = Capsule.crown(r, hy);
            boolean closed = DeckClip.overlapsAny(POST, POST_FRAME, 1, cx, cy, cz, r, hy, k);
            body.set(cx, cy, cz, r, hy, k);
            // Skip near-contact poses: closed form is strict, GJK counts TOUCH as overlap.
            if (closed != body.overlaps(box) && !body.set(cx, cy - 1e-6, cz, r, hy, k).overlaps(box)
                    && !body.set(cx, cy, cz, r * 1.0001, hy, k).overlaps(box)) {
                throw new AssertionError("pose " + cx + " " + cy + " " + cz + " r " + r + " hy " + hy + " closed " + closed);
            }
            body.set(cx, cy, cz, r, hy, k);
            if (closed) {
                continue;
            }
            double mx = random.nextDouble(-2, 2), mz = random.nextDouble(-2, 2);
            double expect = DeckClip.contact(POST, POST_FRAME, 1, cx, cy, cz, r, hy, k, mx, mz, new double[3]);
            double t = body.entry(box, mx, 0, mz);
            assertEquals(expect * Math.hypot(mx, mz), Math.min(t, 1) * Math.hypot(mx, mz), 1e-5,
                    "pose " + cx + " " + cy + " " + cz + " r " + r + " hy " + hy + " move " + mx + " " + mz);
        }
    }
}
