package com.wf.wflib.round.api;

import com.wf.ahf.geometry.Obb;
import com.wf.ahf.part.HitboxPart;
import com.wf.ahf.rig.HumanoidRig;
import com.wf.wflib.armor.ArmorSystem;
import com.wf.wflib.armor.api.ArmorResolution;
import com.wf.wflib.armor.api.ArmorResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.List;

/**
 * Over-penetration of a body nobody else answered for. Capacity as {@link BlockPen}; worn armour per slot crossed
 * (no wear: the hurt that follows charges it) => energy fraction {@code f = through / amount}, STOPPED => stop;
 * flesh cost {@code FLESH * depth}. {@code left = f - cost / C > 0} => exits, {@code |v'| = |v| sqrt(left)}.
 * Depth: rig boxes (union, gaps free), else bounding box.
 */
final class BodyPen {

    /**
     * mm steel-eq per metre. 9x19 (3) through a 0.25 m torso at 0.58 v, stopped in a 0.5 m head; 5.56 (10) through
     * ~4 torsos; 12 ga buck pellet (1.75) stopped in a torso. Estimate.
     */
    static final double FLESH = 8.0;

    private BodyPen() {
    }

    /**
     * Ray {@code at + t dir}, {@code t >= 0}, through the rig posed at {@code pos} / {@code yaw}.
     * @param crossed out: parts entered, in order, one entry per part
     * @return metres inside boxes
     */
    static double rigDepth(HumanoidRig.LocalRig rig, Vec3 pos, float yaw, Vec3 at, Vec3 dir,
                           List<HitboxPart> crossed) {
        double r = Math.toRadians(yaw);
        double fx = -Math.sin(r);
        double fz = Math.cos(r);
        Vec3 off = at.subtract(pos);
        // HitboxApi.worldToLocal*: x = right (-fz, 0, fx), z = front.
        Vec3 o = new Vec3(off.x * -fz + off.z * fx, off.y, off.x * fx + off.z * fz);
        Vec3 d = new Vec3(dir.x * -fz + dir.z * fx, dir.y, dir.x * fx + dir.z * fz).normalize();
        Obb[] all = rig.all();
        double[] spans = new double[all.length * 2];
        HitboxPart[] limbs = new HitboxPart[all.length];
        int n = 0;
        for (Obb b : all) {
            if (b != null && span(b, o, d, spans, n * 2)) {
                limbs[n++] = b.limb();
            }
        }
        sort(spans, limbs, n);
        for (int k = 0; k < n; k++) {
            if (!crossed.contains(limbs[k])) {
                crossed.add(limbs[k]);
            }
        }
        return length(spans, n);
    }

    /** Ray {@code at + t dir}, {@code t >= 0}, inside {@code box}, metres. */
    static double boxDepth(AABB box, Vec3 at, Vec3 dir) {
        Vec3 d = dir.normalize();
        double t0 = 0.0;
        double t1 = Double.POSITIVE_INFINITY;
        double[] lo = {box.minX, box.minY, box.minZ};
        double[] hi = {box.maxX, box.maxY, box.maxZ};
        double[] p = {at.x, at.y, at.z};
        double[] v = {d.x, d.y, d.z};
        for (int a = 0; a < 3; a++) {
            if (Math.abs(v[a]) < 1.0e-12) {
                if (p[a] < lo[a] - 1.0e-7 || p[a] > hi[a] + 1.0e-7) {
                    return 0.0;
                }
                continue;
            }
            double ta = (lo[a] - p[a]) / v[a];
            double tb = (hi[a] - p[a]) / v[a];
            t0 = Math.max(t0, Math.min(ta, tb));
            t1 = Math.min(t1, Math.max(ta, tb));
        }
        return Math.max(0.0, t1 - t0);
    }

    /**
     * Velocity out the far side, or null = stays in the body.
     * @param crossed parts in entry order; null => whole-body armour
     */
    @Nullable
    static Vec3 through(KineticPreset preset, @Nullable LivingEntity living, double depth,
                        @Nullable List<HitboxPart> crossed, DamageSource source, float damage, Vec3 velocity,
                        boolean tumbling, long seed) {
        double fraction = 1.0;
        if (living != null && ArmorSystem.active() && damage > 0.0f) {
            double amount = damage;
            if (crossed == null || crossed.isEmpty()) {
                ArmorResult r = ArmorResolution.resolveWhole(living, source, damage, false);
                if (r.stopped()) {
                    return null;
                }
                amount = r.through();
            } else {
                EnumSet<EquipmentSlot> seen = EnumSet.noneOf(EquipmentSlot.class);
                for (HitboxPart part : crossed) {
                    EquipmentSlot slot = ArmorResolution.slotFor(part);
                    if (!seen.add(slot)) {
                        continue;
                    }
                    ArmorResult r = ArmorResolution.resolveSlot(living, slot, source, (float) amount, false);
                    if (r.stopped()) {
                        return null;
                    }
                    amount = r.through();
                }
            }
            fraction = amount / damage;
        }
        double speed = velocity.length();
        double capacity = BlockPen.capacity(preset.blockPen() * (tumbling ? Ricochet.TUMBLE_PEN : 1.0f),
                preset.muzzleSpeed(), speed);
        double left = fraction - FLESH * depth / capacity;
        if (left <= 0.0) {
            return null;
        }
        return BlockPen.deflect(velocity.scale(1.0 / speed), (1.0 - left) * BlockPen.MAX_DEFLECTION, seed)
                .scale(speed * Math.sqrt(left));
    }

    /** Slab test in the box frame; writes {@code [t0, t1]} clipped to {@code t >= 0}. */
    private static boolean span(Obb b, Vec3 o, Vec3 d, double[] out, int at) {
        Vec3 p = o.subtract(b.center());
        Vec3[] axes = {b.axisX(), b.axisY(), b.axisZ()};
        double[] half = {b.half().x, b.half().y, b.half().z};
        double t0 = 0.0;
        double t1 = Double.POSITIVE_INFINITY;
        for (int a = 0; a < 3; a++) {
            double po = p.dot(axes[a]);
            double dd = d.dot(axes[a]);
            if (Math.abs(dd) < 1.0e-9) {
                if (Math.abs(po) > half[a]) {
                    return false;
                }
                continue;
            }
            double ta = (-half[a] - po) / dd;
            double tb = (half[a] - po) / dd;
            t0 = Math.max(t0, Math.min(ta, tb));
            t1 = Math.min(t1, Math.max(ta, tb));
            if (t0 >= t1) {
                return false;
            }
        }
        out[at] = t0;
        out[at + 1] = t1;
        return true;
    }

    private static void sort(double[] s, HitboxPart[] limbs, int n) {
        for (int i = 1; i < n; i++) {
            double a = s[i * 2];
            double b = s[i * 2 + 1];
            HitboxPart l = limbs[i];
            int j = i - 1;
            while (j >= 0 && s[j * 2] > a) {
                s[j * 2 + 2] = s[j * 2];
                s[j * 2 + 3] = s[j * 2 + 1];
                limbs[j + 1] = limbs[j];
                j--;
            }
            s[j * 2 + 2] = a;
            s[j * 2 + 3] = b;
            limbs[j + 1] = l;
        }
    }

    /** Union length of sorted spans. */
    private static double length(double[] s, int n) {
        double total = 0.0;
        double end = Double.NEGATIVE_INFINITY;
        for (int k = 0; k < n; k++) {
            double a = Math.max(s[k * 2], end);
            double b = s[k * 2 + 1];
            if (b > a) {
                total += b - a;
            }
            end = Math.max(end, b);
        }
        return total;
    }
}
