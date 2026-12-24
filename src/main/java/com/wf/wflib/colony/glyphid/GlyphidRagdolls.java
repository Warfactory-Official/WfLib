package com.wf.wflib.colony.glyphid;

import com.wf.ahf.hit.AhfHitSource;
import com.wf.wflib.colony.GlyphidDeathPacket;
import com.wf.wflib.colony.GlyphidSeverPacket;
import com.wf.wflib.colony.api.EntityGlyphid;
import com.wf.wflib.ragdoll.api.Ragdolls;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

/**
 * Server half of glyphid corpses and severed parts; the client simulates. {@code k} = killing damage / health before
 * the blow; {@code k >= DISMEMBER} => pieces come off.
 */
public final class GlyphidRagdolls {

    public static final double DISMEMBER = 1.25;

    /** Blast throw m/s: {@code min(BASE + PER k, MAX)}, lifted. */
    private static final double BLAST_BASE = 3.0, BLAST_PER = 3.0, BLAST_MAX = 14.0, BLAST_LIFT = 0.4;
    /** Joint cut chance per blast: {@code min((k - FROM) RATE, MAX)}; torso joints half. */
    private static final double CUT_BLAST_FROM = 0.7, CUT_BLAST_RATE = 0.5, CUT_BLAST_MAX = 0.7;
    /** Hit: struck body m/s, whole body m/s. */
    private static final double PUSH_BASE = 2.0, PUSH_PER = 2.0, PUSH_MAX = 10.0;
    private static final double KICK_BASE = 0.5, KICK_PER = 0.5, KICK_MAX = 3.0;
    /** Hit {@code k} past which the struck body's parent joint goes too. */
    private static final double CUT_HIT_DEEP = 2.5;
    /** Severed part m/s: {@code min(BASE + PER x damage / part allocation, MAX)}, lifted. */
    private static final double SEVER_BASE = 1.5, SEVER_PER = 1.5, SEVER_MAX = 8.0, SEVER_LIFT = 0.5;

    private GlyphidRagdolls() {
    }

    /**
     * @param lost    {@link GlyphidAnatomy.Part} bits severed while alive (already pieces)
     * @param drained part bits drained by the killing blow: cut off the corpse whatever {@code k}
     */
    public static void died(EntityGlyphid bug, DamageSource source, double k, boolean blast, int lost, int drained) {
        double s = bug.getGlyphidScale();
        Vec3 centre = bug.position().add(0, 0.5 * s, 0);
        RandomSource random = bug.getRandom();
        boolean dismember = k >= DISMEMBER;
        Vec3 kick = Vec3.ZERO, push = Vec3.ZERO;
        int body = -1, cuts = 0;
        if (blast) {
            kick = away(source, centre).scale(Math.min(BLAST_BASE + BLAST_PER * k, BLAST_MAX));
            double p = dismember ? Math.min((k - CUT_BLAST_FROM) * CUT_BLAST_RATE, CUT_BLAST_MAX) : 0;
            for (int j = 0; j < GlyphidSkeleton.JOINTS; j++) {
                boolean torso = GlyphidSkeleton.JOINT_CHILD[j] <= GlyphidSkeleton.ABDOMEN;
                if (random.nextDouble() < (torso ? p * 0.5 : p)) {
                    cuts |= 1 << j;
                }
            }
        } else {
            Strike strike = strike(source, centre, s);
            if (strike != null) {
                kick = strike.dir.scale(Math.min(KICK_BASE + KICK_PER * k, KICK_MAX));
                push = strike.dir.scale(Math.min(PUSH_BASE + PUSH_PER * k, PUSH_MAX));
                Vector3d mesh = new Vector3d(strike.at.x - bug.getX(), strike.at.y - bug.getY(), strike.at.z - bug.getZ())
                        .rotateY(Math.toRadians(bug.yBodyRot)).div(s);
                body = GlyphidSkeleton.nearest(mesh, GlyphidAnatomy.bodies(bug.lost()));
                if (dismember) {
                    int j = Math.max(GlyphidSkeleton.PARENT_JOINT[body], 0);
                    cuts |= 1 << j;
                    int up = GlyphidSkeleton.PARENT_JOINT[GlyphidSkeleton.JOINT_PARENT[j]];
                    if (k >= CUT_HIT_DEEP && up >= 0) {
                        cuts |= 1 << up;
                    }
                }
            }
        }
        for (GlyphidAnatomy.Part p : GlyphidAnatomy.Part.VALUES) {
            if ((drained & ~lost & p.bit()) != 0) {
                cuts |= 1 << attach(p);
            }
        }
        bug.addTag(Ragdolls.CLIENT_CORPSE);
        PacketDistributor.sendToPlayersTrackingEntity(bug, new GlyphidDeathPacket(bug.getId(), (float) kick.x, (float) kick.y,
                (float) kick.z, body, (float) push.x, (float) push.y, (float) push.z, cuts, random.nextInt(), lost));
    }

    /** {@code part} came off a living bug. @param k damage / part allocation */
    public static void sever(EntityGlyphid bug, GlyphidAnatomy.Part part, @Nullable DamageSource source, double k,
                             boolean blast) {
        double s = bug.getGlyphidScale();
        Vec3 centre = bug.position().add(0, 0.5 * s, 0);
        Vec3 dir;
        if (source == null) {
            dir = new Vec3(0, 1, 0);
        } else if (blast) {
            dir = away(source, centre);
        } else {
            Strike strike = strike(source, centre, s);
            dir = strike == null ? new Vec3(0, 1, 0) : strike.dir.add(0, SEVER_LIFT, 0).normalize();
        }
        Vec3 v = dir.scale(Math.min(SEVER_BASE + SEVER_PER * k, SEVER_MAX));
        PacketDistributor.sendToPlayersTrackingEntity(bug, new GlyphidSeverPacket(bug.getId(), part.ordinal(), (float) v.x,
                (float) v.y, (float) v.z, bug.getRandom().nextInt()));
    }

    /** Joint holding {@code part} to the rest. */
    private static int attach(GlyphidAnatomy.Part part) {
        for (int b : GlyphidSkeleton.indices(part.bodies)) {
            int j = GlyphidSkeleton.PARENT_JOINT[b];
            if (j >= 0 && (part.bodies & 1 << GlyphidSkeleton.JOINT_PARENT[j]) == 0) {
                return j;
            }
        }
        throw new IllegalArgumentException(part + " has no attaching joint");
    }

    private static Vec3 away(DamageSource source, Vec3 centre) {
        Vec3 from = source instanceof AhfHitSource hit ? hit.hitFrom() : source.getSourcePosition();
        Vec3 away = from == null ? Vec3.ZERO : centre.subtract(from);
        return away.lengthSqr() < 1.0e-6 ? new Vec3(0, 1, 0) : away.normalize().add(0, BLAST_LIFT, 0).normalize();
    }

    private record Strike(Vec3 dir, Vec3 at) {
    }

    @Nullable
    private static Strike strike(DamageSource source, Vec3 centre, double s) {
        Vec3 dir = null, at = null;
        Entity direct = source.getDirectEntity();
        if (source instanceof AhfHitSource hit) {
            dir = hit.hitTo().subtract(hit.hitFrom());
            at = nearest(hit.hitFrom(), hit.hitTo(), centre);
        } else if (direct != null && direct != source.getEntity()) {
            dir = direct.getDeltaMovement();
            at = direct.position();
        } else if (source.getSourcePosition() != null) {
            dir = centre.subtract(source.getSourcePosition());
        }
        if (dir == null || dir.lengthSqr() <= 1.0e-8) {
            return null;
        }
        dir = dir.normalize();
        return new Strike(dir, at != null ? at : centre.subtract(dir.scale(0.3 * s)));
    }

    private static Vec3 nearest(Vec3 from, Vec3 to, Vec3 target) {
        Vec3 d = to.subtract(from);
        double len = d.lengthSqr();
        double t = len < 1.0e-9 ? 0 : Mth.clamp(target.subtract(from).dot(d) / len, 0.0, 1.0);
        return from.add(d.scale(t));
    }
}
