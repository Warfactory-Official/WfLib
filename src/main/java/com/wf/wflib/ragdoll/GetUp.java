package com.wf.wflib.ragdoll;

import com.wf.wflib.ragdoll.api.sim.Ragdoll;
import com.wf.wflib.ragdoll.api.sim.Skeleton;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.Arrays;

/**
 * Kinematic way from any lying pose into prone along the view or onto the feet, written into the sim: a hit on the way
 * hands the body back to physics as it is.
 */
final class GetUp {

    enum Route {
        /** Crown already along the view: over the side. */
        ROLL,
        /** On the back, feet along the view: sit up, squat, down on the hands. The face never turns away. */
        SIT,
        /** Face down, crown away from the view: turn on the knees. */
        PIVOT
    }

    /** Joint swings, deg, order of {@link Skeleton#joints}: sx then sz of right / left limbs mirrored. */
    private record Key(int ticks, double pitch, double roll, double turn, double waist, double neck,
                       double[] rightArm, double[] leftArm, double[] rightLeg, double[] leftLeg) {
        Key(int ticks, double pitch, double turn, double waist, double neck, double[] arm, double[] leg) {
            this(ticks, pitch, 0, turn, waist, neck, arm, arm, leg, leg);
        }
    }

    /** Limb: sx, outward sz of the upper joint, bend of the hinge. */
    private static double[] limb(double sx, double out, double bend) {
        return new double[]{sx, out, bend};
    }

    /** Trunk + legs measured off the AHF rig; arms by eye off the drawn unarmed prone. */
    private static final Key PRONE = new Key(9, 90, 1, 0, -20, limb(-22, 68, 0), limb(0, 5.7, 0));
    /** Entity ahead of the torso centre in {@link #PRONE}, blocks. */
    private static final double PRONE_LEAD = 0.12;

    /** The arm rolled over lies along the body: anywhere else it props the whole body up. */
    private static final double[] UNDER = limb(-5, 0, -8), OVER = limb(-60, -5, -70);
    /** Roll of the start kept. */
    private static final double AS_LYING = Double.NaN;
    private static final Key[] ROLL = {
            new Key(6, 90, AS_LYING, 0, 5, 10, OVER, UNDER, limb(-45, 3, 60), limb(-10, 3, 15)),
            new Key(8, 78, 90, 0.2, 5, 5, OVER, UNDER, limb(-70, 0, 80), limb(-15, 0, 20)),
            new Key(8, 80, 0.7, -5, -25, limb(-15, 25, -125), limb(5, 12, 10)),
            PRONE};
    private static final Key[] SIT = {
            new Key(11, -20, 0.2, 25, 15, limb(35, 20, -10), limb(-95, 8, 65)),
            new Key(9, 35, 0.6, 20, 0, limb(-60, 8, -20), limb(-110, 12, 130)),
            new Key(8, 72, 1, 5, -30, limb(-75, 8, -10), limb(-75, 6, 92)),
            PRONE};
    private static final Key[] PIVOT = {
            new Key(10, 72, 0.1, 5, -20, limb(-75, 8, -10), limb(-75, 6, 92)),
            new Key(8, 30, 0.55, 10, 0, limb(-35, 12, -30), limb(-45, 8, 108)),
            new Key(9, 72, 1, 5, -30, limb(-75, 8, -10), limb(-75, 6, 92)),
            PRONE};

    private static final Key STAND = new Key(10, 0, 1, 0, 0, limb(0, 4, 0), limb(0, 0, 0));
    private static final Key FOURS = new Key(8, 72, 0.8, 5, -20, limb(-75, 8, -10), limb(-75, 6, 92));
    /** One foot planted. */
    private static final Key HALF_KNEEL = new Key(9, 22, 0, 1, 8, 0, limb(-40, 8, -45), limb(-5, 8, -15),
            limb(-100, 5, 88), limb(-22, 3, 100));
    private static final Key[] ROLL_UP = {ROLL[0], ROLL[1], FOURS, HALF_KNEEL, STAND};
    private static final Key[] SIT_UP = {SIT[0], SIT[1], STAND};
    private static final Key[] PIVOT_UP = {PIVOT[0], PIVOT[1], HALF_KNEEL, STAND};

    private static final int[] TRUNK = {Skeleton.TORSO, Skeleton.CHEST, Skeleton.HEAD};
    /** Half width kept out of walls, > the standing box's; half height of the slice tested, clear of the floor lain on. */
    private static final double GIRTH = 0.301, BAND = 0.1;
    private static final int SETTLE = 8;
    /** View swung round on the way, deg/tick. */
    private static final double TURN_RATE = 10;
    private static final double FOLLOW = 0.4, FLOOR_FOLLOW = 0.3;
    /** Highest edge a limb is lifted onto, deepest floor looked for; m. */
    private static final double STEP = 0.55, DROP = 1.2;
    /** Contact weight falls off with height over the floor, m. */
    private static final double CONTACT = 0.03;
    /** Grip of a limb on its way: arms spreading out, the foot stepping. Planted, it drags the body along. */
    private static final double SWEEP = 0.05;
    /** Crown closer to vertical than this: already sitting up. */
    private static final double UPRIGHT = 0.8;
    /** Face this far below level still counts as on the side. */
    private static final double FACE_DOWN = -0.3;

    final Route route;
    private final Key[] keys;
    private final Skeleton skeleton;
    private final int total;
    private final boolean stand;
    private final double from;
    private final double side, lying;
    private double turn, floor;
    private int age;

    private final Quaterniond torso = new Quaterniond(), startTorso = new Quaterniond();
    private final Quaterniond[] rel, startRel;

    /** @param viewYaw deg, MC */
    GetUp(Ragdoll sim, double viewYaw, boolean stand) {
        this.stand = stand;
        skeleton = sim.skeleton;
        rel = new Quaterniond[skeleton.joints.length];
        startRel = new Quaterniond[rel.length];
        read(sim, Skeleton.TORSO, torso);
        startTorso.set(torso);
        for (int j = 0; j < rel.length; j++) {
            Skeleton.Joint joint = skeleton.joints[j];
            Quaterniond b = read(sim, joint.b, new Quaterniond());
            rel[j] = read(sim, joint.a, new Quaterniond()).conjugate().mul(b).normalize();
            startRel[j] = new Quaterniond(rel[j]);
        }
        Vector3d crown = torso.transform(new Vector3d(0, -1, 0)), face = torso.transform(new Vector3d(0, 0, -1));
        double along = yaw(crown);
        if (Math.abs(crown.y) > UPRIGHT) {
            route = Route.SIT;
            from = yaw(face);
        } else if (Math.abs(wrap(viewYaw - along)) <= 90) {
            route = Route.ROLL;
            from = along;
        } else if (face.y > FACE_DOWN) {
            route = Route.SIT;
            from = along + 180;
        } else {
            route = Route.PIVOT;
            from = along;
        }
        turn = wrap(viewYaw - from);
        Quaterniond off = torso(90, 0, from).conjugate().mul(torso);
        double roll = wrap(Math.toDegrees(2 * Math.atan2(off.y, off.w)));
        side = Math.signum(roll) == 0 ? 1 : Math.signum(roll);
        lying = Math.abs(roll);
        Key[] way = switch (route) {
            case ROLL -> stand ? ROLL_UP : ROLL;
            case SIT -> stand ? SIT_UP : SIT;
            case PIVOT -> stand ? PIVOT_UP : PIVOT;
        };
        // On the belly already: nothing to roll over.
        keys = route == Route.ROLL && lying < 60 ? Arrays.copyOfRange(way, 2, way.length) : way;
        int t = 0;
        for (Key k : keys) {
            t += k.ticks;
        }
        total = t + SETTLE;
        floor = sim.lowest();
    }

    /** Ticks; 0 = arrived. */
    int left() {
        return Math.max(0, total - age);
    }

    /** Standing pose reached or close: the entity may stand there. */
    boolean upright(int within) {
        return stand && left() <= within;
    }

    /** One tick. {@code ground}: what carries the torso, world y. */
    void step(Ragdoll sim, double viewYaw, double ground, Ragdoll.World world) {
        age++;
        // Continuous past 180: never flips the way round.
        turn += Math.clamp(wrap(viewYaw - from - turn), -TURN_RATE, TURN_RATE);

        int k = 0;
        double t = age;
        while (k < keys.length - 1 && t > keys[k].ticks) {
            t -= keys[k++].ticks;
        }
        double u = Math.min(1.0, t / keys[k].ticks);
        Quaterniond want = k == 0 ? new Quaterniond(startTorso) : torso(keys[k - 1]);
        want.slerp(torso(keys[k]), u);
        double follow = age >= total ? 1 : FOLLOW;
        torso.slerp(want, follow).normalize();
        for (int j = 0; j < rel.length; j++) {
            Quaterniond r = k == 0 ? new Quaterniond(startRel[j]) : swing(keys[k - 1], j);
            rel[j].slerp(r.slerp(swing(keys[k], j), u), follow).normalize();
        }
        double[] grip = new double[skeleton.bodies];
        Arrays.fill(grip, 1);
        if (k == keys.length - 1) {
            Arrays.fill(grip, Skeleton.LEFT_ARM, Skeleton.RIGHT_FOREARM + 1, SWEEP);
        }
        boolean step = keys[k] == HALF_KNEEL;
        if (step || k > 0 && keys[k - 1] == HALF_KNEEL) {
            int leg = step == side > 0 ? Skeleton.RIGHT_LEG : Skeleton.LEFT_LEG;
            Arrays.fill(grip, leg, leg + 2, SWEEP);
        }
        place(sim, grip, ground, world);
    }

    /** FK from the torso; what touches the floor stays where it is, the rest moves over it. */
    private void place(Ragdoll sim, double[] grip, double ground, Ragdoll.World world) {
        int n = skeleton.bodies;
        double[] x = new double[n * 3];
        Quaterniond[] q = new Quaterniond[n];
        q[Skeleton.TORSO] = new Quaterniond(torso);
        Vector3d a = new Vector3d(), b = new Vector3d();
        for (int j = 0; j < rel.length; j++) {
            Skeleton.Joint joint = skeleton.joints[j];
            q[joint.b] = new Quaterniond(q[joint.a]).mul(rel[j]).normalize();
            q[joint.a].transform(a.set(joint.anchorA));
            q[joint.b].transform(b.set(joint.anchorB));
            x[joint.b * 3] = x[joint.a * 3] + a.x - b.x;
            x[joint.b * 3 + 1] = x[joint.a * 3 + 1] + a.y - b.y;
            x[joint.b * 3 + 2] = x[joint.a * 3 + 2] + a.z - b.z;
        }
        double[] bottom = new double[n];
        Vector3d[] corner = new Vector3d[n];
        double low = Double.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            corner[i] = lowest(q[i], skeleton.half[i]);
            bottom[i] = x[i * 3 + 1] + q[i].transform(new Vector3d(corner[i])).y;
            low = Math.min(low, bottom[i]);
        }
        double sum = 0, dx = 0, dz = 0;
        Quaterniond old = new Quaterniond();
        for (int i = 0; i < n; i++) {
            double w = Math.exp((low - bottom[i]) / CONTACT) * grip[i];
            Vector3d now = q[i].transform(new Vector3d(corner[i]));
            Vector3d was = read(sim, i, old).transform(new Vector3d(corner[i]));
            dx += w * (sim.x[i * 3] + was.x - x[i * 3] - now.x);
            dz += w * (sim.x[i * 3 + 2] + was.z - x[i * 3 + 2] - now.z);
            sum += w;
        }
        double need = ground;
        for (int i = 0; i < n; i++) {
            // Hands would lift the knees off the step below: they may sink into an edge instead.
            if (i < Skeleton.LEFT_ARM || i > Skeleton.RIGHT_FOREARM) {
                Vector3d at = q[i].transform(new Vector3d(corner[i]));
                double cx = x[i * 3] + dx / sum, cz = x[i * 3 + 2] + dz / sum, y = floor + bottom[i] - low;
                double top = Math.max(top(world, cx, y, cz), top(world, cx + at.x, y, cz + at.z));
                need = Math.max(need, top - (bottom[i] - low));
            }
        }
        floor += (need - floor) * FLOOR_FOLLOW;
        for (int i = 0; i < n; i++) {
            sim.x[i * 3] = x[i * 3] + dx / sum;
            sim.x[i * 3 + 1] = x[i * 3 + 1] + floor - low;
            sim.x[i * 3 + 2] = x[i * 3 + 2] + dz / sum;
            sim.q[i * 4] = q[i].x;
            sim.q[i * 4 + 1] = q[i].y;
            sim.q[i * 4 + 2] = q[i].z;
            sim.q[i * 4 + 3] = q[i].w;
        }
        Arrays.fill(sim.v, 0);
        Arrays.fill(sim.w, 0);
    }

    /** Highest floor around {@code y} a limb can rest on; -inf without one. */
    private static double top(Ragdoll.World world, double x, double y, double z) {
        int n = world.collect(x - 0.01, y - DROP, z - 0.01, x + 0.01, y + STEP, z + 0.01);
        double[] b = world.boxes();
        double top = Double.NEGATIVE_INFINITY;
        for (int k = 0; k < n * 6; k += 6) {
            if (b[k + 4] <= y + STEP && b[k + 4] > top && b[k] < x + 0.01 && b[k + 3] > x - 0.01 && b[k + 2] < z + 0.01
                    && b[k + 5] > z - 0.01) {
                top = b[k + 4];
            }
        }
        return top;
    }

    private static Vector3d lowest(Quaterniond q, double[] h) {
        Vector3d c = new Vector3d();
        c.x = q.transform(new Vector3d(1, 0, 0)).y > 0 ? -h[0] : h[0];
        c.y = q.transform(new Vector3d(0, 1, 0)).y > 0 ? -h[1] : h[1];
        c.z = q.transform(new Vector3d(0, 0, 1)).y > 0 ? -h[2] : h[2];
        return c;
    }

    private Quaterniond torso(Key k) {
        return torso(k.pitch, (Double.isNaN(k.roll) ? lying : k.roll) * side, from + turn * k.turn);
    }

    /** Whole body back out of walls, sideways only; head and trunk are held out, limbs may clip. */
    static void keepOut(Ragdoll sim, Ragdoll.World world) {
        for (int i : TRUNK) {
            double x = sim.x[i * 3], y = sim.x[i * 3 + 1], z = sim.x[i * 3 + 2];
            int n = world.collect(x - GIRTH, y - BAND, z - GIRTH, x + GIRTH, y + BAND, z + GIRTH);
            double[] b = world.boxes();
            for (int k = 0; k < n; k++) {
                int o = k * 6;
                x = sim.x[i * 3];
                z = sim.x[i * 3 + 2];
                if (b[o + 1] >= y + BAND || b[o + 4] <= y - BAND || b[o] >= x + GIRTH || b[o + 3] <= x - GIRTH
                        || b[o + 2] >= z + GIRTH || b[o + 5] <= z - GIRTH) {
                    continue;
                }
                double west = b[o] - GIRTH - x, east = b[o + 3] + GIRTH - x, north = b[o + 2] - GIRTH - z, south = b[o + 5] + GIRTH - z;
                double dx = -west < east ? west : east, dz = -north < south ? north : south;
                if (Math.abs(dx) < Math.abs(dz)) {
                    dz = 0;
                } else {
                    dx = 0;
                }
                for (int j = 0; j < sim.x.length; j += 3) {
                    sim.x[j] += dx;
                    sim.x[j + 2] += dz;
                }
            }
        }
    }

    /** {@code {x, z}} of the entity whose AHF stance is where the finished body does. */
    double[] spot(Ragdoll sim) {
        Vector3d crown = torso.transform(new Vector3d(0, -1, 0));
        double l = (stand ? 0 : PRONE_LEAD) / Math.max(Math.hypot(crown.x, crown.z), 1.0e-6);
        int t = Skeleton.TORSO * 3;
        return new double[]{sim.x[t] + crown.x * l, sim.x[t + 2] + crown.z * l};
    }

    /** Pitch 0 upright, 90 face down with the crown along {@code yaw}, -90 on the back with the feet along it; deg. */
    private static Quaterniond torso(double pitch, double roll, double yaw) {
        return new Quaterniond().rotateY(-Math.toRadians(yaw)).rotateX(Math.PI + Math.toRadians(pitch)).rotateY(Math.toRadians(roll));
    }

    private Quaterniond swing(Key k, int joint) {
        // Rolled onto the left the right limbs are on top; the table is written for that side.
        boolean mirror = side < 0;
        return switch (joint) {
            case 0 -> swing(k.waist, 0);
            case 1 -> swing(k.neck, 0);
            case 2 -> upper(mirror ? k.leftArm : k.rightArm, 1);
            case 3 -> swing((mirror ? k.leftArm : k.rightArm)[2], 0);
            case 4 -> upper(mirror ? k.rightArm : k.leftArm, -1);
            case 5 -> swing((mirror ? k.rightArm : k.leftArm)[2], 0);
            case 6 -> upper(mirror ? k.leftLeg : k.rightLeg, 1);
            case 7 -> swing((mirror ? k.leftLeg : k.rightLeg)[2], 0);
            case 8 -> upper(mirror ? k.rightLeg : k.leftLeg, -1);
            case 9 -> swing((mirror ? k.rightLeg : k.leftLeg)[2], 0);
            default -> throw new IllegalArgumentException("joint " + joint);
        };
    }

    private static Quaterniond upper(double[] limb, int out) {
        return swing(limb[0], limb[1] * out);
    }

    private static Quaterniond swing(double sx, double sz) {
        double angle = Math.hypot(sx, sz);
        return angle < 1.0e-9 ? new Quaterniond()
                : new Quaterniond().rotateAxis(Math.toRadians(angle), sx / angle, 0, sz / angle);
    }

    private static Quaterniond read(Ragdoll sim, int i, Quaterniond out) {
        return out.set(sim.q[i * 4], sim.q[i * 4 + 1], sim.q[i * 4 + 2], sim.q[i * 4 + 3]);
    }

    private static double yaw(Vector3d dir) {
        return Math.toDegrees(Math.atan2(-dir.x, dir.z));
    }

    private static double wrap(double deg) {
        return deg - 360 * Math.floor((deg + 180) / 360);
    }
}
