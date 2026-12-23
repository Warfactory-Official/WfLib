package com.wf.wflib.round.api;

import com.wf.wflib.armor.ArmorSystem;
import com.wf.wflib.armor.api.shield.Shields;
import com.wf.wflib.damage.api.event.ProjectileStrikeEvent;
import com.wf.wflib.core.api.ChunkTicketOps;
import com.wf.wflib.damage.api.Threat;
import com.wf.wflib.missile.api.ThreatSource;
import com.wf.wflib.missile.api.DetonationChunkGuard;
import com.wf.wflib.missile.api.InterceptTarget;
import com.wf.wflib.recon.api.ContactClass;
import com.wf.wflib.round.client.RocketClient;
import com.wf.wflib.warhead.api.Warheads;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.entity.IEntityWithComplexSpawn;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.function.Predicate;
import com.wf.wflib.round.api.event.RoundImpactEvent;

/**
 * Unguided rocket: a {@link KineticPreset} with a motor, flown as an entity so air defence can engage it. Nose fixed
 * while burning, then follows velocity. Flight = rounds' step + thrust + quadratic drag. Transient.
 */
public class RocketEntity extends Entity implements InterceptTarget, ThreatSource, IEntityWithComplexSpawn {

    private KineticPreset preset;
    private int age;
    /** Entity a THROUGH rocket is still inside, else -1. */
    private int passing = -1;
    /** Strike awaiting the owner's answer ({@link Rounds#strikeAway}): rocket holds still. */
    @Nullable
    private Rounds.EntityHit awaiting;
    private int awaitingSince;
    private float health;
    @Nullable
    private Entity shooter;
    @Nullable
    private UUID faction;
    @Nullable
    private UUID controlId;
    /** Chunks this rocket holds a ticket on (packed). */
    private final LongArrayList held = new LongArrayList(2);

    public RocketEntity(EntityType<? extends RocketEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    /**
     * A launcher's shot: nose = {@code direction} spread by {@code inaccuracy} + preset dispersion (degrees),
     * velocity = nose x muzzle speed + {@code carrier}. Added to the level.
     */
    public static RocketEntity fire(ServerLevel level, KineticPreset preset, Vec3 from, Vec3 direction,
                                    float inaccuracy, Vec3 carrier, @Nullable Entity shooter, @Nullable UUID faction,
                                    @Nullable UUID controlId) {
        Vec3 nose = direction.lengthSqr() < 1.0e-8 ? new Vec3(0.0, 1.0, 0.0) : direction.normalize();
        float spread = inaccuracy + preset.dispersion();
        if (spread > 0.0f) {
            RandomSource random = level.random;
            double s = 0.0172275 * Math.toRadians(spread) * 40.0;
            nose = nose.add(random.triangle(0.0, s), random.triangle(0.0, s), random.triangle(0.0, s)).normalize();
        }
        RocketEntity rocket = new RocketEntity(RoundContent.ROCKET.get(), level);
        rocket.preset = preset;
        rocket.health = preset.durability();
        rocket.shooter = shooter;
        rocket.faction = faction;
        rocket.controlId = controlId;
        rocket.setPos(from);
        rocket.face(nose);
        rocket.setOldPosAndRot();
        rocket.setDeltaMovement(nose.scale(preset.muzzleSpeed()).add(carrier));
        level.addFreshEntity(rocket);
        return rocket;
    }

    public KineticPreset preset() {
        return this.preset;
    }

    public boolean burning() {
        return this.age <= this.preset.burnTicks();
    }

    @Nullable
    public Entity shooter() {
        return this.shooter;
    }

    private void face(Vec3 dir) {
        double horizontal = Math.sqrt(dir.x * dir.x + dir.z * dir.z);
        this.setYRot((float) (Mth.atan2(-dir.x, dir.z) * Mth.RAD_TO_DEG));
        this.setXRot((float) (Mth.atan2(-dir.y, horizontal) * Mth.RAD_TO_DEG));
    }

    @Override
    public void tick() {
        super.tick();
        this.age++;
        if (!(this.level() instanceof ServerLevel level)) {
            RocketClient.tick(this);
            return;
        }
        if (this.age > this.preset.lifeTicks()) {
            this.discard();
            return;
        }
        if (this.awaiting != null) {
            if (this.age - this.awaitingSince > StrikeRelay.PARK_TICKS) {
                Rounds.EntityHit lost = this.awaiting;
                this.awaiting = null;
                this.detonate(level, lost.at);
            }
            return;
        }
        Vec3 from = this.position();
        Vec3 v = this.getDeltaMovement();
        if (!this.flyable(level, from.add(v))) {
            return;
        }
        Entity root = this.shooter == null ? null : this.shooter.getRootVehicle();
        Predicate<Entity> canHit = e -> e != this && e.isAlive() && !e.isSpectator() && e.canBeHitByProjectile()
                && (root == null || e.getRootVehicle() != root);
        Vec3 to = from.add(v);
        BlockHitResult block = Rounds.clipLoaded(level, from, to);
        Vec3 end = block.getType() == HitResult.Type.MISS ? to : block.getLocation();
        Shields.Struck shield = ArmorSystem.active()
                ? Shields.first(level, from, end, RoundDamageSource.LIVE, root) : null;
        Entity covered = shield == null ? null : shield.holder();
        if (shield != null) {
            end = shield.at();
        }
        boolean inside = false;
        for (Rounds.EntityHit eh : Rounds.entityHits(level, from, end,
                covered == null ? canHit : canHit.and(e -> e != covered), RoundDamageSource.LIVE)) {
            if (eh.entity.getId() == this.passing) {
                inside = true;
                continue;
            }
            this.awaiting = eh;
            this.awaitingSince = this.age;
            if (Rounds.strikeAway(level, this.preset, this, this, eh, from, end, v, this.shooter, this.faction,
                    answer -> this.resume(level, eh, answer))) {
                return;
            }
            this.awaiting = null;
            ProjectileStrikeEvent strike = Rounds.strike(level, this.preset, this, this, eh, from, end, v,
                    this.shooter, this.faction, 1.0f, false, false);
            if (this.isRemoved() || this.conclude(level, eh, strike)) {
                return;
            }
        }
        if (!inside) {
            this.passing = -1;
        }
        if (shield != null) {
            Rounds.throughShield(level, this.preset, shield, v, false, 0L);
            this.detonate(level, shield.at());
            return;
        }
        if (block.getType() == HitResult.Type.BLOCK) {
            NeoForge.EVENT_BUS.post(new RoundImpactEvent(level, this.preset, block, v));
            if (this.preset.hasEffects(ImpactTrigger.BLOCK)) {
                ImpactEffects.fire(new ImpactContext(level, ImpactTrigger.BLOCK, this.preset, this, this, this.shooter,
                        this.faction, block.getLocation(), v, block, null, null, null, null));
            }
            if (!this.isRemoved()) {
                this.detonate(level, block.getLocation());
            }
            return;
        }
        if (Rounds.fuseTripped(level, this.preset, from, v, canHit)) {
            this.detonate(level, from);
            return;
        }
        boolean wet = !level.getFluidState(BlockPos.containing(from)).isEmpty();
        this.setPos(from.add(v));
        double decay = this.preset.decay(v.length());
        float gravity = this.preset.gravity();
        if (wet) {
            decay = 1.0f - Math.max(this.preset.waterDrag(), 0.0f);
            gravity *= this.preset.waterGravityFactor();
        }
        Vec3 next = v.scale(decay).subtract(0.0, gravity, 0.0);
        if (this.burning()) {
            next = next.add(this.getLookAngle().scale(this.preset.motorAccel()));
        } else if (next.lengthSqr() > 1.0e-8) {
            this.face(next);
        }
        this.setDeltaMovement(next);
    }

    /**
     * Segment end in an entity-ticking chunk => fly. Else a chunk-loading preset tickets it and its own chunk and waits
     * (life refunded); anything else is lost. Tickets behind the rocket are dropped.
     */
    private boolean flyable(ServerLevel level, Vec3 to) {
        long here = ChunkPos.asLong(this.getBlockX() >> 4, this.getBlockZ() >> 4);
        long there = ChunkPos.asLong(Mth.floor(to.x) >> 4, Mth.floor(to.z) >> 4);
        for (int k = this.held.size() - 1; k >= 0; k--) {
            long c = this.held.getLong(k);
            if (c != here && c != there) {
                this.ticket(level, c, false);
                this.held.removeLong(k);
            }
        }
        if (level.isPositionEntityTicking(BlockPos.containing(to))) {
            return true;
        }
        if (!this.preset.loadsChunks()) {
            this.discard();
            return false;
        }
        for (long c : new long[]{here, there}) {
            if (!this.held.contains(c)) {
                this.ticket(level, c, true);
                this.held.add(c);
            }
        }
        this.age--;
        return false;
    }

    private void ticket(ServerLevel level, long chunk, boolean add) {
        ChunkTicketOps.force(DetonationChunkGuard.CONTROLLER, level, this.getUUID(), ChunkPos.getX(chunk), ChunkPos.getZ(chunk),
                add, true);
    }

    /** Armour answer: true = rocket detonated, lost or redirected. */
    private boolean conclude(ServerLevel level, Rounds.EntityHit eh, ProjectileStrikeEvent strike) {
        ProjectileStrikeEvent.Outcome outcome = strike.outcome();
        if (outcome == ProjectileStrikeEvent.Outcome.DUD) {
            this.discard();
            return true;
        }
        if (outcome == ProjectileStrikeEvent.Outcome.PROCEED && this.preset.detonateOnEntity()) {
            this.detonate(level, strike.detonation() != null ? strike.detonation() : eh.at);
            return true;
        }
        if (outcome == ProjectileStrikeEvent.Outcome.STOP) {
            if (this.preset.detonateOnEntity() && !this.preset.postPen()) {
                this.detonate(level, strike.detonation() != null ? strike.detonation() : eh.at);
            } else {
                this.discard();
            }
            return true;
        }
        if (outcome == ProjectileStrikeEvent.Outcome.THROUGH) {
            Vec3 out = strike.through();
            if (this.preset.postPen()) {
                this.detonate(level, strike.detonation() != null ? strike.detonation()
                        : eh.at.add(out.normalize()));
                return true;
            }
            this.passing = eh.entity.getId();
            this.setPos(eh.at);
            this.setDeltaMovement(out);
            this.face(out);
            return true;
        }
        return false;
    }

    /** Owner's answer to {@link #awaiting}; null = target removed, rocket flies on. */
    private void resume(ServerLevel level, Rounds.EntityHit eh, @Nullable ProjectileStrikeEvent answer) {
        if (this.awaiting != eh || this.isRemoved()) {
            return;
        }
        this.awaiting = null;
        if (answer != null && !this.conclude(level, eh, answer)) {
            this.passing = eh.entity.getId();
            this.setPos(eh.at);
        }
    }

    private void detonate(ServerLevel level, Vec3 at) {
        Vec3 v = this.getDeltaMovement();
        Vec3 angle = v.lengthSqr() < 1.0e-8 ? this.getLookAngle() : v.normalize();
        this.discard();
        if (this.preset.hasEffects(ImpactTrigger.END)) {
            ImpactEffects.fire(new ImpactContext(level, ImpactTrigger.END, this.preset, this, this, this.shooter,
                    this.faction, at, v, null, null, null, null, null));
        }
        Warheads.get(this.preset.warheadId())
                .detonate(new RoundCarrier(level, this.preset, angle, this.shooter, this.faction), at);
    }

    @Override
    public void remove(RemovalReason reason) {
        if (this.level() instanceof ServerLevel level) {
            for (int k = 0; k < this.held.size(); k++) {
                this.ticket(level, this.held.getLong(k), false);
            }
            this.held.clear();
        }
        super.remove(reason);
    }

    @Override
    public Threat threat() {
        return Rounds.threat(this.preset);
    }

    @Override
    public boolean interceptEngageable() {
        return !this.isRemoved() && this.health > 0.0f;
    }

    @Override
    public ContactClass interceptClass() {
        return ContactClass.MISSILE;
    }

    @Nullable
    @Override
    public UUID interceptControlId() {
        return this.controlId;
    }

    @Nullable
    @Override
    public UUID interceptTeamId() {
        return this.faction;
    }

    @Override
    public void interceptDamage(float amount) {
        this.health -= amount;
        if (this.health <= 0.0f) {
            this.interceptKill();
        }
    }

    /** Warhead functions where it is shot. */
    @Override
    public void interceptKill() {
        if (!this.isRemoved() && this.level() instanceof ServerLevel level) {
            this.health = 0.0f;
            this.detonate(level, this.position());
        }
    }

    @Override
    public void writeSpawnData(RegistryFriendlyByteBuf buf) {
        buf.writeResourceLocation(this.preset.id());
        buf.writeVarInt(this.age);
        buf.writeFloat(this.getXRot());
        buf.writeFloat(this.getYRot());
    }

    @Override
    public void readSpawnData(RegistryFriendlyByteBuf buf) {
        this.preset = KineticPresets.get(buf.readResourceLocation());
        this.age = buf.readVarInt();
        this.setXRot(buf.readFloat());
        this.setYRot(buf.readFloat());
        this.setOldPosAndRot();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 512.0 * 512.0;
    }
}
