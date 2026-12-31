package com.wf.wflib.warhead.api;

import com.wf.wflib.core.api.Ground;
import com.mojang.logging.LogUtils;
import com.wf.wflib.missile.api.MissileEntity;
import com.wf.wflib.missile.api.MissileModels;
import com.wf.wflib.explosion.api.ExplosionAEF;
import com.wf.wflib.missile.api.FlightStages;
import com.wf.wflib.explosion.api.ExplosionCreator;
import com.wf.wflib.missile.api.SwarmManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.UUID;
import com.wf.wflib.missile.api.MissileContent;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;

/**
 * Recursive fragmentation warhead: instead of exploding, a missile splits into a spread of smaller
 * <em>missilelets</em> that each fly their own terminal dive, and each of <em>those</em> splits again, until the
 * leaf generation finally detonates.
 */
public final class RecursiveFrag {

    /**
     * Registered warhead id (also selectable from the dispenser GUI).
     */
    public static final ResourceLocation ID = Ids.of(WFLib.MODID, "recursive_frag");
    // DEBUG: logs the split geometry so it's clear whether the child aim points land on ground or in mid-air.
    private static final Logger LOGGER = LogUtils.getLogger();
    /**
     * Default generations for a GUI-launched recursive missile: splits, those split, then a blast.
     */
    public static final int DEFAULT_DEPTH = 2;
    /**
     * Missilelets spawned per split, clamped from the missile's fragment count.
     */
    private static final int MIN_CHILDREN = 2;
    private static final int MAX_CHILDREN = 5;
    /**
     * Small submunition airframe the missilelets fly as: a scaled-down cluster warhead, distinct from (and smaller
     * than) the parent {@code cluster} model, since each missilelet only carries a fraction of the original
     * payload.
     */
    private static final ResourceLocation CHILD_MODEL = MissileModels.rl("cluster_part");
    /**
     * Missilelet cruise/dive speed (blocks/tick) and the outward burst speed at the moment of splitting.
     */
    private static final double CHILD_SPEED = 2.0;
    private static final double SPREAD_SPEED = 3.0;
    /**
     * Line-of-sight pursuit. AttackStage FORBIDDEN: 80-90° dive line from a split beside the aim => orbit; aim
     * uphill of the split => never descends.
     */
    private static final ResourceLocation CHILD_ATTACK = FlightStages.rl("direct");
    private static final float CHILD_HEALTH = 10.0f;
    /**
     * Leaf (final generation) blast radius: kept small; a full cluster is many of these.
     */
    private static final float LEAF_BLAST_RADIUS = 4.0f;

    private RecursiveFrag() {
    }

    /**
     * Airburst altitude (blocks above the target's Y) at which a missile of the given remaining split depth fuzes
     * and splits.
     */
    public static float splitAltitude(int depth) {
        return depth > 0 ? depth * 6.0f + 4.0f : 0.0f; // depth2 -> 16, depth1 -> 10, leaf -> 0 (contact)
    }

    /**
     * Horizontal radius the child aimpoints are scattered over (wider for the earlier, higher splits).
     */
    private static double scatterRadius(int childDepth) {
        return (childDepth + 1) * 12.0; // depth1 children ~24, depth0 grandchildren ~12
    }

    /**
     * Warhead entry point (registered as {@link #ID}).
     */
    public static void detonate(WarheadCarrier source, Vec3 pos) {
        Level level = source.level();
        if (level.isClientSide) {
            return;
        }
        if (source instanceof MissileEntity missile && missile.swarm().getSplitDepth() > 0) {
            split(missile, pos);
        } else {
            leafBlast(level, pos, source instanceof MissileEntity m ? m : source.exploder(), source.igniterFactionId());
        }
    }

    private static void split(MissileEntity parent, Vec3 pos) {
        Level level = parent.level();
        Ground ground = Ground.of(level);
        RandomSource rng = level.random;

        int childDepth = parent.swarm().getSplitDepth() - 1;
        int count = Mth.clamp(parent.getFragmentCount(), MIN_CHILDREN, MAX_CHILDREN);
        float childOffset = splitAltitude(childDepth);
        double radius = scatterRadius(childDepth);
        Vec3 target = parent.flight().getTarget();

        long swarm = parent.swarm().getSwarmId();
        if (swarm == 0L) {
            swarm = SwarmManager.newId(level);
        }
        // Inherit the launcher's control id so the whole cluster (and sibling launches) stay friendly.
        UUID control = parent.getControlId();

        // All missiles share a single entity type; the model is chosen per-missile (here: the micro frame).
        EntityType<? extends Projectile> type = MissileContent.STEALTH_MISSILE.get();

        double baseAngle = rng.nextDouble() * Math.PI * 2.0;
        double stepAngle = (Math.PI * 2.0) / count;

        int groundUnderParentTarget = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                Mth.floor(target.x), Mth.floor(target.z));
        LOGGER.info("[SPLIT parent={} swarm={} depth={} -> {} children] splitPos=({},{},{}) parentTgt=({},{},{}) "
                        + "childOffset={} scatterR={} groundUnderTgt={} tgtAGL={}",
                parent.getId(), swarm, parent.swarm().getSplitDepth(), count,
                fmt(pos.x), fmt(pos.y), fmt(pos.z), fmt(target.x), fmt(target.y), fmt(target.z),
                fmt(childOffset), fmt(radius), groundUnderParentTarget, fmt(target.y - groundUnderParentTarget));

        for (int i = 0; i < count; i++) {
            double angle = baseAngle + i * stepAngle + (rng.nextDouble() - 0.5) * stepAngle * 0.4;
            double r = radius * (0.7 + 0.3 * rng.nextDouble());
            double hx = Math.cos(angle);
            double hz = Math.sin(angle);
            Vec3 scattered = ground.real(target, target.add(hx * r, 0.0, hz * r));
            double childX = scattered.x;
            double childZ = scattered.z;
            int childGroundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    Mth.floor(childX), Mth.floor(childZ));
            // Heightmap = first air above the surface: LOS onto it grazes the ground, then flies on level.
            Vec3 childTarget = new Vec3(childX, childGroundY - 0.5, childZ);

            MissileEntity child = MissileEntity.builder(type, level)
                    .model(CHILD_MODEL)
                    .target(childTarget)
                    .splitDepth(childDepth)
                    .swarmId(swarm)
                    .controlId(control)
                    .detonation(ID)
                    .startInAttack()
                    .attackStage(CHILD_ATTACK)
                    // Split on contact => children start on the ground, inside the arming distance.
                    .startArmed()
                    .explosionOffset(childOffset)
                    .fragmentCount(count)
                    .cruiseSpeed(CHILD_SPEED)
                    .health(CHILD_HEALTH)
                    .build();

            child.moveTo(pos.x, pos.y, pos.z, 0.0f, 0.0f);
            Vec3 los = childTarget.subtract(pos);
            child.setDeltaMovement(los.lengthSqr() < 1.0E-6 ? new Vec3(0.0, -SPREAD_SPEED, 0.0)
                    : los.normalize().scale(SPREAD_SPEED));
            level.addFreshEntity(child);

            LOGGER.info("  child={} depth={} tgt=({},{},{}) groundUnderTgt={} tgtAGL={} (aimpoint {})",
                    child.getId(), childDepth, fmt(childTarget.x), fmt(childTarget.y), fmt(childTarget.z),
                    childGroundY, fmt(childTarget.y - childGroundY),
                    childTarget.y - childGroundY > 1.0 ? "IN AIR" : "on ground");
        }

        ExplosionCreator.composeEffectSmall(level, pos.x, pos.y, pos.z);
    }

    private static String fmt(double v) {
        return String.format("%.1f", v);
    }

    /** {@code exploder} = the leaf: siblings skip same-swarm blasts (see MissileDamage#hurt). */
    private static void leafBlast(Level level, Vec3 pos, @Nullable Entity exploder, UUID igniterFaction) {
        new ExplosionAEF(level, pos.x, pos.y, pos.z, LEAF_BLAST_RADIUS, exploder)
                .makeStandard()
                .igniterFaction(igniterFaction)
                .explode();
        ExplosionCreator.composeEffectSmall(level, pos.x, pos.y, pos.z);
    }
}
