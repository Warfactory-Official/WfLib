package com.wf.wflib.explosion.api;

import com.wf.wflib.damage.api.BodyImpulses;
import net.minecraft.server.level.ServerPlayer;
import com.wf.wflib.damage.api.BlastDamageSource;
import com.wf.wflib.explosion.BlastCorpses;
import com.wf.wflib.explosion.debug.ExplosionTrace;
import com.wf.wflib.core.api.HitRouter;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Comparator;
import org.slf4j.Logger;
import net.minecraft.core.Direction;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Range = nearest AABB point (not centre); density = max over up to 7 LOS probes (vanilla: 1). */
public class EntityProcessorCross implements IEntityProcessor {

    private static final Logger LOGGER = LogUtils.getLogger();
    /** Entity-stage radius cap; beyond (or NaN) => stage refused. */
    public static final float MAX_RADIUS = 512.0F;
    /** Nearest-first cut when more entities are in reach. */
    public static final int MAX_ENTITIES = 2048;

    protected double nodeDist;
    protected IEntityRangeMutator range;
    protected ICustomDamageHandler damage;
    protected double knockbackMult = 1D;
    protected boolean allowSelfDamage = false;

    public EntityProcessorCross() {
        this(0);
    }

    /** @param nodeDist spacing of the 6 LOS probe nodes; {@code 0} => centre only */
    public EntityProcessorCross(double nodeDist) {
        this.nodeDist = nodeDist;
    }

    protected static double nearestSurfaceDistanceScaled(Entity entity, double x, double y, double z, float size) {
        AABB box = entity.getBoundingBox();
        double xDist = (box.minX <= x && box.maxX >= x) ? 0 : Math.min(Math.abs(box.minX - x), Math.abs(box.maxX - x));
        double yDist = (box.minY <= y && box.maxY >= y) ? 0 : Math.min(Math.abs(box.minY - y), Math.abs(box.maxY - y));
        double zDist = (box.minZ <= z && box.maxZ >= z) ? 0 : Math.min(Math.abs(box.minZ - z), Math.abs(box.maxZ - z));
        return Math.sqrt(xDist * xDist + yDist * yDist + zDist * zDist) / size;
    }

    protected static DamageSource explosionDamage(ExplosionAEF explosion) {
        return explosion.level.damageSources().explosion(explosion.compat);
    }

    protected static DamageSource blastSource(DamageSource base, ExplosionAEF explosion, Entity victim, Vec3 aim) {
        return BlastDamageSource.of(base, victim, new Vec3(explosion.posX, explosion.posY, explosion.posZ), aim, null);
    }

    public EntityProcessorCross setAllowSelfDamage() {
        this.allowSelfDamage = true;
        return this;
    }

    public EntityProcessorCross setKnockback(double mult) {
        this.knockbackMult = mult;
        return this;
    }

    @Override
    public Map<Player, Vec3> process(ExplosionAEF explosion, Level level, double x, double y, double z, float size) {
        Map<Player, Vec3> affectedPlayers = new HashMap<>();

        size = blastRadius(explosion, size);
        if (!(size <= MAX_RADIUS)) {
            LOGGER.error("Blast entity stage refused: radius {} (cap {}) at {},{},{}", size, MAX_RADIUS, x, y, z);
            return new HashMap<>();
        }

        AABB area = new AABB(x - size - 1, y - size - 1, z - size - 1, x + size + 1, y + size + 1, z + size + 1);
        List<Entity> list = level.getEntities(allowSelfDamage ? null : explosion.exploder, area);
        EventHooks.onExplosionDetonate(level, explosion.compat, list, size);

        if (list.size() > MAX_ENTITIES) {
            LOGGER.warn("Blast at {},{},{} radius {}: {} entities in reach, nearest {} processed", x, y, z, size,
                    list.size(), MAX_ENTITIES);
            list = new ArrayList<>(list);
            list.sort(Comparator.comparingDouble(e -> nearestSurfaceDistanceScaled(e, x, y, z, 1.0F)));
            list = list.subList(0, MAX_ENTITIES);
        }

        Vec3[] nodes = buildNodes(x, y, z);
        BlastExposure.Meter meter = new BlastExposure.Meter(new LoadedRays(level));

        // pass 1: knockback + record damage per entity
        Map<Entity, Float> damageMap = new HashMap<>();
        Map<Entity, Vec3> pushes = new HashMap<>();
        Map<Entity, Vec3> aims = new HashMap<>();
        List<BlastTarget> selfResolving = null;
        for (Entity entity : list) {
            double distanceScaled = nearestSurfaceDistanceScaled(entity, x, y, z, size);
            if (distanceScaled > 1.0D) {
                ExplosionTrace.victim(entity,
                        ExplosionTrace.Verdict.OUT_OF_RANGE, 0.0f);
                continue;
            }
            Vec3 aim = shapeAim(explosion, entity, x, y, z);
            if (aim == null) {
                ExplosionTrace.victim(entity,
                        ExplosionTrace.Verdict.OUTSIDE_CONE, 0.0f);
                continue;
            }

            double deltaX = entity.getX() - x;
            double deltaY = entity.getY() + entity.getEyeHeight() - y;
            double deltaZ = entity.getZ() - z;
            double distance = Math.sqrt(deltaX * deltaX + deltaY * deltaY + deltaZ * deltaZ);
            if (distance == 0.0D) continue;

            deltaX /= distance;
            deltaY /= distance;
            deltaZ /= distance;

            double density = 0;
            for (Vec3 node : nodes) {
                density = Math.max(density, meter.seen(node, entity.getBoundingBox()));
                if (density >= 1.0) break;
            }

            double knockback = (1.0D - distanceScaled) * density;
            float dmg = calculateDamage(distanceScaled, density, knockback, size);
            if (entity instanceof BlastTarget target) {
                if (selfResolving == null) {
                    selfResolving = new ArrayList<>();
                }
                selfResolving.add(target);
            } else {
                damageMap.merge(entity, dmg, Math::max);
                aims.put(entity, aim);
            }
            ExplosionTrace.victim(entity,
                    ExplosionTrace.Verdict.HIT, dmg);

            double enchKnockback = entity instanceof LivingEntity living
                    ? knockback * (1.0 - living.getAttributeValue(Attributes.EXPLOSION_KNOCKBACK_RESISTANCE))
                    : knockback;

            pushes.put(entity, new Vec3(deltaX * enchKnockback, deltaY * enchKnockback, deltaZ * enchKnockback));
            if (shouldDealKnockback(entity) && !(entity instanceof BlastTarget t && !t.pushedByBlast())) {
                Vec3 push = new Vec3(deltaX * enchKnockback * knockbackMult, deltaY * enchKnockback * knockbackMult,
                        deltaZ * enchKnockback * knockbackMult);
                HitRouter.apply(level, entity, () -> entity.setDeltaMovement(entity.getDeltaMovement().add(push)));
            }

            if (entity instanceof ServerPlayer victim) {
                Vec3 push = pushes.get(entity).scale(knockbackMult);
                HitRouter.apply(level, victim, () -> BodyImpulses.blast(victim, push));
            }
            if (entity instanceof Player player) {
                affectedPlayers.put(player, new Vec3(
                        deltaX * knockback * knockbackMult,
                        deltaY * knockback * knockbackMult,
                        deltaZ * knockback * knockbackMult));
            }
        }

        if (meter.degraded() > 0) {
            LOGGER.warn("Blast at {},{},{} radius {}: exposure work budget spent, {} boxes on one centre ray", x, y, z,
                    size, meter.degraded());
        }

        BlastDamageHooks.damage(this, explosion, level, x, y, z, size);

        if (selfResolving != null) {
            BlastPayload payload = explosion.payload();
            Vec3 centre = new Vec3(x, y, z);
            for (BlastTarget target : selfResolving) {
                if (target instanceof Entity entity) {
                    HitRouter.apply(level, entity, () -> target.blast(explosion, payload, centre));
                } else {
                    target.blast(explosion, payload, centre);
                }
            }
        }

        // pass 2: deal damage + any custom payload
        for (Map.Entry<Entity, Float> entry : damageMap.entrySet()) {
            Entity entity = entry.getKey();
            float amount = entry.getValue();
            Vec3 aim = aims.get(entity);
            Vec3 push = pushes.get(entity);
            double scaled = damage == null ? 0.0 : nearestSurfaceDistanceScaled(entity, x, y, z, size);
            HitRouter.apply(level, entity, () -> hurt(explosion, entity, amount, aim, push, scaled));
        }

        return affectedPlayers;
    }

    /** Pass 2 for one victim; on the victim's owner. */
    private void hurt(ExplosionAEF explosion, Entity entity, float amount, Vec3 aim, Vec3 push, double scaled) {
        boolean alive = entity.isAlive();
        attackEntity(entity, explosion, amount, aim);
        if (alive && !entity.isAlive() && entity instanceof LivingEntity corpse && shouldDealKnockback(entity)) {
            BlastCorpses.launch(corpse, push);
        }
        if (damage != null) {
            damage.handleAttack(explosion, entity, scaled);
        }
    }

    /** Entity-damage reach = 2x size, after any range mutator. */
    @Override
    public float blastRadius(ExplosionAEF explosion, float size) {
        float radius = size * 2.0F;
        return range != null ? range.mutateRange(explosion, radius) : radius;
    }

    /** {@link #isWithinBlastShape}, for callers outside the hierarchy. */
    public boolean withinShape(ExplosionAEF explosion, double px, double py, double pz, double x, double y, double z) {
        return isWithinBlastShape(explosion, px, py, pz, x, y, z);
    }

    private Vec3[] buildNodes(double x, double y, double z) {
        if (nodeDist <= 0) {
            return new Vec3[]{new Vec3(x, y, z)};
        }
        Vec3[] nodes = new Vec3[7];
        Direction[] dirs = Direction.values();
        for (int i = 0; i < 6; i++) {
            Direction d = dirs[i];
            nodes[i] = new Vec3(x + d.getStepX() * nodeDist, y + d.getStepY() * nodeDist, z + d.getStepZ() * nodeDist);
        }
        nodes[6] = new Vec3(x, y, z);
        return nodes;
    }

    /** Override for a different damage pipeline; {@code aim} = struck point ({@link #shapeAim}). */
    public void attackEntity(Entity entity, ExplosionAEF explosion, float amount, Vec3 aim) {
        entity.hurt(blastSource(explosionDamage(explosion), explosion, entity, aim), amount);
    }

    /** Vanilla-style scaling damage; override for flat/other falloff. */
    public float calculateDamage(double distanceScaled, double density, double knockback, float size) {
        return (int) ((knockback * knockback + knockback) / 2.0D * 8.0D * size + 1.0D);
    }

    /** Override to exempt entities (e.g. projectiles) from knockback. */
    protected boolean shouldDealKnockback(Entity entity) {
        return true;
    }

    /** Shape gate, checked after the spherical range cull: point of the box inside the shape; null = outside. */
    @Nullable
    protected Vec3 shapeAim(ExplosionAEF explosion, Entity entity, double x, double y, double z) {
        Vec3 centre = entity.getBoundingBox().getCenter();
        return isWithinBlastShape(explosion, centre.x, centre.y, centre.z, x, y, z) ? centre : null;
    }

    /** Position variant: for callers without a bounding box (e.g. a sim victim). */
    protected boolean isWithinBlastShape(ExplosionAEF explosion, double px, double py, double pz,
                                         double x, double y, double z) {
        return true;
    }

    public EntityProcessorCross withRangeMod(float mod) {
        this.range = (explosion, range) -> range * mod;
        return this;
    }

    public EntityProcessorCross withRange(IEntityRangeMutator range) {
        this.range = range;
        return this;
    }

    public EntityProcessorCross withDamageMod(ICustomDamageHandler damage) {
        this.damage = damage;
        return this;
    }
}
