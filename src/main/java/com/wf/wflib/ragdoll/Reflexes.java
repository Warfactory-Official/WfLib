package com.wf.wflib.ragdoll;

import com.wf.wflib.ragdoll.api.sim.Ragdoll;
import com.wf.wflib.ragdoll.api.sim.Skeleton;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/** Conscious body: joint targets + strength per tick, {@link Ragdoll#muscle}. Torques act between bodies: never lifts or steers the fall. */
final class Reflexes {

    enum Act {LIMP, FLAIL, BRACE, CURL, REST}

    /** Order of {@link Skeleton#joints}. */
    private static final int WAIST = 0, NECK = 1, R_SHOULDER = 2, R_ELBOW = 3, L_SHOULDER = 4, L_ELBOW = 5, R_HIP = 6, R_KNEE = 7,
            L_HIP = 8, L_KNEE = 9, JOINTS = 10;
    /** N m / rad at full effort. */
    private static final double[] STRENGTH = {150, 40, 60, 30, 60, 30, 120, 60, 120, 60};
    /** Ticks before the first reaction to a hit. */
    private static final int REACTION = 3;
    private static final double GRAVITY = 9.81, EASE = 0.35;
    private static final double LYING = 0.55, HIGH = 2.2, BRACE_TIME = 0.45, TUMBLING = 1.5;
    /** Falling faster than this, m/s: cover up instead of reaching. */
    private static final double HARD = 5.0;
    /** Stiff legs topple the body like a plank, head last and fastest. */
    private static final double LEGS_BUCKLE = 0.1;
    private static final double ARMS_CATCH = 6.0, NECK_HOLD = 3.0;
    private static final double PEDAL = Math.toRadians(32);

    private final double[] x = new double[JOINTS], z = new double[JOINTS], effort = new double[JOINTS];
    private final double[] tx = new double[JOINTS], tz = new double[JOINTS];
    private int age, wound = -1;
    private boolean set;

    /** @param body hit body, -1 none (blast) */
    void hit(int body) {
        age = 0;
        if (body >= 0) {
            wound = body;
        }
    }

    /** Saw the fall coming. */
    void alert() {
        age = REACTION;
    }

    /** @param clearance chest height over the ground below, m */
    Act tick(Ragdoll sim, double clearance) {
        double[] v = new double[3];
        sim.drift(v);
        double speed = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        double drop = Math.max(clearance - LYING, 0);
        double land = (v[1] + Math.sqrt(v[1] * v[1] + 2 * GRAVITY * drop)) / GRAVITY;
        Act act = age++ < REACTION ? Act.LIMP
                : clearance > HIGH && land > BRACE_TIME ? Act.FLAIL
                : clearance > LYING ? -v[1] > HARD ? Act.CURL : Act.BRACE
                : speed > TUMBLING ? Act.CURL : Act.REST;
        double effortNow = switch (act) {
            case LIMP -> 0.02;
            case FLAIL -> 0.6;
            case BRACE -> 1.0;
            case CURL -> 0.7;
            case REST -> 0.12;
        };
        switch (act) {
            case LIMP -> relaxed(sim);
            case FLAIL -> flail();
            case BRACE -> brace(sim, v);
            case CURL -> curl();
            case REST -> rest(sim);
        }
        boolean falling = clearance > LYING && (act == Act.BRACE || act == Act.CURL);
        for (int j = 0; j < JOINTS; j++) {
            double k = set ? EASE : 1;
            x[j] += (Math.toRadians(tx[j]) - x[j]) * k;
            z[j] += (Math.toRadians(tz[j]) - z[j]) * k;
            effort[j] += (effortNow - effort[j]) * k;
            sim.muscle(j, x[j], z[j], Math.max(STRENGTH[j] * effort[j] * (falling ? share(j, act) : 1), sim.skeleton.joints[j].tone()));
        }
        set = true;
        return act;
    }

    private static double share(int j, Act act) {
        return j >= R_HIP ? LEGS_BUCKLE : j >= R_SHOULDER ? ARMS_CATCH : j == NECK && act == Act.BRACE ? NECK_HOLD : 1;
    }

    private void joint(int j, double sx, double sz) {
        tx[j] = sx;
        tz[j] = sz;
    }

    private void relaxed(Ragdoll sim) {
        for (int j = 0; j < JOINTS; j++) {
            joint(j, Math.toDegrees(sim.skeleton.joints[j].restX()), Math.toDegrees(sim.skeleton.joints[j].restZ()));
        }
    }

    private void flail() {
        double s = Math.sin(age * PEDAL), c = Math.cos(age * PEDAL);
        joint(WAIST, 5, 0);
        joint(NECK, 10, 0);
        joint(R_SHOULDER, -60 + 60 * s, 70);
        joint(L_SHOULDER, -60 - 60 * s, -70);
        joint(R_ELBOW, -35 + 20 * c, 0);
        joint(L_ELBOW, -35 - 20 * c, 0);
        joint(R_HIP, -35 - 30 * s, 10);
        joint(L_HIP, -35 + 30 * s, -10);
        joint(R_KNEE, 50 + 25 * c, 0);
        joint(L_KNEE, 50 - 25 * c, 0);
    }

    /** Arms toward the side that lands, head away from it. */
    private void brace(Ragdoll sim, double[] v) {
        double[] f = axis(sim, 0, 0, -1), up = axis(sim, 0, -1, 0);
        double ahead = f[0] * v[0] + f[2] * v[2] - 2 * f[1] - up[1] * 0.2;
        if (ahead > 0) {
            joint(WAIST, 0, 0);
            joint(NECK, -35, 0);
            joint(R_SHOULDER, -85, 15);
            joint(L_SHOULDER, -85, -15);
            joint(R_ELBOW, -15, 0);
            joint(L_ELBOW, -15, 0);
            joint(R_HIP, -60, 8);
            joint(L_HIP, -60, -8);
            joint(R_KNEE, 100, 0);
            joint(L_KNEE, 100, 0);
        } else {
            joint(WAIST, 40, 0);
            joint(NECK, 45, 0);
            joint(R_SHOULDER, 30, 35);
            joint(L_SHOULDER, 30, -35);
            joint(R_ELBOW, -30, 0);
            joint(L_ELBOW, -30, 0);
            joint(R_HIP, -60, 10);
            joint(L_HIP, -60, -10);
            joint(R_KNEE, 60, 0);
            joint(L_KNEE, 60, 0);
        }
    }

    private void curl() {
        joint(WAIST, 10, 0);
        joint(NECK, 40, 0);
        joint(R_SHOULDER, -110, 0);
        joint(L_SHOULDER, -110, 0);
        joint(R_ELBOW, -120, 0);
        joint(L_ELBOW, -120, 0);
        joint(R_HIP, -30, 5);
        joint(L_HIP, -30, -5);
        joint(R_KNEE, 95, 0);
        joint(L_KNEE, 95, 0);
    }

    /** The free hand goes to the wound; legs draw up to a hit leg. */
    private void rest(Ragdoll sim) {
        relaxed(sim);
        switch (wound) {
            case Skeleton.TORSO, Skeleton.CHEST -> {
                joint(R_SHOULDER, -40, -18);
                joint(R_ELBOW, wound == Skeleton.CHEST ? -115 : -80, 0);
            }
            case Skeleton.HEAD -> {
                joint(R_SHOULDER, -120, 0);
                joint(R_ELBOW, -120, 0);
            }
            case Skeleton.LEFT_ARM, Skeleton.LEFT_FOREARM -> {
                joint(R_SHOULDER, -60, -22);
                joint(R_ELBOW, -90, 0);
            }
            case Skeleton.RIGHT_ARM, Skeleton.RIGHT_FOREARM -> {
                joint(L_SHOULDER, -60, 22);
                joint(L_ELBOW, -90, 0);
            }
            case Skeleton.LEFT_LEG, Skeleton.LEFT_SHIN -> {
                joint(L_HIP, -85, 0);
                joint(L_KNEE, 90, 0);
                joint(L_SHOULDER, -50, 0);
                joint(L_ELBOW, -20, 0);
            }
            case Skeleton.RIGHT_LEG, Skeleton.RIGHT_SHIN -> {
                joint(R_HIP, -85, 0);
                joint(R_KNEE, 90, 0);
                joint(R_SHOULDER, -50, 0);
                joint(R_ELBOW, -20, 0);
            }
            default -> {
            }
        }
    }

    /** Chest axis in the world. */
    private static double[] axis(Ragdoll sim, double x, double y, double z) {
        int o = Skeleton.CHEST * 4;
        Vector3d a = new Quaterniond(sim.q[o], sim.q[o + 1], sim.q[o + 2], sim.q[o + 3])
                .transform(new Vector3d(x, y, z));
        return new double[]{a.x, a.y, a.z};
    }
}
