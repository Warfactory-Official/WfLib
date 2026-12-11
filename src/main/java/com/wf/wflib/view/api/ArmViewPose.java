package com.wf.wflib.view.api;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * First-person player arm solve ({@link PlayerArms} model): shoulder = {@link #SHOULDER} from the eye; joints upper (shoulder) -> lower (elbow, forearm + fist rigid) -> fist end = wrist goal. Joint frames: +Y down the bone;
 * hanging rest = Rz(pi) in view space. Not thread-safe (scratch).
 */
public final class ArmViewPose {
    /**
     * Right shoulder joint from the eye, view space, m (left: x mirrored). Vanilla arm pivot (0.29, -0.33, 0) FORBIDDEN:
     * wide + low => grip 0.30 m off, arm line inward-up, elbow either across the chest (hand axis) or under the fist,
     * forearm vertical (pole). Set back = shoulder rolled behind the cheek weld. Square: hands without a shouldered
     * gun, pistols; shouldered gun => {@link #stance}.
     */
    public static final Vector3fc SHOULDER = new Vector3f(0.18F, -0.20F, 0.13F);
    /**
     * Shouldered gun, bladed: firing side back (reach 0.30 -> 0.46 m, forearm off the bore 44 -> 32 deg), support side
     * forward (grip out of reach: 123 -> 96 arms slide the shoulder). Body geometry: one gun's problem => its grips /
     * hint, never here; change gated by MA {@code ArmGateTest}. Further forward => support forearm steep, tucked.
     */
    private static final Vector3fc STANCE_RIGHT_HIP = new Vector3f(0.16F, -0.20F, 0.30F),
            STANCE_RIGHT_ADS = new Vector3f(0.11F, -0.18F, 0.32F), STANCE_LEFT_HIP = new Vector3f(-0.18F, -0.20F, 0.10F),
            STANCE_LEFT_ADS = new Vector3f(-0.18F, -0.20F, 0.08F);
    /** Fraction of full reach the solver bends to; past it the shoulder slides toward the wrist (arm keeps length). */
    public static final float MAX_REACH = 0.995F;
    /** Reach for an arm held out straight: ~1.4 degrees at the elbow (MAX_REACH leaves ~11), still a defined hinge. */
    public static final float LOCKED = 0.9999F;
    /** Natural elbow direction, view space: seeds the elbow and leads it where the hand axis is inconclusive. */
    public static final Vector3fc RIGHT_POLE = new Vector3f(0.6F, -1, 0.2F);
    public static final Vector3fc LEFT_POLE = new Vector3f(-0.6F, -1, 0.2F);
    /** s: {@link Bend} time constant, error >= {@link #BEND_LOCK}. */
    static final float BEND_TAU = 0.05F;
    /** s: {@link Bend} time constant, error <= {@link #BEND_LOCK} / 2. Bob / recoil leave a held elbow in space. */
    static final float BEND_RELAX_TAU = 1;
    static final float BEND_LOCK = (float) Math.toRadians(30);
    /** rad/s: {@link Bend} turn cap; uncapped => elbow whips round where the hand axis sweeps through the arm line. */
    static final float BEND_SPEED = (float) Math.toRadians(600);
    /**
     * rad: elbow range about the arm line from {@code pole}, toward the body / away from it. TACZ forearms run down the
     * bore => hand axis puts the right elbow across the chest (p90 ~70 deg inward of straight down at {@link #SHOULDER}).
     */
    public static final float ELBOW_IN = ArmLimits.DEFAULT.elbowIn(), ELBOW_OUT = ArmLimits.DEFAULT.elbowOut();
    /** sin of the least hand +Y tilt off the arm line that steers the elbow; below => held (straight arm: tilt = noise). */
    static final float HAND_AXIS_MIN = (float) Math.sin(Math.toRadians(3));
    /** rad: hinted solve, hand-axis elbow range either side of the hint. */
    public static final float HINT_CONE = (float) Math.toRadians(30);
    /** sin of the hand +Y tilt off the arm line that fully steers a hinted elbow; ramp from {@link #HAND_AXIS_MIN}. */
    static final float HINT_AXIS_FULL = (float) Math.sin(Math.toRadians(10));
    /** rad: either side of the out-of-range midpoint where the elbow keeps its bound (no flapping across it). */
    static final float ELBOW_HOLD = (float) Math.toRadians(45);

    /** rad: {@link #reroot} elbow flexion range (0 = straight). */
    static final float REROOT_BEND = (float) Math.toRadians(10), REROOT_FLEX = (float) Math.toRadians(145);

    private static final Vector3fc ARM_AXIS = new Vector3f(0, 1, 0);
    private static final Quaternionfc REST = new Quaternionf().rotationZ((float) Math.PI);

    private static final Vector3f DIR = new Vector3f();
    private static final Vector3f PERP = new Vector3f();
    private static final Vector3f T = new Vector3f();
    private static final Vector3f FOREARM = new Vector3f();
    private static final Vector3f UPPER = new Vector3f();
    private static final Vector3f OUT = new Vector3f();
    private static final Vector3f HINGE = new Vector3f();
    private static final Vector3f PREV = new Vector3f();
    private static final Vector3f LAT = new Vector3f();
    private static final Quaternionf Q = new Quaternionf();
    private static final Quaternionf LOWER_Q = new Quaternionf();

    private ArmViewPose() { }

    /**
     * One arm's elbow direction across frames: turns about the arm line toward the hand-axis elbow at
     * {@code c (1 - exp(-dt / tau))}, c = hand-axis confidence, tau {@link #BEND_RELAX_TAU} -> {@link #BEND_TAU} with
     * the error, at most {@link #BEND_SPEED}. Inconclusive hand axis => elbow held, never a one-frame side switch.
     */
    public static final class Bend {
        private final Vector3f dir = new Vector3f();
        private boolean set;
        private ArmLimits limits = ArmLimits.DEFAULT;

        public void reset() {
            set = false;
        }

        /** Arms trade hands, x mirrored: elbow directions exchanged, x negated; limits kept. */
        public static void swapMirrored(Bend a, Bend b) {
            float x = a.dir.x, y = a.dir.y, z = a.dir.z;
            boolean set = a.set;
            a.dir.set(-b.dir.x, b.dir.y, b.dir.z);
            a.set = b.set;
            b.dir.set(-x, y, z);
            b.set = set;
        }

        /** Elbow range of this arm from the next solve; null => {@link ArmLimits#DEFAULT}. */
        public void limits(@Nullable ArmLimits l) {
            limits = l == null ? ArmLimits.DEFAULT : l;
        }
    }

    /** rad between {@code hand} +Y and the forearm ({@code lower} +Y); 0 without {@code hand}. */
    public static float swing(@Nullable Quaternionfc hand, Matrix4f lower) {
        if (hand == null) return 0;
        return hand.transform(T.set(ARM_AXIS)).angle(lower.getColumn(1, FOREARM).normalize());
    }

    /** Shoulder joint of a shouldered gun, hip -> ADS by {@code ads}. */
    public static Vector3f stance(boolean left, float ads, Vector3f out) {
        return (left ? STANCE_LEFT_HIP : STANCE_RIGHT_HIP).lerp(left ? STANCE_LEFT_ADS : STANCE_RIGHT_ADS, ads, out);
    }

    /** {@link #SHOULDER} of one side. */
    public static Vector3f shoulder(boolean left, Vector3f out) {
        return out.set(SHOULDER).mul(left ? -1 : 1, 1, 1);
    }

    /**
     * Hand frame from what the hand should do: +Y along {@code along} (forearm -> fist), +X toward {@code palm} (made
     * square to it): the right fist's palm ({@code player_arms.glb}: right +X palm, -X back, -Z thumb, +Z pinky; left
     * mirrored, palm -X, so pass the negated palm for it).
     */
    public static Quaternionf handFrame(Vector3fc along, Vector3fc palm, Quaternionf out) {
        Vector3f y = new Vector3f(along).normalize();
        Vector3f x = new Vector3f(palm).fma(-palm.dot(y), y).normalize();
        Vector3f z = new Vector3f(x).cross(y);
        return out.setFromNormalized(new Matrix3f(x, y, z));
    }

    /** Hand frame without authored orientation: arm +Y from the shoulder toward the wrist, minimal swing from rest. */
    public static Quaternionf towardWrist(Vector3fc wrist, Vector3fc shoulder, Quaternionf out) {
        DIR.set(wrist).sub(shoulder);
        if (DIR.lengthSquared() < 1e-10F) return out.set(REST);
        return out.set(REST).premul(Q.rotationTo(REST.transform(T.set(ARM_AXIS)), DIR.normalize()));
    }

    /**
     * Solves one arm to the fist end {@code wrist}. {@code hand}: hand frame (+Y forearm -> fist) or null. Elbow toward
     * where the forearm would lie along the hand's +Y, angle about the arm line from {@code pole} clamped to
     * [-{@link #ELBOW_IN}, {@link #ELBOW_OUT}]: from {@code pole} (or the held {@link Bend}) turned that way by
     * c x the angle between, c = |guess off the arm line| / elbow offset, clamped to 1; c = 1 toward {@code pole} without
     * {@code hand}; hand +Y within {@link #HAND_AXIS_MIN} of the arm line => held. Both bones = hinge frames: +Y along the bone, +Z elbow-out, +X = bend-plane normal shared across
     * the elbow (pack hand roll never reaches the upper arm). {@code shoulder} is rewritten when the wrist is out of
     * reach, or nearer than {@code minReach} x arm length (shoulder slides back along the arm line instead of the elbow
     * folding). Joint frames out: {@code upper} at the
     * shoulder, {@code lower} at {@code elbow}. Returns forearm twist, rad: {@code hand} swung minimally onto the forearm,
     * about +Y from {@code lower}; 0 without {@code hand} ({@link PlayerArms#pose}).
     */
    public static float solve(Vector3fc wrist, @Nullable Quaternionfc hand, Vector3f shoulder, Vector3fc pole,
                      PlayerArms.Lengths lengths, Matrix4f upper, Matrix4f lower, Vector3f elbow) {
        return solve(wrist, hand, shoulder, pole, lengths, 0, upper, lower, elbow);
    }

    public static float solve(Vector3fc wrist, @Nullable Quaternionfc hand, Vector3f shoulder, Vector3fc pole,
                      PlayerArms.Lengths lengths, float minReach, Matrix4f upper, Matrix4f lower, Vector3f elbow) {
        return solve(wrist, hand, shoulder, pole, lengths, minReach, null, 0, upper, lower, elbow);
    }

    /** {@code bend}: this arm's elbow direction state, {@code dt} s since its last solve; null => unsmoothed. */
    public static float solve(Vector3fc wrist, @Nullable Quaternionfc hand, Vector3f shoulder, Vector3fc pole,
                      PlayerArms.Lengths lengths, float minReach, @Nullable Bend state, float dt, Matrix4f upper,
                      Matrix4f lower, Vector3f elbow) {
        return solve(wrist, hand, shoulder, pole, lengths, minReach, MAX_REACH, state, dt, upper, lower, elbow);
    }

    /**
     * {@code maxReach}: share of full length the arm may straighten to ({@link #MAX_REACH} by default); an arm held
     * out locked (an artefact on the palm) passes {@link #LOCKED}, its elbow then left by the pole alone.
     */
    public static float solve(Vector3fc wrist, @Nullable Quaternionfc hand, Vector3f shoulder, Vector3fc pole,
                      PlayerArms.Lengths lengths, float minReach, float maxReach, @Nullable Bend state, float dt,
                      Matrix4f upper, Matrix4f lower, Vector3f elbow) {
        return solve(wrist, hand, shoulder, pole, false, lengths, minReach, maxReach, state, dt, upper, lower, elbow);
    }

    /**
     * {@code hinted}: {@code pole} = authored elbow direction; hand-axis elbow within +-{@link #HINT_CONE} of it,
     * continuous in hand axis ({@link #hintTarget}), inconclusive => toward it (unhinted: held).
     */
    public static float solve(Vector3fc wrist, @Nullable Quaternionfc hand, Vector3f shoulder, Vector3fc pole,
                      boolean hinted, PlayerArms.Lengths lengths, float minReach, float maxReach, @Nullable Bend state,
                      float dt, Matrix4f upper, Matrix4f lower, Vector3f elbow) {
        float l1 = lengths.upper(), l2 = lengths.forearm();
        DIR.set(wrist).sub(shoulder);
        float d = DIR.length();
        if (d < 1e-6F) DIR.set(0, 0, -1); else DIR.div(d);
        float reach = Math.clamp(d, Math.max(Math.abs(l1 - l2) + 1e-4F, (l1 + l2) * minReach),
                (l1 + l2) * maxReach);
        if (reach != d) shoulder.set(wrist).fma(-reach, DIR);
        float along = (l1 * l1 - l2 * l2 + reach * reach) / (2 * reach);
        float bend = (float) Math.sqrt(Math.max(l1 * l1 - along * along, 0));
        PERP.set(pole).fma(-pole.dot(DIR), DIR);
        if (PERP.lengthSquared() < 1e-10F) PERP.set(DIR.y, -DIR.x, 0);
        PERP.normalize();
        LAT.set(PERP).cross(DIR).mul(pole.x() < 0 ? -1 : 1);
        // guess/pole blend FORBIDDEN: opposed => cancels through the arm line => one-frame flip
        float rate = 1;
        boolean held = state != null && state.set;
        float from = 0;
        if (held) {
            PREV.set(state.dir).fma(-state.dir.dot(DIR), DIR);
            if (PREV.lengthSquared() > 1e-10F) from = (float) Math.atan2(PREV.dot(LAT), PREV.dot(PERP));
        }
        float to = 0;
        if (hand != null) {
            hand.transform(T.set(ARM_AXIS)).mul(-l2).add(wrist).sub(shoulder);
            T.fma(-T.dot(DIR), DIR);
            float guess = T.length();
            if (guess > l2 * HAND_AXIS_MIN) {
                rate *= Math.min(1, guess / Math.max(bend, 1e-6F));
                to = (float) Math.atan2(T.dot(LAT), T.dot(PERP));
            } else if (!hinted) {
                rate = 0;
                to = from;
            }
            if (hinted) to = hintTarget(to, guess / l2);
        }
        // outside the range => nearer bound, held side within ELBOW_HOLD of the far point; elbow goes round through
        // the range, never across the body. Held side alone => parks on a bound the guess has left (hk416 inspect)
        ArmLimits limits = state == null ? ArmLimits.DEFAULT : state.limits;
        float in = limits.elbowIn(), out = limits.elbowOut();
        if (!hinted && (to < -in || to > out)) {
            float far = (out + 2 * (float) Math.PI - in) / 2;
            float past = (to < -in ? to + 2 * (float) Math.PI : to) - far;
            to = Math.abs(past) < ELBOW_HOLD ? (Math.abs(from + in) < Math.abs(from - out) ? -in : out)
                    : past > 0 ? -in : out;
        }
        if (held) {
            float lock = Math.clamp(2 * Math.abs(to - from) / BEND_LOCK - 1, 0, 1);
            rate *= 1 - (float) Math.exp(-dt / (BEND_RELAX_TAU + (BEND_TAU - BEND_RELAX_TAU) * lock * lock * (3 - 2 * lock)));
        }
        float turn = (to - from) * rate;
        if (held) turn = Math.clamp(turn, -BEND_SPEED * dt, BEND_SPEED * dt);
        float angle = from + turn;
        PERP.mul((float) Math.cos(angle)).fma((float) Math.sin(angle), LAT);
        if (state != null) {
            state.dir.set(PERP);
            state.set = true;
        }
        elbow.set(shoulder).fma(along, DIR).fma(bend, PERP);
        FOREARM.set(wrist).sub(elbow).normalize();
        UPPER.set(elbow).sub(shoulder).normalize();
        OUT.set(PERP).mul(along / l1).fma(-bend / l1, DIR);
        HINGE.set(UPPER).cross(OUT);
        upper.set(HINGE.x, HINGE.y, HINGE.z, 0, UPPER.x, UPPER.y, UPPER.z, 0, OUT.x, OUT.y, OUT.z, 0,
                shoulder.x(), shoulder.y(), shoulder.z(), 1);
        OUT.set(HINGE).cross(FOREARM);
        lower.set(HINGE.x, HINGE.y, HINGE.z, 0, FOREARM.x, FOREARM.y, FOREARM.z, 0, OUT.x, OUT.y, OUT.z, 0,
                elbow.x, elbow.y, elbow.z, 1);
        if (hand == null) return 0;
        LOWER_Q.set(hand).premul(Q.rotationTo(hand.transform(T.set(ARM_AXIS)), FOREARM));
        LOWER_Q.transform(T.set(1, 0, 0));
        return (float) Math.atan2(OUT.set(HINGE).cross(T).dot(FOREARM), HINGE.dot(T));
    }

    /**
     * Solved arm ({@code upper}, {@code lower} of {@link #solve}) re-rooted toward {@code toward}: forearm + fist
     * ({@code lower}, twist) and hinge kept; upper arm swung in the bend plane (elbow flexion only) toward it, flexion
     * clamped to [{@link #REROOT_BEND}, {@link #REROOT_FLEX}]; {@code shoulder} rewritten (elbow - upper length along
     * the upper arm). Hinge turned FORBIDDEN: forearm roll changes => fist turned up to 180 deg about the fixed wrist;
     * reversed => elbow bent backwards (289 of 6136 arm traces at pitch 80, shotgun tube loads).
     */
    public static void reroot(Vector3fc toward, PlayerArms.Lengths lengths, Vector3f shoulder, Matrix4f upper,
                              Matrix4fc lower) {
        lower.getTranslation(PREV);
        lower.getColumn(1, FOREARM).normalize();
        upper.getColumn(0, HINGE).normalize();
        // bend plane: F, LAT = H x F; solved upper arm U0 . LAT = sin(flexion) > 0
        LAT.set(HINGE).cross(FOREARM);
        UPPER.set(PREV).sub(toward);
        float f = UPPER.dot(FOREARM), l = UPPER.dot(LAT);
        float flex = (float) Math.atan2(l, f);
        if (UPPER.lengthSquared() < 1e-10F || l * l + f * f < 1e-10F) {
            upper.getColumn(1, UPPER);
            flex = (float) Math.atan2(UPPER.dot(LAT), UPPER.dot(FOREARM));
        }
        flex = Math.clamp(flex, REROOT_BEND, REROOT_FLEX);
        UPPER.set(FOREARM).mul((float) Math.cos(flex)).fma((float) Math.sin(flex), LAT);
        shoulder.set(PREV).fma(-lengths.upper(), UPPER);
        HINGE.cross(UPPER, OUT);
        upper.set(HINGE.x, HINGE.y, HINGE.z, 0, UPPER.x, UPPER.y, UPPER.z, 0, OUT.x, OUT.y, OUT.z, 0,
                shoulder.x(), shoulder.y(), shoulder.z(), 1);
    }

    /**
     * Hand-axis elbow {@code to} about the arm line from the hint, {@code tilt} = sin hand +Y off the arm line ->
     * hinted target. Near the arm line direction = noise (KS-23 hip: 3.4 deg, step at {@link #HAND_AXIS_MIN} => 30 deg
     * elbow swing on walk bob). Past 90 deg back to the hint: bound flip +-{@link #HINT_CONE} => 22 cm swing at ADS.
     */
    private static float hintTarget(float to, float tilt) {
        float a = Math.abs(to), half = (float) Math.PI / 2;
        float t = Math.clamp((tilt - HAND_AXIS_MIN) / (HINT_AXIS_FULL - HAND_AXIS_MIN), 0, 1);
        return Math.copySign(a <= half ? Math.min(a, HINT_CONE) : HINT_CONE * (2 - a / half), to) * t * t * (3 - 2 * t);
    }
}
