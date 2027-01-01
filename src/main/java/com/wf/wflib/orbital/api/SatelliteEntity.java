package com.wf.wflib.orbital.api;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.orbital.SatBodies;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * A satellite's body near a watcher. No state of its own: position follows the record's orbit, damage goes to the
 * record. Never saved.
 */
public class SatelliteEntity extends Entity implements SatBody {

    /** Entity types (besides players) a satellite takes a body near. */
    public static final TagKey<EntityType<?>> WATCHERS =
            TagKey.create(Registries.ENTITY_TYPE, Ids.of(WFLib.MODID, "satellite_watchers"));

    /** Synced because the vanilla velocity packet clamps at 3.9 blocks/tick. */
    private static final EntityDataAccessor<Vector3f> VELOCITY =
            SynchedEntityData.defineId(SatelliteEntity.class, EntityDataSerializers.VECTOR3);
    private static final double VIEW = 320.0;

    private long satId;
    private final SatReckoning reckoning = new SatReckoning();

    public SatelliteEntity(EntityType<? extends SatelliteEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    @Override
    public Entity entity() {
        return this;
    }

    @Override
    public void bind(long id) {
        this.satId = id;
    }

    public SatId satId() {
        return SatId.of(this.satId);
    }

    @Override
    public void follow(Vec3 pos, Vec3 velocity, float health) {
        this.setPos(pos);
        this.setDeltaMovement(velocity);
        this.entityData.set(VELOCITY, velocity.toVector3f());
        if (velocity.lengthSqr() > 0.0) {
            this.setYRot((float) (Mth.atan2(velocity.z, velocity.x) * Mth.RAD_TO_DEG) - 90.0f);
        }
    }

    @Override
    public void tick() {
        if (this.level().isClientSide) {
            this.setPos(this.reckoning.step(this.position(), new Vec3(this.entityData.get(VELOCITY))));
        }
    }

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        this.reckoning.correct(x, y, z);
        this.setRot(yRot, xRot);
    }

    @Override
    public void lerpMotion(double x, double y, double z) {
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!(this.level() instanceof ServerLevel level) || this.isRemoved() || this.isInvulnerableTo(source)
                || !(amount > 0.0f)) {
            return false;
        }
        SatBodies.hit(level, this.satId, amount);
        return true;
    }

    @Override
    public boolean isPickable() {
        return !this.isRemoved();
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean isPushedByFluid() {
        return false;
    }

    @Override
    public boolean fireImmune() {
        return true;
    }

    @Override
    public boolean canUsePortal(boolean allowPassengers) {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < VIEW * VIEW;
    }

    /** Panels reach past the hit box. */
    @Override
    public AABB getBoundingBoxForCulling() {
        return this.getBoundingBox().inflate(3.0, 0.0, 3.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(VELOCITY, new Vector3f());
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }
}
