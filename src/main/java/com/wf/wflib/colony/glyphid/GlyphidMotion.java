package com.wf.wflib.colony.glyphid;

import org.joml.Matrix4d;

import java.util.ArrayList;
import java.util.List;

/**
 * Walk + bite rotations: one table for the client clips ({@code GlyphidRig}) and the server's posed hit boxes. Angle =
 * {@code base + amp sin(2pi(t / period + phase))}; a node's oscillators compose in table order ({@code R = R1 R2 ..}).
 */
public final class GlyphidMotion {

    /** Leg lift / swing, knee bend, arm segment swing, forearm fold, head dip at full bite; degrees. */
    public static final double STEP = 15.0, BEND = 60.0, ARM_SWING = 20.0, ARM_FOLD = 45.0, HEAD_TILT = 30.0;
    /** Walk clip length, turns of {@code t}; 1 unit = 1 stride. */
    public static final float CYCLE = 1.0f;
    /** Bite head dip period: {@code sin(pi t)} over the bite's one unit. */
    private static final float HEAD_PERIOD = 2.0f;
    private static final float LEAD = -0.25f, TRAIL = -0.5f, FOLLOW = -0.375f;
    private static final double TAU = Math.PI * 2.0;

    /** @param body {@link GlyphidSkeleton} body whose node turns */
    public record Osc(int body, float ax, float ay, float az, double baseDeg, double ampDeg, float period, float phase) {

        double radians(double t, boolean moving) {
            double a = baseDeg;
            if (moving && ampDeg != 0) {
                a += ampDeg * Math.sin(TAU * (t / period + phase));
            }
            return Math.toRadians(a);
        }
    }

    public static final List<Osc> WALK, BITE;
    /** Node's parent body, -1 = {@code body} node (never posed). */
    private static final int[] PARENT = new int[GlyphidSkeleton.BODIES];

    static {
        List<Osc> walk = new ArrayList<>();
        int lu = GlyphidSkeleton.ARM_UPPER, lm = GlyphidSkeleton.ARM_MID, ll = GlyphidSkeleton.ARM_LOWER;
        walk.add(new Osc(lu, 0, 1, 0, 10.0, 0, 1, 0));
        walk.add(new Osc(lu, 1, 0, 0, 35.0, ARM_SWING, CYCLE, LEAD));
        double[] left = combine(ARM_SWING, 0.0f, -ARM_SWING, LEAD);
        walk.add(new Osc(lm, 1, 0, 0, -75.0, left[0], CYCLE, (float) left[1]));
        walk.add(new Osc(ll, 1, 0, 0, 90.0, -ARM_FOLD, CYCLE, 0.0f));
        // Half a cycle out of step with the left.
        walk.add(new Osc(lu + 1, 0, 1, 0, -10.0, 0, 1, 0));
        walk.add(new Osc(lu + 1, 1, 0, 0, 35.0, ARM_SWING, CYCLE, TRAIL));
        double[] right = combine(-ARM_SWING, TRAIL, ARM_SWING, FOLLOW);
        walk.add(new Osc(lm + 1, 1, 0, 0, -75.0, right[0], CYCLE, (float) right[1]));
        walk.add(new Osc(ll + 1, 1, 0, 0, 90.0, -ARM_FOLD, CYCLE, FOLLOW));
        for (int i = 0; i < 3; i++) {
            double flip = i == 1 ? -1.0 : 1.0;
            int u = GlyphidSkeleton.LEG_UPPER + i, l = GlyphidSkeleton.LEG_LOWER + i;
            walk.add(new Osc(u, 0, 1, 0, i * 30.0 - 15.0, 7.5 * flip, CYCLE, 0.0f));
            walk.add(new Osc(u, 0, 0, 1, STEP, STEP * flip, CYCLE, LEAD));
            walk.add(new Osc(l, 0, 0, 1, -BEND, -STEP * flip, CYCLE, LEAD));
            walk.add(new Osc(u + 3, 0, 1, 0, i * 30.0 - 45.0, 7.5 * flip, CYCLE, 0.0f));
            walk.add(new Osc(u + 3, 0, 0, 1, -STEP, STEP * flip, CYCLE, LEAD));
            walk.add(new Osc(l + 3, 0, 0, 1, BEND, -STEP * flip, CYCLE, LEAD));
        }
        WALK = List.copyOf(walk);
        BITE = List.of(new Osc(GlyphidSkeleton.MANDIBLES, 0, 0, 1, 0.0, HEAD_TILT, HEAD_PERIOD, 0.0f));

        java.util.Arrays.fill(PARENT, -1);
        for (int i = 0; i < 6; i++) {
            PARENT[GlyphidSkeleton.LEG_LOWER + i] = GlyphidSkeleton.LEG_UPPER + i;
        }
        for (int s = 0; s < 2; s++) {
            PARENT[GlyphidSkeleton.ARM_MID + s] = GlyphidSkeleton.ARM_UPPER + s;
            PARENT[GlyphidSkeleton.ARM_LOWER + s] = GlyphidSkeleton.ARM_MID + s;
        }
    }

    private GlyphidMotion() {
    }

    /** Walk clip time for limb-swing radians {@code gait}: {@code AnimationDrive.cyclic(walk, 2pi)}. */
    public static double walkTime(double gait) {
        double unit = gait / TAU * CYCLE;
        return unit - Math.floor(unit / CYCLE) * CYCLE;
    }

    /** Bite clip time for attack swing {@code 0..1}: {@code AnimationDrive.ranged(bite, 0, 1)}, clip length 1. */
    public static double biteTime(double attack) {
        return Math.min(1.0, Math.max(0.0, attack));
    }

    /**
     * Node transform per body, mesh space (as {@link GlyphidSkeleton.Part#rest}). Torso nodes identity.
     *
     * @param walk walk clip time, turns
     * @param bite bite clip time, 0..1
     */
    public static Matrix4d[] pose(double walk, double bite, Matrix4d[] out) {
        return pose(walk, bite, true, out);
    }

    /** Base angles only: {@link GlyphidSkeleton.Part#rest}. */
    public static Matrix4d[] base(Matrix4d[] out) {
        return pose(0, 0, false, out);
    }

    private static Matrix4d[] pose(double walk, double bite, boolean moving, Matrix4d[] out) {
        Matrix4d[] local = new Matrix4d[GlyphidSkeleton.BODIES];
        for (int i = 0; i < local.length; i++) {
            local[i] = new Matrix4d();
        }
        for (Osc o : WALK) {
            local[o.body].rotate(o.radians(walk, moving), o.ax, o.ay, o.az);
        }
        for (Osc o : BITE) {
            local[o.body].rotate(o.radians(bite, moving), o.ax, o.ay, o.az);
        }
        // Parents precede children in body order.
        for (int i = 0; i < GlyphidSkeleton.BODIES; i++) {
            var pivot = GlyphidSkeleton.PARTS[i].pivot();
            Matrix4d about = new Matrix4d().translation(pivot).mul(local[i]).translate(-pivot.x, -pivot.y, -pivot.z);
            out[i] = PARENT[i] < 0 ? about : new Matrix4d(out[PARENT[i]]).mul(about);
        }
        return out;
    }

    /** {@code A sin(t+a) + B sin(t+b)} -> one (amplitude, phase) pair, degrees and turns. */
    private static double[] combine(double ampA, float turnsA, double ampB, float turnsB) {
        double sine = ampA * Math.cos(TAU * turnsA) + ampB * Math.cos(TAU * turnsB);
        double cosine = ampA * Math.sin(TAU * turnsA) + ampB * Math.sin(TAU * turnsB);
        return new double[]{Math.hypot(sine, cosine), Math.atan2(cosine, sine) / TAU};
    }
}
