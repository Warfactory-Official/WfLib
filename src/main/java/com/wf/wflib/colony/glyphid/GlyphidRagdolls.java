package com.wf.wflib.colony.glyphid;

import com.wf.ahf.hit.AhfHitSource;
import com.wf.wflib.colony.GlyphidDeathPacket;
import com.wf.wflib.colony.api.EntityGlyphid;
import com.wf.wflib.ragdoll.api.Ragdolls;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3d;

/**
 * Server half of glyphid corpses: killing blow -> throw + severed joints, one packet; the client simulates. Strength
 * {@code k} = killing damage / max health.
 */
public final class GlyphidRagdolls {

    /** Blast throw m/s: {@code min(BASE + PER k, MAX)}, lifted. */
    private static final double BLAST_BASE = 3.0, BLAST_PER = 6.0, BLAST_MAX = 14.0, BLAST_LIFT = 0.4;
    /** Joint cut chance per blast: {@code min((k - FROM) RATE, MAX)}; torso joints half. */
    private static final double CUT_BLAST_FROM = 0.6, CUT_BLAST_RATE = 0.5, CUT_BLAST_MAX = 0.7;
    /** Hit: struck body m/s, whole body m/s. */
    private static final double PUSH_BASE = 2.0, PUSH_PER = 4.0, PUSH_MAX = 10.0;
    private static final double KICK_BASE = 0.5, KICK_PER = 1.0, KICK_MAX = 3.0;
    /** Hit {@code k} severing the struck body; past DEEP also its parent. */
    private static final double CUT_HIT = 0.75, CUT_HIT_DEEP = 2.0;

    private GlyphidRagdolls() {
    }

    public static void died(EntityGlyphid bug, DamageSource source, float damage, boolean blast) {
        double k = damage / Math.max(1.0F, bug.getMaxHealth());
        double s = bug.getGlyphidScale();
        Vec3 centre = bug.position().add(0, 0.5 * s, 0);
        RandomSource random = bug.getRandom();
        Vec3 kick = Vec3.ZERO, push = Vec3.ZERO;
        int body = -1, cuts = 0;
        if (blast) {
            Vec3 from = source.getSourcePosition();
            Vec3 away = from == null ? Vec3.ZERO : centre.subtract(from);
            Vec3 dir = away.lengthSqr() < 1.0e-6 ? new Vec3(0, 1, 0) : away.normalize().add(0, BLAST_LIFT, 0).normalize();
            kick = dir.scale(Math.min(BLAST_BASE + BLAST_PER * k, BLAST_MAX));
            double p = Math.min((k - CUT_BLAST_FROM) * CUT_BLAST_RATE, CUT_BLAST_MAX);
            for (int j = 0; j < GlyphidSkeleton.JOINTS; j++) {
                boolean torso = GlyphidSkeleton.JOINT_CHILD[j] <= GlyphidSkeleton.ABDOMEN;
                if (random.nextDouble() < (torso ? p * 0.5 : p)) {
                    cuts |= 1 << j;
                }
            }
        } else {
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
            if (dir != null && dir.lengthSqr() > 1.0e-8) {
                dir = dir.normalize();
                if (at == null) {
                    at = centre.subtract(dir.scale(0.3 * s));
                }
                kick = dir.scale(Math.min(KICK_BASE + KICK_PER * k, KICK_MAX));
                push = dir.scale(Math.min(PUSH_BASE + PUSH_PER * k, PUSH_MAX));
                Vector3d mesh = new Vector3d(at.x - bug.getX(), at.y - bug.getY(), at.z - bug.getZ())
                        .rotateY(Math.toRadians(bug.yBodyRot)).div(s);
                body = GlyphidSkeleton.nearest(mesh);
                if (k >= CUT_HIT) {
                    int j = Math.max(GlyphidSkeleton.PARENT_JOINT[body], 0);
                    cuts |= 1 << j;
                    int up = GlyphidSkeleton.PARENT_JOINT[GlyphidSkeleton.JOINT_PARENT[j]];
                    if (k >= CUT_HIT_DEEP && up >= 0) {
                        cuts |= 1 << up;
                    }
                }
            }
        }
        bug.addTag(Ragdolls.CLIENT_CORPSE);
        PacketDistributor.sendToPlayersTrackingEntity(bug, new GlyphidDeathPacket(bug.getId(), (float) kick.x, (float) kick.y,
                (float) kick.z, body, (float) push.x, (float) push.y, (float) push.z, cuts, random.nextInt()));
    }

    private static Vec3 nearest(Vec3 from, Vec3 to, Vec3 target) {
        Vec3 d = to.subtract(from);
        double len = d.lengthSqr();
        double t = len < 1.0e-9 ? 0 : Mth.clamp(target.subtract(from).dot(d) / len, 0.0, 1.0);
        return from.add(d.scale(t));
    }
}
