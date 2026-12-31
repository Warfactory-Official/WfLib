package com.wf.wflib.missile.api;

import net.minecraft.world.phys.AABB;
import com.wf.wflib.core.api.Turn;
import com.wf.wflib.core.api.Ground;
import com.wf.wflib.damage.api.event.ProjectileStrikeEvent;
import com.wf.wflib.damage.api.Threat;
import com.wf.wflib.damage.api.ThreatKind;
import com.wf.wflib.damage.api.DamageClass;
import com.wf.wflib.damage.api.WFDamageSources;
import com.wf.wflib.explosion.api.BlastPayload;
import com.wf.wflib.explosion.api.BlastTarget;
import com.wf.wflib.core.api.HitRouter;
import com.wf.wflib.round.api.StrikeRelay;
import com.wf.wflib.warhead.api.Warheads;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;
import com.wf.wflib.platform.nbt.Nbt;

/** Warhead, arming, fuze: what happens where the missile ends. */
public final class MissileFuze {

    private static final double ARMING_DISTANCE_SQ = MissileEntity.ARMING_DISTANCE * MissileEntity.ARMING_DISTANCE;
    /** Armed regardless of distance after this many ticks (a launch that never clears its launcher). */
    private static final int ARMING_FAILSAFE_TICKS = 100;

    private final MissileEntity missile;

    ResourceLocation detonationId = Warheads.defaultId();
    Warheads.Detonation detonation = Warheads.STANDARD;
    int fragmentCount = MissileEntity.DEFAULT_FRAGMENT_COUNT;
    int impactPreloadRadius = MissileEntity.DEFAULT_IMPACT_PRELOAD_RADIUS;
    /** Airburst range to the aim point; 0 = contact. */
    float explosionOffset;
    boolean armed;
    /** Contact fuze failed once: never strikes again. */
    boolean fuseFailed;
    private boolean detonated;
    /** Hit point of a strike whose armour answer is pending on the target's owner; else null. */
    @Nullable
    private Vec3 awaitingAt;
    private int awaitingSince;
    /** Goes off within this of any hittable entity; 0 = contact only. */
    float proximityRadius;
    /** Direct-hit damage to the struck entity, before the warhead; 0 = blast only. */
    float impactDamage;
    /** null = HEAT for a shaped charge, else HE. */
    @Nullable
    ThreatKind threatKind;
    /** 0 = airframe diameter. */
    float caliber;
    /** mm RHA. */
    float penetration;
    /** 0 = the warhead's authored size. */
    float blastSize;
    boolean breaksBlocks = true;

    public MissileFuze(MissileEntity missile) {
        this.missile = missile;
    }

    void setDetonation(ResourceLocation id) {
        this.detonationId = id;
        this.detonation = Warheads.get(id);
    }

    private Ground ground() {
        return Ground.of(this.missile.level());
    }

    /** Live once clear of the launcher (or after the failsafe). */
    public boolean isArmed() {
        if (this.armed) {
            return true;
        }
        Vec3 launch = this.missile.flight().launchPos();
        if (launch != null && this.missile.position().distanceToSqr(launch) >= ARMING_DISTANCE_SQ
                || this.missile.tickCount >= ARMING_FAILSAFE_TICKS) {
            this.armed = true;
        }
        return this.armed;
    }

    public boolean detonated() {
        return this.detonated;
    }

    public boolean fuseFailed() {
        return this.fuseFailed;
    }

    /**
     * Airburst: in ATTACK, slant range to aim <= {@link #explosionOffset}. Height-only FORBIDDEN: shallow/uphill
     * approach => fuzes at ATTACK entry, short of / below the aim.
     */
    boolean airburstDue(Vec3 target) {
        double r = this.explosionOffset;
        return r > 0.0 && this.missile.flight().getPhase() == MissileEntity.Phase.ATTACK
                && this.ground().distanceSq(this.missile.position(), target) <= r * r;
    }

    /** Any hittable entity within {@link #proximityRadius}. */
    boolean proximityDue(ServerLevel level) {
        if (this.proximityRadius <= 0.0f) {
            return false;
        }
        double r2 = (double) this.proximityRadius * this.proximityRadius;
        Vec3 at = this.missile.position();
        Ground ground = this.ground();
        for (AABB area : ground.areas(this.missile.getBoundingBox().inflate(this.proximityRadius))) {
            if (!level.getEntities(this.missile, area, e -> this.missile.isHitCandidate(e)
                    && e.getBoundingBox().distanceToSqr(ground.seen(e.position(), at)) <= r2).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    void impact(HitResult hit) {
        this.missile.recordEvent(WFEventType.IMPACTED, hit.getType().toString());
        if (hit instanceof EntityHitResult ehr && ehr.getEntity() instanceof MissileEntity other) {
            Vec3 pos = hit.getLocation();
            this.detonate(pos, true);
            other.fuze().detonate(pos, true);
            return;
        }
        Vec3 at = hit.getLocation();
        if (hit instanceof EntityHitResult ehr) {
            Entity target = ehr.getEntity();
            if (target instanceof BlastTarget && this.strikeAway(ehr, at)) {
                return;
            }
            at = settle(post(ehr, at), at);
            if (at == null) {
                return;
            }
        }
        this.detonate(at, false);
    }

    /**
     * Foreign-region {@link BlastTarget}: strike on its owner, missile holds still until the answer lands on its own
     * owner ({@link #resume}); {@link StrikeRelay#PARK_TICKS} else it goes off at the hit.
     * @return false: caller owns the target
     */
    private boolean strikeAway(EntityHitResult ehr, Vec3 at) {
        ServerLevel level = (ServerLevel) this.missile.level();
        this.awaitingAt = at;
        this.awaitingSince = this.missile.tickCount;
        boolean routed = StrikeRelay.start(level, ehr.getEntity(), () -> post(ehr, at), answer -> {
            if (!HitRouter.defer(level, this.missile, () -> this.resume(answer, at))) {
                this.resume(answer, at);
            }
        });
        if (!routed) {
            this.awaitingAt = null;
        }
        return routed;
    }

    /** Owner's answer; null = target removed, missile flies on. */
    private void resume(@Nullable ProjectileStrikeEvent answer, Vec3 at) {
        if (this.awaitingAt == null) {
            return;
        }
        this.awaitingAt = null;
        if (answer != null) {
            Vec3 burst = settle(answer, at);
            if (burst != null) {
                this.detonate(burst, false);
            }
        }
    }

    /** Missile thread, each tick: true while the answer is pending. */
    boolean awaiting() {
        if (this.awaitingAt == null) {
            return false;
        }
        if (this.missile.tickCount - this.awaitingSince > StrikeRelay.PARK_TICKS) {
            Vec3 at = this.awaitingAt;
            this.awaitingAt = null;
            this.detonate(at, false);
            return false;
        }
        return true;
    }

    /** Strike event + impact damage, on the thread that owns the target. */
    private ProjectileStrikeEvent post(EntityHitResult ehr, Vec3 at) {
        ProjectileStrikeEvent strike = NeoForge.EVENT_BUS.post(new ProjectileStrikeEvent(this.missile,
                ehr.getEntity(), at, this.missile.getDeltaMovement(), this.threat()));
        ProjectileStrikeEvent.Outcome outcome = strike.outcome();
        if (this.impactDamage > 0.0f && outcome != ProjectileStrikeEvent.Outcome.PASS
                && outcome != ProjectileStrikeEvent.Outcome.DUD) {
            Entity target = ehr.getEntity();
            HitRouter.apply(this.missile.level(), target, () -> target.hurt(WFDamageSources.create(this.missile.level(),
                    DamageClass.PHYSICAL, this.missile.getOwner(), this.missile, this.missile.igniterFactionId()),
                    this.impactDamage));
        }
        return strike;
    }

    /** Detonation point, null = missile passes / dropped as dud. */
    @Nullable
    private Vec3 settle(ProjectileStrikeEvent strike, Vec3 at) {
        switch (strike.outcome()) {
            case PASS -> {
                return null;
            }
            case DUD -> {
                this.missile.damage().dropAsDud();
                return null;
            }
            default -> {
                return strike.detonation() != null ? strike.detonation() : at;
            }
        }
    }

    public Threat threat() {
        ThreatKind kind = this.threatKind != null ? this.threatKind
                : Warheads.rl("shaped_charge").equals(this.detonationId) ? ThreatKind.HEAT : ThreatKind.HE;
        float caliber = this.caliber > 0.0f ? this.caliber
                : (float) MissileModels.dimensions(this.missile.getModelId()).x * 1000.0f;
        return new Threat(kind, caliber, this.penetration);
    }

    /** The warhead's declared payload under this fuze's blast size and, for a shaped charge, its pen. */
    @Nullable
    public BlastPayload payload() {
        float pen = this.threatKind != null && this.threatKind.isShapedCharge() ? this.penetration : 0.0f;
        return BlastPayload.resolve(Warheads.payload(this.detonationId), this.blastSize, pen);
    }

    public float getBlastSize() {
        return this.blastSize;
    }

    public boolean breaksBlocks() {
        return this.breaksBlocks;
    }

    /**
     * Remove the missile, running the full warhead or, {@code intercepted}, the (typically neutralised)
     * {@link Warheads#getIntercept intercept effect}.
     * @param at in the missile's coordinates; past an edge => goes off on the ground there
     */
    public void detonate(Vec3 at, boolean intercepted) {
        if (this.detonated) {
            return;
        }
        Turn turn = this.ground().leaving(this.missile.getX(), this.missile.getZ(), at.x, at.z);
        this.missile.turn(turn);
        Vec3 pos = turn.point(at);
        this.detonated = true; // before the blast: it can hurt() this missile before discard()
        this.missile.recordEvent(intercepted ? WFEventType.INTERCEPTED : WFEventType.DETONATED, "");
        if (intercepted) {
            Warheads.getIntercept(this.detonationId).detonate(this.missile, pos);
        } else {
            this.detonation.detonate(this.missile, pos);
        }
        if (this.missile.level() instanceof ServerLevel sl) {
            if (!intercepted) {
                DetonationChunkGuard.hold(sl, pos, Math.max(1, this.impactPreloadRadius));
            }
            this.missile.chunkLoader().releaseAll(this.missile, sl);
        }
        this.missile.discard();
    }

    public ResourceLocation getDetonationId() {
        return this.detonationId;
    }

    public int getFragmentCount() {
        return this.fragmentCount;
    }

    public int getImpactPreloadRadius() {
        return this.impactPreloadRadius;
    }

    public float getExplosionOffset() {
        return this.explosionOffset;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("DetonationId", this.detonationId.toString());
        tag.putInt("FragmentCount", this.fragmentCount);
        tag.putInt("ImpactPreloadRadius", this.impactPreloadRadius);
        tag.putFloat("ExplosionOffset", this.explosionOffset);
        tag.putBoolean("Armed", this.armed);
        tag.putBoolean("FuseFailed", this.fuseFailed);
        tag.putFloat("Proximity", this.proximityRadius);
        tag.putFloat("ImpactDamage", this.impactDamage);
        if (this.threatKind != null) {
            tag.putString("ThreatKind", this.threatKind.name());
        }
        tag.putFloat("Caliber", this.caliber);
        tag.putFloat("Penetration", this.penetration);
        tag.putFloat("BlastSize", this.blastSize);
        tag.putBoolean("BreaksBlocks", this.breaksBlocks);
        return tag;
    }

    public void load(CompoundTag tag) {
        this.setDetonation(Warheads.parse(Nbt.getString(tag, "DetonationId")));
        this.fragmentCount = Nbt.getInt(tag, "FragmentCount");
        this.impactPreloadRadius = Nbt.getInt(tag, "ImpactPreloadRadius");
        this.explosionOffset = Nbt.getFloat(tag, "ExplosionOffset");
        this.armed = Nbt.getBoolean(tag, "Armed");
        this.fuseFailed = Nbt.getBoolean(tag, "FuseFailed");
        this.proximityRadius = Nbt.getFloat(tag, "Proximity");
        this.impactDamage = Nbt.getFloat(tag, "ImpactDamage");
        this.threatKind = Nbt.contains(tag, "ThreatKind") ? ThreatKind.valueOf(Nbt.getString(tag, "ThreatKind")) : null;
        this.caliber = Nbt.getFloat(tag, "Caliber");
        this.penetration = Nbt.getFloat(tag, "Penetration");
        this.blastSize = Nbt.getFloat(tag, "BlastSize");
        this.breaksBlocks = Nbt.getBoolean(tag, "BreaksBlocks");
    }
}
