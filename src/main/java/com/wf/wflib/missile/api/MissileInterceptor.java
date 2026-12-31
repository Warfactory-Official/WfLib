package com.wf.wflib.missile.api;

import com.wf.wflib.core.api.Turn;
import com.wf.wflib.core.api.Ground;
import com.wf.wflib.audio.api.AudioCategory;
import com.wf.wflib.audio.api.Blasts;
import com.wf.wflib.audio.api.WfAudio;
import com.wf.wflib.core.api.ViewRange;
import com.wf.wflib.explosion.api.BlastParticles;
import com.wf.wflib.missile.api.MissileEntity.InterceptMode;
import com.wf.wflib.recon.api.ContactClass;
import com.wf.wflib.sim.api.SimTargets;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import com.wf.wflib.platform.nbt.Nbt;

/** Interceptor role: acquire an air target, fly a lead point, roll the kill on closest approach. */
public final class MissileInterceptor {

    private final MissileEntity missile;

    boolean active;
    InterceptMode mode = InterceptMode.NEAREST;
    @Nullable
    UUID lockTargetId;
    float chance = MissileConfig.defaultInterceptChance();
    @Nullable
    private UUID currentTargetId;
    private int noTargetTicks;
    /** No timed intercept exists: only cutting across the target's path, rolled at a reduced chance. */
    private boolean crossingShot;

    public MissileInterceptor(MissileEntity missile) {
        this.missile = missile;
    }

    /**
     * Targets claimed by interceptors in {@code missiles}, as seen by claimant {@code selfId}
     * ({@link Integer#MAX_VALUE} = a battery, yields to all). LOCK always claims; NEAREST claims its current target
     * only against higher-id peers => one keeps a shared target, the rest divert, no mutual swapping.
     */
    public static Set<UUID> claimedTargets(List<MissileEntity> missiles, int selfId) {
        Set<UUID> claimed = new HashSet<>();
        for (MissileEntity o : missiles) {
            MissileInterceptor i = o.interceptor();
            if (!i.active || o.getId() == selfId) {
                continue;
            }
            if (i.mode == InterceptMode.LOCK && i.lockTargetId != null) {
                claimed.add(i.lockTargetId);
            } else if (i.currentTargetId != null && o.getId() < selfId) {
                claimed.add(i.currentTargetId);
            }
        }
        return claimed;
    }

    public boolean isActive() {
        return this.active;
    }

    /** LOCK target, or null (NEAREST). */
    @Nullable
    public UUID lockTarget() {
        return this.mode == InterceptMode.LOCK ? this.lockTargetId : null;
    }

    public float getChance() {
        return this.chance;
    }

    /** Switch to LOCK on one target. */
    public void setLock(UUID targetId) {
        this.mode = InterceptMode.LOCK;
        this.lockTargetId = targetId;
    }

    /**
     * Stay registered as a listener, resolve the target, aim at the lead point.
     * @return false if the interceptor removed itself this tick
     */
    boolean update(ServerLevel level, Vec3 currentPos) {
        MissileListenerData.get(level).register(this.missile.getUUID(), this.missile);
        if (this.missile.tickCount >= MissileSimConfig.INTERCEPTOR_LIFETIME_TICKS) {
            this.missile.fuze().detonate(currentPos, true);
            return false;
        }
        Ground ground = Ground.of(level);
        InterceptTarget target = this.resolveTarget(level, currentPos);
        if (target == null) {
            this.currentTargetId = null;
            if (++this.noTargetTicks > MissileSimConfig.INTERCEPTOR_LOST_TARGET_TICKS) {
                this.missile.fuze().detonate(currentPos, true);
                return false;
            }
            Vec3 vel = this.missile.getDeltaMovement();
            Vec3 dir = vel.lengthSqr() > 1.0E-6 ? vel.normalize() : new Vec3(0.0, 1.0, 0.0);
            this.missile.flight().setTarget(ground.real(currentPos, currentPos.add(dir.scale(32.0))));
            return true;
        }
        this.currentTargetId = target.interceptEntity().getUUID();
        this.noTargetTicks = 0;
        this.missile.flight().setTarget(ground.real(currentPos, this.leadPoint(ground, currentPos, target)));
        return true;
    }

    /**
     * LOCK: exactly the lock target (any side). NEAREST: closest live hostile non-interceptor in acquire range;
     * native non-missile targets only if drones, adapted ones ({@link InterceptTargets}) of any class.
     */
    @Nullable
    private InterceptTarget resolveTarget(ServerLevel level, Vec3 currentPos) {
        if (this.mode == InterceptMode.LOCK) {
            InterceptTarget t = this.lockTargetId == null ? null : InterceptTargets.of(level.getEntity(this.lockTargetId));
            if (t != null && t.interceptEngageable()) {
                SimTargets.keep(t.interceptEntity());
                return t;
            }
            return null;
        }
        double r = MissileConfig.interceptorAcquireRange();
        AABB box = this.missile.getBoundingBox().inflate(r);
        Ground ground = Ground.of(level);
        List<MissileEntity> missiles = new ArrayList<>();
        List<InterceptTarget> nearby = new ArrayList<>();
        for (AABB area : ground.areas(box)) {
            missiles.addAll(level.getEntitiesOfClass(MissileEntity.class, area, MissileEntity::isAlive));
            for (Entity e : level.getEntities(this.missile, area, e -> e.isAlive() && !(e instanceof MissileEntity))) {
                if (e instanceof InterceptTarget t) {
                    if (t.interceptClass() == ContactClass.DRONE) {
                        nearby.add(t);
                    }
                } else {
                    InterceptTarget t = InterceptTargets.adapted(e);
                    if (t != null) {
                        nearby.add(t);
                    }
                }
            }
        }
        nearby.addAll(missiles);
        Set<UUID> claimed = claimedTargets(missiles, this.missile.getId());
        InterceptTarget best = null;
        InterceptTarget fallback = null;
        double bestSq = r * r;
        double fallbackSq = r * r;
        for (InterceptTarget t : nearby) {
            if (t == this.missile || !t.interceptEngageable() || this.missile.isFriendly(t)) {
                continue;
            }
            Entity entity = t.interceptEntity();
            double dsq = ground.distanceSq(currentPos, entity.position());
            if (t instanceof MissileEntity m && !m.signature().detectableAt(dsq, r)) {
                continue;
            }
            if (dsq <= fallbackSq) {
                fallbackSq = dsq;
                fallback = t;
            }
            if (!claimed.contains(entity.getUUID()) && dsq <= bestSq) {
                bestSq = dsq;
                best = t;
            }
        }
        return best != null ? best : fallback;
    }

    /** Aim so a run at cruise speed meets the target's straight-line motion; else cut across its path. */
    private Vec3 leadPoint(Ground ground, Vec3 currentPos, InterceptTarget target) {
        Entity entity = target.interceptEntity();
        Turn there = ground.view(currentPos.x, currentPos.z, entity.getX(), entity.getZ());
        Vec3 tPos = there.point(entity.getBoundingBox().getCenter());
        Vec3 vt = there.direction(entity.getDeltaMovement());
        Vec3 d = tPos.subtract(currentPos);
        double t = Lead.time(d, vt, this.missile.flight().getCruiseSpeed());
        if (t > 0.0) {
            this.crossingShot = false;
            return tPos.add(vt.scale(t));
        }
        this.crossingShot = true;
        double vlen2 = vt.lengthSqr();
        if (vlen2 < 1.0E-8) {
            return tPos;
        }
        double u = Math.max(0.0, -d.dot(vt) / vlen2);
        return tPos.add(vt.scale(u));
    }

    /**
     * Closest-approach kill test over this tick's motion.
     * @return true if resolved (kill or spent); caller stops ticking
     */
    boolean tryIntercept(Vec3 currentPos) {
        if (this.currentTargetId == null || !(this.missile.level() instanceof ServerLevel level)) {
            return false;
        }
        InterceptTarget tgt = InterceptTargets.of(level.getEntity(this.currentTargetId));
        if (tgt == null || !tgt.interceptEngageable()) {
            return false;
        }
        Entity tgtEntity = tgt.interceptEntity();
        Vec3 iV = this.missile.getDeltaMovement();
        Ground ground = Ground.of(level);
        Turn there = ground.view(currentPos.x, currentPos.z, tgtEntity.getX(), tgtEntity.getZ());
        Vec3 tEnd = there.point(tgtEntity.getBoundingBox().getCenter());
        Vec3 tV = there.direction(tgtEntity.getDeltaMovement());
        Vec3 rp = tEnd.subtract(tV).subtract(currentPos);
        Vec3 rv = tV.subtract(iV);
        double rv2 = rv.lengthSqr();
        double tStar = rv2 < 1.0E-9 ? 0.0 : Mth.clamp(-rp.dot(rv) / rv2, 0.0, 1.0);
        if (rp.add(rv.scale(tStar)).length() > MissileConfig.interceptorKillRadius()) {
            return false;
        }
        Vec3 point = currentPos.add(iV.scale(tStar));
        float chance = this.crossingShot
                ? this.chance * MissileConfig.interceptorCrossingHitFactor() : this.chance;
        boolean kill = level.random.nextFloat() < chance;
        if (kill && tgt.interceptEvade(this.missile.flight().getCruiseSpeed(),
                ground.seen(tgtEntity.position(), this.missile.position()))) {
            kill = false;
        }
        burst(level, ground.real(currentPos, point), kill);
        if (MissileConfig.interceptorChipMode()) {
            tgt.interceptDamage(kill ? MissileConfig.interceptorHitDamage() : MissileConfig.interceptorGrazeDamage());
        } else if (kill) {
            tgt.interceptKill();
        }
        this.missile.fuze().detonate(point, true);
        return true;
    }

    /** Readable at range: big burst + boom on a kill, small puff + pop on a miss. */
    private static void burst(ServerLevel level, Vec3 p, boolean kill) {
        double range = ViewRange.fx();
        BlastParticles.burst(level, ParticleTypes.EXPLOSION, p.x, p.y, p.z, kill ? 3 : 1, 1.0, 1.0, 1.0, 0.0, range);
        BlastParticles.burst(level, ParticleTypes.FLAME, p.x, p.y, p.z, kill ? 24 : 6, 1.4, 1.4, 1.4, 0.06, range);
        BlastParticles.burst(level, ParticleTypes.LARGE_SMOKE, p.x, p.y, p.z, kill ? 14 : 5, 1.6, 1.6, 1.6, 0.02, range);
        WfAudio.at(level, p, AudioCategory.EXPLOSIONS, kill ? Blasts.small() : Blasts.pop(150, 1.5F));
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("Active", this.active);
        tag.putString("Mode", this.mode.name());
        if (this.lockTargetId != null) {
            Nbt.putUUID(tag, "LockTargetId", this.lockTargetId);
        }
        tag.putFloat("Chance", this.chance);
        tag.putInt("NoTargetTicks", this.noTargetTicks);
        return tag;
    }

    public void load(CompoundTag tag) {
        this.active = Nbt.getBoolean(tag, "Active");
        this.mode = InterceptMode.valueOf(Nbt.getString(tag, "Mode"));
        this.lockTargetId = Nbt.hasUUID(tag, "LockTargetId") ? Nbt.getUUID(tag, "LockTargetId") : null;
        this.chance = Nbt.getFloat(tag, "Chance");
        this.noTargetTicks = Nbt.getInt(tag, "NoTargetTicks");
    }
}
