package com.wf.wflib.colony;

import com.wf.wflib.colony.glyphid.GlyphidAnatomy;
import com.wf.wflib.colony.glyphid.GlyphidAnimator;
import com.wf.wflib.colony.glyphid.GlyphidMotion;
import com.wf.wflib.colony.glyphid.GlyphidSkeleton;
import org.joml.Matrix4d;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GlyphidMotionTest {

    private static Matrix4d[] walk(double phase, double stride, double turn, double fly, double crouch) {
        GlyphidMotion.Pose pose = new GlyphidMotion.Pose().clear();
        GlyphidMotion.locomotion(pose, phase, stride, turn, fly, crouch);
        return pose.resolve();
    }

    private static Vector3d foot(Matrix4d[] pose, int leg) {
        return pose[GlyphidSkeleton.LEG_LOWER + leg].transformPosition(new Vector3d(leg < 3 ? 1.0 : -1.0, 0.25, 0));
    }

    @Test
    void standingIsTheSkeletonRest() {
        GlyphidMotion.Pose pose = new GlyphidMotion.Pose().clear();
        GlyphidMotion.locomotion(pose, 0.3, 0, 0, 0, 0);
        GlyphidMotion.wings(pose, 0);
        Matrix4d[] base = pose.resolve();
        for (int i = 0; i < GlyphidSkeleton.BODIES; i++) {
            assertTrue(base[i].equals(GlyphidSkeleton.PARTS[i].rest(), 1e-9), "body " + i + "\n" + base[i] + "\n"
                    + GlyphidSkeleton.PARTS[i].rest());
        }
    }

    /** Ground speed the gait rate promises = speed of a planted foot, whatever the body does above it. */
    @Test
    void plantedFeetHoldTheGround() {
        double ground = foot(walk(0, 0, 0, 0, 0), 0).y, dp = 0.01;
        for (double stride : new double[]{0.35, 0.7, 1.0, -0.6}) {
            double perPhase = 2 * Math.PI / GlyphidMotion.radiansPerBlock(Math.abs(stride)) * Math.signum(stride);
            for (int leg = 0; leg < 6; leg++) {
                int planted = 0;
                for (double p = 0; p < 1; p += dp) {
                    Vector3d a = foot(walk(p, stride, 0, 0, 0.3), leg), b = foot(walk(p + dp, stride, 0, 0, 0.3), leg);
                    if (Math.abs(a.y - ground) < 1e-6 && Math.abs(b.y - ground) < 1e-6) {
                        planted++;
                        assertEquals(-perPhase * dp, b.z - a.z, 1e-6, "leg " + leg + " slides at " + p);
                        assertEquals(a.x, b.x, 1e-6);
                    }
                }
                assertTrue(planted > 50, "leg " + leg + " planted " + planted + "% of the cycle");
            }
        }
    }

    @Test
    void threeFeetAlwaysDown() {
        double ground = foot(walk(0, 0, 0, 0, 0), 0).y;
        for (double p = 0; p < 1; p += 0.02) {
            Matrix4d[] pose = walk(p, 1, 0, 0, 0);
            int down = 0;
            for (int leg = 0; leg < 6; leg++) {
                down += Math.abs(foot(pose, leg).y - ground) < 1e-6 ? 1 : 0;
            }
            assertTrue(down >= 3, down + " feet down at " + p);
        }
    }

    @Test
    void flyingTucksTheLegs() {
        Matrix4d[] stand = walk(0, 0, 0, 0, 0), fly = walk(0, 0, 0, 1, 0);
        for (int leg = 0; leg < 6; leg++) {
            Vector3d a = foot(stand, leg), b = foot(fly, leg);
            assertTrue(Math.hypot(b.x, b.z) < Math.hypot(a.x, a.z) - 0.15, "leg " + leg + " " + a + " -> " + b);
        }
    }

    @Test
    void flinchPeaksThenSettles() {
        for (float strength : new float[]{0.2f, 1.0f}) {
            GlyphidAnimator a = new GlyphidAnimator();
            a.hit(GlyphidAnatomy.Part.LEG_L1.bit(), strength);
            float peak = 0, body = 0;
            int ticks = 0;
            for (; ticks < 60 && a.flinching(); ticks++) {
                a.step(0, 0, false, false);
                peak = Math.max(peak, a.flinch(GlyphidAnatomy.Part.LEG_L1, 1));
                body = Math.max(body, a.flinch(GlyphidAnatomy.Part.CENTER, 1));
                assertEquals(0, a.flinch(GlyphidAnatomy.Part.LEG_R1, 1));
            }
            assertEquals(strength, peak, 0.1 * strength);
            assertTrue(body > 0 && body < peak);
            assertTrue(ticks > 5 && ticks < 30, "settled in " + ticks);
        }
    }

    @Test
    void strideGrowsWithSpeed() {
        float last = 0;
        for (double speed : new double[]{0.02, 0.08, 0.2}) {
            GlyphidAnimator a = new GlyphidAnimator();
            for (int t = 0; t < 40; t++) {
                a.step(speed, 0, true, false);
            }
            assertTrue(a.stride(1) > last, "stride " + a.stride(1) + " at " + speed);
            last = a.stride(1);
        }
    }

    /** Head node turns about mesh +z through the jaw box centre: box rolls in place. */
    @Test
    void biteTurnsTheJaws() {
        GlyphidMotion.Pose pose = new GlyphidMotion.Pose().clear();
        GlyphidMotion.bite(pose, 0.5);
        Vector3d up = pose.resolve()[GlyphidSkeleton.MANDIBLES].transformDirection(new Vector3d(0, 1, 0));
        assertTrue(up.angle(new Vector3d(0, 1, 0)) > Math.toRadians(20));
    }
}
