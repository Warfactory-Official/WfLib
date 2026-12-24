package com.wf.wflib.colony.glyphid;

import com.wf.wflib.geom.api.OBB;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4d;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.List;
import com.wf.wflib.platform.nbt.Nbt;

/**
 * One glyphid's body parts: shared health pool split by {@link GlyphidBodyPlan#share}; health = sum of parts. Hit boxes = skeleton
 * bodies in the drawn pose ({@link GlyphidMotion}; box i = body i). Server state; client reads {@link #destroyed()} off the entity.
 */
public final class GlyphidAnatomy {

    /** {@code EntityGlyphid.armor()} bits. */
    public static final int PLATE_FRONT = 1, PLATE_LEFT = 2, PLATE_RIGHT = 4, PLATE_ARM_L = 8, PLATE_ARM_R = 16;

    /**
     * Structure only; numbers per {@link GlyphidBodyPlan}. Drained {@link #CENTER} => dead; any other drained => severed,
     * then its {@link GlyphidBodyPlan#bleed} drains {@link #CENTER}.
     */
    public enum Part {
        CENTER("center", PLATE_FRONT, GlyphidSkeleton.THORAX, GlyphidSkeleton.WAIST),
        BACK("back", PLATE_LEFT | PLATE_RIGHT, GlyphidSkeleton.ABDOMEN),
        MANDIBLES("mandibles", 0, GlyphidSkeleton.MANDIBLES),
        ARM_L("arm", PLATE_ARM_L, GlyphidSkeleton.ARM_UPPER, GlyphidSkeleton.ARM_MID, GlyphidSkeleton.ARM_LOWER),
        ARM_R("arm", PLATE_ARM_R, GlyphidSkeleton.ARM_UPPER + 1, GlyphidSkeleton.ARM_MID + 1, GlyphidSkeleton.ARM_LOWER + 1),
        /** Own pool on top of the bug's health: {@link GlyphidBodyPlan#share} of max each. */
        WING_L("wing", 0, GlyphidSkeleton.WING), WING_R("wing", 0, GlyphidSkeleton.WING + 1),
        LEG_L0(0), LEG_L1(1), LEG_L2(2), LEG_R0(3), LEG_R1(4), LEG_R2(5);

        public static final Part[] VALUES = values();

        /** Body plan key; a group's share splits evenly over its members. */
        public final String group;
        public final int plates;
        /** Skeleton body mask. */
        public final int bodies;

        Part(String group, int plates, int... bodies) {
            this.group = group;
            this.plates = plates;
            int mask = 0;
            for (int b : bodies) {
                mask |= 1 << b;
            }
            this.bodies = mask;
        }

        Part(int leg) {
            this("leg", 0, GlyphidSkeleton.LEG_UPPER + leg, GlyphidSkeleton.LEG_LOWER + leg);
        }

        public int bit() {
            return 1 << ordinal();
        }

        public boolean isLeg() {
            return ordinal() >= LEG_L0.ordinal();
        }

        public boolean isWing() {
            return this == WING_L || this == WING_R;
        }
    }

    public static final int PARTS = Part.VALUES.length;
    /** {@link Part#bit} mask. */
    public static final int WINGS = Part.WING_L.bit() | Part.WING_R.bit();
    /** Beating wings blur over their stroke: extra box half thickness, blocks at scale 1. */
    private static final float STROKE = 0.3F;
    /** hp; {@link #left} is float => an exact kill leaves ~1e-7. */
    private static final double EPSILON = 1e-4;
    private static final Part[] BODY_PART = new Part[GlyphidSkeleton.BODIES];
    private static final Vector3f[] BOX_HALF = new Vector3f[GlyphidSkeleton.BODIES];

    static {
        for (Part p : Part.VALUES) {
            for (int b : GlyphidSkeleton.indices(p.bodies)) {
                BODY_PART[b] = p;
            }
        }
        for (int i = 0; i < GlyphidSkeleton.BODIES; i++) {
            if (BODY_PART[i] == null) {
                throw new IllegalStateException("glyphid body " + i + " belongs to no part");
            }
            double[] h = GlyphidSkeleton.PARTS[i].half();
            BOX_HALF[i] = new Vector3f((float) h[0], (float) h[1], (float) h[2]);
        }
    }

    private static final Matrix4d[] REST = java.util.Arrays.stream(GlyphidSkeleton.PARTS).map(GlyphidSkeleton.Part::rest)
            .toArray(Matrix4d[]::new);

    public static Part partOf(int body) {
        return BODY_PART[body];
    }

    /** Skeleton body mask without the parts {@code lost}. */
    public static int bodies(int lost) {
        int mask = GlyphidSkeleton.ALL;
        for (Part p : Part.VALUES) {
            mask &= (lost & p.bit()) != 0 ? ~p.bodies : -1;
        }
        return mask;
    }

    /** Fraction of each part's allocation left, by ordinal. */
    private final float[] left = new float[PARTS];
    private int destroyed;
    private GlyphidBodyPlan plan;

    public GlyphidAnatomy(GlyphidBodyPlan plan) {
        this.plan = plan;
        java.util.Arrays.fill(left, 1.0F);
    }

    public GlyphidBodyPlan plan() {
        return plan;
    }

    /** Caste or pack reload; parts keep their fraction left. */
    public void plan(GlyphidBodyPlan plan) {
        this.plan = plan;
    }

    public int destroyed() {
        return destroyed;
    }

    public boolean has(Part p) {
        return (destroyed & p.bit()) == 0;
    }

    public float left(Part p) {
        return left[p.ordinal()];
    }

    public float health(double max) {
        double sum = 0;
        for (Part p : Part.VALUES) {
            sum += p.isWing() ? 0 : left[p.ordinal()] * plan.share(p);
        }
        return (float) (sum * max);
    }

    public boolean dead() {
        return left[Part.CENTER.ordinal()] <= 0;
    }

    /**
     * {@code damage} hp over parts by {@code weights} (by ordinal; destroyed parts skipped). Located (one weight): excess
     * past a non-{@link Fate#LETHAL} part is lost. Spread: excess past any part -> {@link Part#CENTER}; wings take theirs
     * on top.
     *
     * @return parts newly drained, {@link Part#bit} mask
     */
    public int damage(double[] weights, double damage, double max) {
        int count = 0;
        double sum = 0;
        for (Part p : Part.VALUES) {
            if (has(p) && !p.isWing() && weights[p.ordinal()] > 0) {
                sum += weights[p.ordinal()];
                count++;
            }
        }
        if (count == 0) {
            sum = weights[Part.WING_L.ordinal()] + weights[Part.WING_R.ordinal()];
        }
        boolean spread = count > 1;
        double excess = 0;
        int drained = 0;
        for (Part p : Part.VALUES) {
            int i = p.ordinal();
            if (!has(p) || weights[i] <= 0) {
                continue;
            }
            double hp = left[i] * plan.share(p) * max;
            double take = damage * weights[i] / sum;
            if (take < hp - EPSILON) {
                left[i] = (float) ((hp - take) / (plan.share(p) * max));
                continue;
            }
            left[i] = 0;
            drained |= p.bit();
            if (spread && p != Part.CENTER && !p.isWing()) {
                excess += take - hp;
            }
        }
        if (excess > 0 && has(Part.CENTER) && left[Part.CENTER.ordinal()] > 0) {
            int c = Part.CENTER.ordinal();
            double hp = left[c] * plan.share(Part.CENTER) * max;
            left[c] = hp - excess <= EPSILON ? 0 : (float) ((hp - excess) / (plan.share(Part.CENTER) * max));
            if (left[c] == 0) {
                drained |= Part.CENTER.bit();
            }
        }
        destroyed |= drained & ~Part.CENTER.bit();
        return drained;
    }

    /** {@code hp} back over surviving parts, by missing hp. */
    public void heal(double hp, double max) {
        double missing = 0;
        for (Part p : Part.VALUES) {
            if (has(p) && !p.isWing()) {
                missing += (1 - left[p.ordinal()]) * plan.share(p);
            }
        }
        if (missing <= 0) {
            return;
        }
        double k = Math.min(1, hp / (missing * max));
        for (Part p : Part.VALUES) {
            if (has(p) && !p.isWing()) {
                left[p.ordinal()] += (float) ((1 - left[p.ordinal()]) * k);
            }
        }
    }

    /** Severed parts' bleed, {@link Part#CENTER} allocation / s. */
    public double bleed() {
        double rate = 0;
        for (Part p : Part.VALUES) {
            if (!has(p)) {
                rate += plan.bleed(p);
            }
        }
        return rate;
    }

    /** {@code fraction} of {@link Part#CENTER}'s allocation off; true once drained. */
    public boolean drain(double fraction) {
        int c = Part.CENTER.ordinal();
        left[c] = (float) Math.max(0, left[c] - fraction);
        return left[c] == 0;
    }

    // --- hit boxes ---

    /** Rest pose, yaw only. */
    public static void boxes(List<OBB> out, int lost, double x, double y, double z, float yawDeg, double scale) {
        boxes(out, lost, x, y, z, yawDeg, scale, REST);
    }

    public static void boxes(List<OBB> out, int lost, double x, double y, double z, float yawDeg, double scale,
                             Matrix4d[] pose) {
        boxes(out, lost, x, y, z, new Quaterniond().rotationY(Math.toRadians(-yawDeg)), scale, pose);
    }

    /**
     * Lost parts keep their box at zero extents: indices stable ({@code ThrownCharge} sticks by index).
     *
     * @param orient mesh -> world rotation
     * @param pose   node transform per body, {@link GlyphidMotion.Pose#resolve}
     */
    public static void boxes(List<OBB> out, int lost, double x, double y, double z, Quaterniond orient, double scale,
                             Matrix4d[] pose) {
        Matrix4d frame = new Matrix4d();
        Vector3d c = new Vector3d();
        Quaterniond q = new Quaterniond();
        for (int i = 0; i < GlyphidSkeleton.BODIES; i++) {
            frame.set(pose[i]).mul(GlyphidSkeleton.PARTS[i].unposed());
            orient.transform(frame.getTranslation(c).mul(scale));
            orient.mul(GlyphidSkeleton.rotation(frame, q), q);
            Vector3f half = (lost & BODY_PART[i].bit()) == 0 ? new Vector3f(BOX_HALF[i]).mul((float) scale) : new Vector3f();
            Quaternionf rotation = new Quaternionf((float) q.x, (float) q.y, (float) q.z, (float) q.w);
            if (out.size() <= i) {
                out.add(new OBB(new Vector3f(), half, rotation));
            } else {
                out.get(i).setExtents(half);
                out.get(i).setRotation(rotation);
            }
            out.get(i).setCenter(x + c.x, y + c.y, z + c.z);
        }
    }

    /** Wing boxes of {@link #boxes} thickened to the stroke. @param fly 0 folded .. 1 beating */
    public static void stroke(List<OBB> boxes, int lost, float fly, double scale) {
        for (int i = GlyphidSkeleton.WING; i < GlyphidSkeleton.WING + 2; i++) {
            if ((lost & BODY_PART[i].bit()) == 0) {
                boxes.get(i).setExtents(new Vector3f(BOX_HALF[i]).add(0, 0, STROKE * fly).mul((float) scale));
            }
        }
    }

    /** First part not in {@code lost} on {@code from -> to}; null = miss. */
    @Nullable
    public static Part clip(List<OBB> boxes, int lost, Vec3 from, Vec3 to) {
        double best = Double.MAX_VALUE;
        Part hit = null;
        for (int i = 0; i < boxes.size(); i++) {
            if ((lost & BODY_PART[i].bit()) != 0) {
                continue;
            }
            OBB box = boxes.get(i);
            double t = box.clipFraction(from.x, from.y, from.z, to.x, to.y, to.z, box.getAxes());
            if (t >= 0 && t < best) {
                best = t;
                hit = BODY_PART[i];
            }
        }
        return hit;
    }

    /** Part not in {@code lost} whose box centre is nearest {@code at}. */
    public static Part nearest(List<OBB> boxes, int lost, Vec3 at) {
        double best = Double.MAX_VALUE;
        Part hit = Part.CENTER;
        for (int i = 0; i < boxes.size(); i++) {
            OBB box = boxes.get(i);
            double d = at.distanceToSqr(box.centerX(), box.centerY(), box.centerZ());
            if ((lost & BODY_PART[i].bit()) == 0 && d < best) {
                best = d;
                hit = BODY_PART[i];
            }
        }
        return hit;
    }

    /** One-hot weights. */
    public static double[] at(Part p) {
        double[] w = new double[PARTS];
        w[p.ordinal()] = 1;
        return w;
    }

    // --- persistence ---

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        for (Part p : Part.VALUES) {
            tag.putFloat(p.name().toLowerCase(java.util.Locale.ROOT), left[p.ordinal()]);
        }
        tag.putInt("destroyed", destroyed);
        return tag;
    }

    public void load(CompoundTag tag) {
        for (Part p : Part.VALUES) {
            left[p.ordinal()] = Nbt.getFloat(tag, p.name().toLowerCase(java.util.Locale.ROOT));
        }
        destroyed = Nbt.getInt(tag, "destroyed");
    }
}
