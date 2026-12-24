package com.wf.wflib.colony.glyphid;

import org.joml.Matrix4d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/**
 * Glyphid motion: one source for the drawn pose ({@code GlyphidRig}) and the server's hit boxes ({@link #pose}). Layers compose
 * per node in call order: {@link #locomotion}, {@link #idle}, {@link #bite}, {@link #flinch}.
 */
public final class GlyphidMotion {

    /** Stance leg lift and knee bend, degrees. */
    public static final double STEP = 15.0, BEND = 60.0;
    /** Share of the cycle a foot is planted; foot travel either side of its stance at full stride; turning swing, degrees. */
    public static final double DUTY = 0.55, SWEEP = 0.24, TURN = 16.0;
    /** {@link #idle} clip length, seconds. */
    public static final float IDLE_SECONDS = 4.0f;

    /** Hub -> knee, knee -> foot. */
    static final double UPPER = 0.5625, LOWER = 0.4375;
    private static final double HUB_Y = 0.25, FOOT_LIFT = 0.17;
    /** Hind stance forward at full stride: the foot stays within reach. */
    private static final double HIND_SHIFT = 0.16;
    private static final double TAU = Math.PI * 2.0;
    private static final Vector3d ROOT_PIVOT = new Vector3d(0, 0.35, 0);
    private static final double STANCE_REACH, STANCE_HEIGHT;

    static {
        double lift = Math.toRadians(STEP), shank = Math.toRadians(STEP - BEND);
        STANCE_REACH = UPPER * Math.cos(lift) + LOWER * Math.cos(shank);
        STANCE_HEIGHT = UPPER * Math.sin(lift) + LOWER * Math.sin(shank);
    }

    /** Where a layer writes: rotations compose on the right, about the body's own node. */
    public interface Joints {

        /** @param body {@link GlyphidSkeleton} body whose node turns */
        void rotate(int body, float ax, float ay, float az, double radians);

        /** Whole rig, mesh space. */
        void root(Vector3d translation, Quaterniond rotation);
    }

    private GlyphidMotion() {
    }

    /** Cycle position 0..1 of gait radians. */
    public static double phase(double gait) {
        double turns = gait / TAU;
        return turns - Math.floor(turns);
    }

    /** Gait radians per block at scale 1 for {@code stride}: planted feet hold the ground. */
    public static double radiansPerBlock(double stride) {
        return TAU * DUTY / (2 * SWEEP * stride);
    }

    /**
     * Legs (planted feet by IK), body bob, arm swing.
     *
     * @param phase  {@link #phase}
     * @param stride -1..1, negative = backwards
     * @param turn   -1..1, positive = yaw increasing
     * @param fly    0 standing, 1 legs tucked
     * @param crouch flinch of the whole body, about -0.4..1
     */
    public static void locomotion(Joints out, double phase, double stride, double turn, double fly, double crouch) {
        double ground = 1 - fly, effort = Math.max(Math.abs(stride), Math.abs(turn)) * ground;
        double wave = TAU * phase;
        Quaterniond tilt = new Quaterniond()
                .rotateX(Math.toRadians(2.5 * stride * ground + 7.0 * crouch))
                .rotateZ(Math.toRadians(2.0 * effort * Math.sin(wave)));
        Vector3d drop = new Vector3d(0, 0.018 * effort * Math.cos(2 * wave) - 0.12 * crouch, 0);
        Vector3d shift = new Vector3d(ROOT_PIVOT).add(drop).sub(tilt.transform(new Vector3d(ROOT_PIVOT)));
        out.root(shift, tilt);

        Quaterniond untilt = new Quaterniond(tilt).conjugate();
        Vector3d foot = new Vector3d();
        for (int leg = 0; leg < 6; leg++) {
            foot(foot, leg, phase, stride, turn).sub(shift);
            untilt.transform(foot).sub(0, HUB_Y, 0);
            leg(out, leg, foot, fly);
        }

        for (int s = 0; s < 2; s++) {
            double side = s == 0 ? 1 : -1;
            double swing = stride * ground * Math.sin(wave + (s == 0 ? 0 : Math.PI));
            double lag = stride * ground * Math.sin(wave - 0.9 + (s == 0 ? 0 : Math.PI));
            double guard = Math.max(crouch, 0);
            out.rotate(GlyphidSkeleton.ARM_UPPER + s, 0, 1, 0, Math.toRadians((10.0 - 14.0 * guard) * side));
            out.rotate(GlyphidSkeleton.ARM_UPPER + s, 1, 0, 0, Math.toRadians(35.0 + 14.0 * swing - 25.0 * fly - 18.0 * guard));
            out.rotate(GlyphidSkeleton.ARM_MID + s, 1, 0, 0, Math.toRadians(-75.0 - 12.0 * lag + 45.0 * fly - 25.0 * guard));
            out.rotate(GlyphidSkeleton.ARM_LOWER + s, 1, 0, 0, Math.toRadians(90.0 + 16.0 * lag + 25.0 * fly + 20.0 * guard));
        }
        out.rotate(GlyphidSkeleton.ABDOMEN, 0, 1, 0, Math.toRadians(4.0 * stride * ground * Math.sin(wave)));
        out.rotate(GlyphidSkeleton.ABDOMEN, 1, 0, 0,
                Math.toRadians(3.0 * effort * Math.cos(2 * wave - 0.8) - 14.0 * fly - 12.0 * crouch));
        out.rotate(GlyphidSkeleton.MANDIBLES, 1, 0, 0, Math.toRadians(-2.5 * stride * ground + 12.0 * crouch));
    }

    /** Foot of {@code leg} in level mesh space: alternating tripods (front + hind of one side with the other side's middle). */
    static Vector3d foot(Vector3d out, int leg, double phase, double stride, double turn) {
        boolean second = (leg < 3) == (leg % 3 == 1);
        double p = phase + (second ? 0.5 : 0);
        p -= Math.floor(p);
        double along, up = 0;
        if (p < DUTY) {
            along = 1 - 2 * p / DUTY;
        } else {
            double w = Math.PI * (p - DUTY) / (1 - DUTY);
            along = -Math.cos(w);
            up = Math.sin(w) * FOOT_LIFT * Math.min(1, 2 * Math.max(Math.abs(stride), Math.abs(turn)));
        }
        double side = leg < 3 ? 1 : -1, yaw = Math.toRadians(yaw(leg));
        out.set(side * STANCE_REACH * Math.cos(yaw), HUB_Y + STANCE_HEIGHT + up, -side * STANCE_REACH * Math.sin(yaw));
        out.rotateY(-along * turn * Math.toRadians(TURN));
        out.z += along * stride * SWEEP;
        if (row(leg) == 2) {
            out.z += HIND_SHIFT * Math.abs(stride);
        }
        return out;
    }

    /** 0 front .. 2 hind. */
    private static int row(int leg) {
        return leg < 3 ? leg : 5 - leg;
    }

    /** Stance yaw of a leg, degrees. */
    static double yaw(int leg) {
        return leg < 3 ? leg * 30.0 - 15.0 : (leg - 3) * 30.0 - 45.0;
    }

    /** Two-bone IK from the hub to {@code foot}, eased to the flying tuck. */
    private static void leg(Joints out, int leg, Vector3d foot, double fly) {
        double side = leg < 3 ? 1 : -1;
        double yaw = side * Math.atan2(-foot.z, side * foot.x);
        double reach = Math.hypot(foot.x, foot.z);
        double d = Math.min(Math.max(Math.hypot(reach, foot.y), 0.25), UPPER + LOWER - 1.0e-4);
        double lift = Math.atan2(foot.y, reach) + Math.acos((UPPER * UPPER + d * d - LOWER * LOWER) / (2 * UPPER * d));
        double bend = Math.acos((UPPER * UPPER + LOWER * LOWER - d * d) / (2 * UPPER * LOWER)) - Math.PI;
        if (fly > 0) {
            int row = row(leg);
            yaw += (Math.toRadians(yaw(leg) + side * (row * 16.0 - 6.0)) - yaw) * fly;
            lift += (Math.toRadians(24.0 - 6.0 * row) - lift) * fly;
            bend += (Math.toRadians(-118.0 + 14.0 * row) - bend) * fly;
        }
        out.rotate(GlyphidSkeleton.LEG_UPPER + leg, 0, 1, 0, yaw);
        out.rotate(GlyphidSkeleton.LEG_UPPER + leg, 0, 0, 1, side * lift);
        out.rotate(GlyphidSkeleton.LEG_LOWER + leg, 0, 0, 1, side * bend);
    }

    /** Breathing and restless claws. @param t 0..{@link #IDLE_SECONDS} */
    public static void idle(Joints out, double t, double weight) {
        double wave = TAU * t / IDLE_SECONDS;
        for (int s = 0; s < 2; s++) {
            double w = wave + s * 2.1;
            out.rotate(GlyphidSkeleton.ARM_UPPER + s, 1, 0, 0, Math.toRadians(3.0 * weight * Math.sin(w)));
            out.rotate(GlyphidSkeleton.ARM_MID + s, 1, 0, 0, Math.toRadians(4.0 * weight * Math.sin(w - 0.7)));
            out.rotate(GlyphidSkeleton.ARM_LOWER + s, 1, 0, 0, Math.toRadians(6.0 * weight * Math.sin(2 * w - 1.2)));
        }
        out.rotate(GlyphidSkeleton.ABDOMEN, 1, 0, 0, Math.toRadians(2.5 * weight * Math.sin(2 * wave)));
        out.rotate(GlyphidSkeleton.MANDIBLES, 0, 1, 0, Math.toRadians(5.0 * weight * Math.sin(wave + 0.5)));
    }

    /** Claws cock, stab, recover; the head rolls into the bite. @param t attack swing 0..1 */
    public static void bite(Joints out, double t) {
        for (int s = 0; s < 2; s++) {
            double at = t - s * 0.07;
            double cock = pulse(at, 0.0, 0.14, 0.32), stab = pulse(at, 0.14, 0.34, 0.9);
            out.rotate(GlyphidSkeleton.ARM_UPPER + s, 1, 0, 0, Math.toRadians(-16.0 * cock - 14.0 * stab));
            out.rotate(GlyphidSkeleton.ARM_MID + s, 1, 0, 0, Math.toRadians(-22.0 * cock + 48.0 * stab));
            out.rotate(GlyphidSkeleton.ARM_LOWER + s, 1, 0, 0, Math.toRadians(28.0 * cock - 42.0 * stab));
        }
        out.rotate(GlyphidSkeleton.MANDIBLES, 0, 0, 1, Math.toRadians(30.0 * Math.sin(Math.PI * t)));
    }

    /** Struck part recoils; {@link GlyphidAnatomy.Part#CENTER} = {@code crouch} of {@link #locomotion}. @param x about -0.4..1 */
    public static void flinch(Joints out, GlyphidAnatomy.Part part, double x) {
        switch (part) {
            case CENTER -> {
            }
            case BACK -> {
                out.rotate(GlyphidSkeleton.ABDOMEN, 0, 1, 0, Math.toRadians(9.0 * x));
                out.rotate(GlyphidSkeleton.ABDOMEN, 1, 0, 0, Math.toRadians(-20.0 * x));
            }
            case MANDIBLES -> out.rotate(GlyphidSkeleton.MANDIBLES, 1, 0, 0, Math.toRadians(-28.0 * x));
            case ARM_L, ARM_R -> {
                int s = part.ordinal() - GlyphidAnatomy.Part.ARM_L.ordinal();
                out.rotate(GlyphidSkeleton.ARM_UPPER + s, 1, 0, 0, Math.toRadians(-40.0 * x));
                out.rotate(GlyphidSkeleton.ARM_MID + s, 1, 0, 0, Math.toRadians(-35.0 * x));
                out.rotate(GlyphidSkeleton.ARM_LOWER + s, 1, 0, 0, Math.toRadians(45.0 * x));
            }
            case WING_L, WING_R -> {
                int s = part.ordinal() - GlyphidAnatomy.Part.WING_L.ordinal();
                out.rotate(GlyphidSkeleton.WING + s, 0, 0, 1, Math.toRadians((s == 0 ? -30.0 : 30.0) * x));
            }
            default -> {
                int leg = part.ordinal() - GlyphidAnatomy.Part.LEG_L0.ordinal();
                double side = leg < 3 ? 1 : -1;
                out.rotate(GlyphidSkeleton.LEG_UPPER + leg, 0, 0, 1, Math.toRadians(32.0 * x * side));
                out.rotate(GlyphidSkeleton.LEG_LOWER + leg, 0, 0, 1, Math.toRadians(-45.0 * x * side));
            }
        }
    }

    /**
     * Wing node angles, radians, left side: yaw, flap, twist, tip flex.
     *
     * @param open 0 folded over the abdomen .. 1 full beat
     * @param beat turns
     */
    public static float[] wing(boolean hind, double open, double beat, float[] out) {
        double wave = Math.PI * 2 * (beat - (hind ? 0.12 : 0)), k = open * open * (3 - 2 * open);
        // Folded pairs lie at different angles: coplanar sheets fight for depth.
        out[0] = (float) Math.toRadians(hind ? 86 - 62 * k : 80 - 86 * k);
        out[1] = (float) Math.toRadians((hind ? 1 : 3) * (1 - k) + (14 + 46 * Math.sin(wave)) * k);
        out[2] = (float) Math.toRadians(8 * (1 - k) + 26 * Math.cos(wave) * k);
        out[3] = (float) Math.toRadians(18 * Math.sin(wave - 1.1) * k);
        return out;
    }

    /** Wings at mid stroke, for the hit boxes. */
    public static void wings(Joints out, double open) {
        float[] w = wing(false, open, 0, new float[4]);
        for (int s = 0; s < 2; s++) {
            float side = s == 0 ? 1 : -1;
            out.rotate(GlyphidSkeleton.WING + s, 0, 1, 0, w[0] * side);
            out.rotate(GlyphidSkeleton.WING + s, 0, 0, 1, w[1] * side);
        }
    }

    /** 0 at {@code a}, 1 at {@code b}, 0 at {@code c}, smooth. */
    private static double pulse(double t, double a, double b, double c) {
        double u = t <= a || t >= c ? 0 : t < b ? (t - a) / (b - a) : (c - t) / (c - b);
        return u * u * (3 - 2 * u);
    }

    /** {@link Joints} -> node transform per body, mesh space (as {@link GlyphidSkeleton.Part#rest}). */
    public static final class Pose implements Joints {

        private static final int[] PARENT = new int[GlyphidSkeleton.BODIES];

        static {
            java.util.Arrays.fill(PARENT, -1);
            for (int i = 0; i < 6; i++) {
                PARENT[GlyphidSkeleton.LEG_LOWER + i] = GlyphidSkeleton.LEG_UPPER + i;
            }
            for (int s = 0; s < 2; s++) {
                PARENT[GlyphidSkeleton.ARM_MID + s] = GlyphidSkeleton.ARM_UPPER + s;
                PARENT[GlyphidSkeleton.ARM_LOWER + s] = GlyphidSkeleton.ARM_MID + s;
            }
        }

        private final Quaterniond[] local = new Quaterniond[GlyphidSkeleton.BODIES];
        private final Matrix4d root = new Matrix4d();
        private final Matrix4d[] out = new Matrix4d[GlyphidSkeleton.BODIES];

        public Pose() {
            for (int i = 0; i < GlyphidSkeleton.BODIES; i++) {
                local[i] = new Quaterniond();
                out[i] = new Matrix4d();
            }
        }

        public Pose clear() {
            for (Quaterniond q : local) {
                q.identity();
            }
            root.identity();
            return this;
        }

        @Override
        public void rotate(int body, float ax, float ay, float az, double radians) {
            local[body].rotateAxis(radians, ax, ay, az);
        }

        @Override
        public void root(Vector3d translation, Quaterniond rotation) {
            root.translationRotate(translation.x, translation.y, translation.z, rotation);
        }

        /** Overwritten by the next call. */
        public Matrix4d[] resolve() {
            // Parents precede children in body order.
            for (int i = 0; i < GlyphidSkeleton.BODIES; i++) {
                Vector3d pivot = GlyphidSkeleton.PARTS[i].pivot();
                out[i].set(PARENT[i] < 0 ? root : out[PARENT[i]]).translate(pivot).rotate(local[i])
                        .translate(-pivot.x, -pivot.y, -pivot.z);
            }
            return out;
        }
    }
}
