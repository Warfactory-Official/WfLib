package com.wf.wflib.colony.glyphid;

import com.wf.wflib.ragdoll.api.sim.Skeleton;
import org.joml.Matrix3d;
import org.joml.Matrix4d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Glyphid ragdoll: 3-piece torso, 6 two-segment legs, 2 three-segment arms, mandibles, a wing pair per side. Mesh units, mesh frame = {@code glyphid.glb}
 * (+x left, +y up, +z forward); 1 unit = 1 block at scale 1. Body frame: y along limb / spine (front -> back), x = hinge
 * axis. Joint zero = {@link GlyphidMotion} stance.
 */
public final class GlyphidSkeleton {

    public static final int THORAX = 0, WAIST = 1, ABDOMEN = 2;
    /** + leg: 0..2 left, 3..5 right. */
    public static final int LEG_UPPER = 3, LEG_LOWER = 9;
    /** + side: 0 left, 1 right. */
    public static final int ARM_UPPER = 15, ARM_MID = 17, ARM_LOWER = 19;
    public static final int MANDIBLES = 21;
    /** + side: fore and hind wing as one plate, rigged to the fore one; {@link GlyphidAnatomy} drops them off the wingless. */
    public static final int WING = 22;
    public static final int BODIES = 24;
    /** Every body. */
    public static final int ALL = (1 << BODIES) - 1;

    /** kg at scale 1; x scale^3. */
    private static final double MASS = 150.0;
    private static final double HUB_Y = 0.25, KNEE_X = 0.5625;
    private static final double LIFT = GlyphidMotion.STEP, BEND = GlyphidMotion.BEND;
    /** Joint viscosity 1/s; humanoid 2.5 => arm chain propped on its tip creeps, never sleeps (scale 0.75, 1.25). */
    private static final double DAMPING = 8.0;

    /**
     * @param node    rig bone carrying the piece
     * @param pivot   node rest global translation; skin matrix = global x T(-pivot)
     * @param unposed body frame in unposed mesh space
     * @param rest    node transform at joint zero
     * @param half    box half extents along body x, y, z
     */
    public record Part(String node, Vector3d pivot, Matrix4d unposed, Matrix4d rest, double[] half, double share) {

        /** Body frame at joint zero, mesh space. */
        public Matrix4d frame() {
            return new Matrix4d(rest).mul(unposed);
        }
    }

    /** {@code point} in the child's unposed mesh space; limits {@code sxMin, sxMax, szMin, szMax, twMin, twMax} deg. */
    private record JointSpec(int parent, int child, Skeleton.Kind kind, Vector3d point, double[] limits, double[] neutralDeg,
                             double neutral, double soft) {
    }

    public static final Part[] PARTS = new Part[BODIES];
    private static final JointSpec[] SPECS;
    /** Joint where the body is the child; -1 = root. */
    public static final int[] PARENT_JOINT = new int[BODIES];
    public static final int[] JOINT_PARENT, JOINT_CHILD;
    public static final int JOINTS;

    private static final Map<Double, Skeleton> BUILT = new ConcurrentHashMap<>();
    private static final Map<Piece, Skeleton> PIECES = new ConcurrentHashMap<>();

    private record Piece(double scale, int bodies) {
    }

    static {
        // Spine: y -> -z (to the abdomen), z -> +y.
        Matrix4d spine = axes(1, 0, 0, 0, 0, -1);
        PARTS[THORAX] = new Part("body", new Vector3d(), frame(spine, 0, 0.485, 0), new Matrix4d(),
                new double[]{0.28, 0.28, 0.295}, 0.27);
        PARTS[WAIST] = new Part("body", new Vector3d(), frame(spine, 0, 0.5, -0.375), new Matrix4d(),
                new double[]{0.19, 0.125, 0.19}, 0.05);
        PARTS[ABDOMEN] = new Part("abdomen", new Vector3d(0, 0.5, -0.5), frame(spine, 0, 0.51, -0.935), new Matrix4d(),
                new double[]{0.33, 0.455, 0.32}, 0.32);
        PARTS[MANDIBLES] = new Part("head", new Vector3d(0, 0.5, 0.25), frame(spine, 0, 0.5, 0.4375), new Matrix4d(),
                new double[]{0.19, 0.19, 0.19}, 0.02);

        Vector3d hub = new Vector3d(0, HUB_Y, 0);
        for (int i = 0; i < 6; i++) {
            boolean left = i < 3;
            double side = left ? 1 : -1;
            String name = (left ? "leg_l" : "leg_r") + (i % 3);
            // y -> outward, x -> hinge (z, mirrored), z -> +y both sides.
            Matrix4d leg = axes(0, 0, side, side, 0, 0);
            Matrix4d upperRest = about(hub, new Matrix4d().rotateY(Math.toRadians(GlyphidMotion.yaw(i))).rotateZ(Math.toRadians(LIFT * side)));
            Vector3d knee = new Vector3d(KNEE_X * side, HUB_Y, 0);
            Matrix4d lowerRest = new Matrix4d(upperRest).mul(about(knee, new Matrix4d().rotateZ(Math.toRadians(-BEND * side))));
            PARTS[LEG_UPPER + i] = new Part(name + "_upper", hub, frame(leg, 0.3125 * side, 0.219, 0), upperRest,
                    new double[]{0.045, 0.25, 0.045}, 0.02);
            PARTS[LEG_LOWER + i] = new Part(name + "_lower", knee, frame(leg, 0.75 * side, 0.234, 0), lowerRest,
                    new double[]{0.06, 0.25, 0.05}, 0.015);
        }

        for (int s = 0; s < 2; s++) {
            double side = s == 0 ? 1 : -1;
            String name = s == 0 ? "arm_l" : "arm_r";
            // y -> +z (forward), x -> +x, z -> -y.
            Matrix4d arm = axes(1, 0, 0, 0, 0, 1);
            Vector3d shoulder = new Vector3d(0.25 * side, 0.625, 0.0625);
            Vector3d elbow = new Vector3d(0.25 * side, 0.625, 0.4375);
            Vector3d wrist = new Vector3d(0.25 * side, 0.625, 0.9375);
            Matrix4d upperRest = about(shoulder, new Matrix4d().rotateY(Math.toRadians(10.0 * side)).rotateX(Math.toRadians(35.0)));
            Matrix4d midRest = new Matrix4d(upperRest).mul(about(elbow, new Matrix4d().rotateX(Math.toRadians(-75.0))));
            Matrix4d lowerRest = new Matrix4d(midRest).mul(about(wrist, new Matrix4d().rotateX(Math.toRadians(90.0))));
            PARTS[ARM_UPPER + s] = new Part(name + "_upper", shoulder, frame(arm, 0.3125 * side, 0.625, 0.25), upperRest,
                    new double[]{0.0625, 0.1875, 0.0625}, 0.02);
            PARTS[ARM_MID + s] = new Part(name + "_mid", elbow, frame(arm, 0.3125 * side, 0.625, 0.6875), midRest,
                    new double[]{0.0625, 0.25, 0.0625}, 0.02);
            PARTS[ARM_LOWER + s] = new Part(name + "_lower", wrist, frame(arm, 0.3125 * side, 0.656, 1.375), lowerRest,
                    new double[]{0.1, 0.4375, 0.094}, 0.025);
        }

        for (int s = 0; s < 2; s++) {
            double side = s == 0 ? 1 : -1;
            Vector3d root = new Vector3d(0.14 * side, 0.8, -0.2);
            float[] w = GlyphidMotion.wing(false, 0, 0, new float[4]);
            Matrix4d folded = about(root, new Matrix4d().rotateY(w[0] * side).rotateZ(w[1] * side));
            // Axes as the legs: y -> outward, x -> flap hinge.
            PARTS[WING + s] = new Part(s == 0 ? "wing_l_fore" : "wing_r_fore", root,
                    frame(axes(0, 0, side, side, 0, 0), 1.046 * side, 0.8, -0.416), folded, new double[]{0.405, 0.92, 0.04}, 0.01);
        }

        JointSpec[] specs = new JointSpec[BODIES - 1];
        int k = 0;
        specs[k++] = new JointSpec(THORAX, WAIST, Skeleton.Kind.BALL, new Vector3d(0, 0.5, -0.25),
                new double[]{-30, 30, -25, 25, -15, 15}, new double[]{0, 0}, 40, 400);
        specs[k++] = new JointSpec(WAIST, ABDOMEN, Skeleton.Kind.BALL, new Vector3d(0, 0.5, -0.5),
                new double[]{-35, 35, -30, 30, -15, 15}, new double[]{-5, 0}, 40, 400);
        for (int i = 0; i < 6; i++) {
            specs[k++] = new JointSpec(THORAX, LEG_UPPER + i, Skeleton.Kind.BALL, new Vector3d(hub),
                    new double[]{-55, 40, -35, 35, -20, 20}, new double[]{-25, 0}, 5, 80);
            specs[k++] = new JointSpec(LEG_UPPER + i, LEG_LOWER + i, Skeleton.Kind.HINGE, new Vector3d(PARTS[LEG_LOWER + i].pivot),
                    new double[]{-70, 55, 0, 0, 0, 0}, new double[]{-35, 0}, 2, 30);
        }
        for (int s = 0; s < 2; s++) {
            specs[k++] = new JointSpec(THORAX, ARM_UPPER + s, Skeleton.Kind.BALL, new Vector3d(PARTS[ARM_UPPER + s].pivot),
                    new double[]{-45, 45, -30, 30, -20, 20}, new double[]{15, 0}, 3, 50);
            specs[k++] = new JointSpec(ARM_UPPER + s, ARM_MID + s, Skeleton.Kind.BALL, new Vector3d(PARTS[ARM_MID + s].pivot),
                    new double[]{-50, 50, -15, 15, -10, 10}, new double[]{-20, 0}, 1, 20);
            specs[k++] = new JointSpec(ARM_MID + s, ARM_LOWER + s, Skeleton.Kind.BALL, new Vector3d(PARTS[ARM_LOWER + s].pivot),
                    new double[]{-50, 40, -15, 15, -10, 10}, new double[]{20, 0}, 1, 20);
        }
        specs[k++] = new JointSpec(THORAX, MANDIBLES, Skeleton.Kind.BALL, new Vector3d(PARTS[MANDIBLES].pivot),
                new double[]{-10, 10, -10, 10, -5, 5}, new double[]{0, 0}, 5, 50);
        for (int s = 0; s < 2; s++) {
            // Sweep: forward from folded, never across the back.
            double[] limits = s == 0 ? new double[]{-10, 60, -85, 8, -25, 25} : new double[]{-10, 60, -8, 85, -25, 25};
            specs[k++] = new JointSpec(THORAX, WING + s, Skeleton.Kind.BALL, new Vector3d(PARTS[WING + s].pivot), limits,
                    new double[]{4, s == 0 ? -30 : 30}, 0.3, 6);
        }
        SPECS = specs;
        JOINTS = specs.length;
        JOINT_PARENT = new int[JOINTS];
        JOINT_CHILD = new int[JOINTS];
        java.util.Arrays.fill(PARENT_JOINT, -1);
        for (int j = 0; j < JOINTS; j++) {
            JOINT_PARENT[j] = specs[j].parent;
            JOINT_CHILD[j] = specs[j].child;
            PARENT_JOINT[specs[j].child] = j;
        }
    }

    private GlyphidSkeleton() {
    }

    /** Glyphid at {@code scale}: sizes x scale, masses x scale^3, joint stiffness x scale^4. */
    public static Skeleton of(double scale) {
        return BUILT.computeIfAbsent(scale, GlyphidSkeleton::build);
    }

    /** {@link #of} cut down to body mask {@code bodies}; body {@code i} = {@code indices(bodies)[i]}. */
    public static Skeleton of(double scale, int bodies) {
        return bodies == ALL ? of(scale) : PIECES.computeIfAbsent(new Piece(scale, bodies), p -> of(p.scale).subset(indices(p.bodies)));
    }

    /** Set bits of {@code bodies}, ascending. */
    public static int[] indices(int bodies) {
        int[] out = new int[Integer.bitCount(bodies)];
        for (int i = 0, n = 0; i < BODIES; i++) {
            if ((bodies & 1 << i) != 0) {
                out[n++] = i;
            }
        }
        return out;
    }

    private static Skeleton build(double s) {
        double[][] half = new double[BODIES][];
        double[] mass = new double[BODIES];
        Matrix4d[] frames = new Matrix4d[BODIES];
        for (int i = 0; i < BODIES; i++) {
            Part p = PARTS[i];
            half[i] = new double[]{p.half[0] * s, p.half[1] * s, p.half[2] * s};
            mass[i] = MASS * s * s * s * p.share;
            frames[i] = p.frame();
        }
        double stiff = s * s * s * s;
        Skeleton.Joint[] joints = new Skeleton.Joint[JOINTS];
        for (int j = 0; j < JOINTS; j++) {
            JointSpec spec = SPECS[j];
            Vector3d at = PARTS[spec.child].rest.transformPosition(new Vector3d(spec.point));
            Matrix4d fa = frames[spec.parent], fb = frames[spec.child];
            Quaterniond qa = fa.getNormalizedRotation(new Quaterniond()), qb = fb.getNormalizedRotation(new Quaterniond());
            Quaterniond rel = new Quaterniond(qa).conjugate().mul(qb).normalize();
            joints[j] = new Skeleton.Joint(spec.parent, spec.child, spec.kind, local(fa, at, s), local(fb, at, s),
                    new double[]{rel.x, rel.y, rel.z, rel.w}, spec.limits, spec.neutralDeg, spec.neutral * stiff,
                    spec.soft * stiff);
        }
        int[][] pairs = new int[8][];
        for (int i = 0; i < 6; i++) {
            pairs[i] = new int[]{LEG_LOWER + i, ABDOMEN};
        }
        pairs[6] = new int[]{ARM_LOWER, THORAX};
        pairs[7] = new int[]{ARM_LOWER + 1, THORAX};
        return new Skeleton(half, mass, joints, pairs, THORAX, DAMPING);
    }

    /** World point -> body local, m. */
    private static double[] local(Matrix4d frame, Vector3d point, double s) {
        Vector3d v = new Matrix4d(frame).invert().transformPosition(new Vector3d(point)).mul(s);
        return new double[]{v.x, v.y, v.z};
    }

    /** Rotation with body x, y axes as given (columns), z = x cross y. */
    private static Matrix4d axes(double xx, double xy, double xz, double yx, double yy, double yz) {
        Vector3d z = new Vector3d(xx, xy, xz).cross(yx, yy, yz);
        return new Matrix4d(xx, xy, xz, 0, yx, yy, yz, 0, z.x, z.y, z.z, 0, 0, 0, 0, 1);
    }

    private static Matrix4d frame(Matrix4d axes, double x, double y, double z) {
        return new Matrix4d().translation(x, y, z).mul(axes);
    }

    private static Matrix4d about(Vector3d pivot, Matrix4d rotation) {
        return new Matrix4d().translation(pivot).mul(rotation).translate(-pivot.x, -pivot.y, -pivot.z);
    }

    /** Rotation of {@code m} with uniform scale; JOML 1.10.5 {@code getNormalizedRotation} is wrong once scaled. */
    public static Quaterniond rotation(Matrix4d m, Quaterniond out) {
        double s = 1.0 / Math.sqrt(m.m00() * m.m00() + m.m01() * m.m01() + m.m02() * m.m02());
        return out.setFromNormalized(m.get3x3(new Matrix3d()).scale(s));
    }

    /** Body of mask {@code bodies} nearest {@code meshPoint} at joint zero. */
    public static int nearest(Vector3d meshPoint, int bodies) {
        int best = THORAX;
        double bestD = Double.MAX_VALUE;
        Vector3d c = new Vector3d();
        for (int i : indices(bodies)) {
            PARTS[i].frame().getTranslation(c);
            double d = c.distanceSquared(meshPoint);
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }
}
