package com.wf.wflib.fire.api;

import org.joml.Vector3f;
import org.jetbrains.annotations.Nullable;
import com.wf.wflib.geom.api.OBBEntity;
import com.wf.wflib.geom.api.OBB;
import com.wf.wflib.geom.api.HostFrame;
import net.neoforged.neoforge.common.NeoForge;
import net.minecraft.server.level.ServerLevel;
import com.wf.wflib.fire.api.event.FireContactEvent;
import com.wf.wflib.fire.client.FireClientFX;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import com.wf.wflib.fire.FireSystem;

public class FireLingeringEntity extends Entity {

    private static final EntityDataAccessor<Float> WIDTH = SynchedEntityData.defineId(FireLingeringEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> HEIGHT = SynchedEntityData.defineId(FireLingeringEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> TYPE = SynchedEntityData.defineId(FireLingeringEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> BOX_X = SynchedEntityData.defineId(FireLingeringEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> BOX_Y = SynchedEntityData.defineId(FireLingeringEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> BOX_Z = SynchedEntityData.defineId(FireLingeringEntity.class, EntityDataSerializers.FLOAT);

    /** Vehicle it burns on (entity id, -1 = none), box of it, point in that box: {@link HostFrame}. */
    private static final EntityDataAccessor<Integer> HOST = SynchedEntityData.defineId(FireLingeringEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> HOST_PART = SynchedEntityData.defineId(FireLingeringEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Vector3f> LOCAL = SynchedEntityData.defineId(FireLingeringEntity.class, EntityDataSerializers.VECTOR3);

    private static final int HEAT_TICKS = 10;
    private static final int SUPPORT_TICKS = 5;

    private int maxAge = 150;
    /** Ticks a caught entity burns; <= 0 => the type's {@link FireType#burnTicks}. Server only. */
    private int igniteTicks;
    private final double[] drift = new double[3], wind = new double[2];
    private boolean landed;
    @Nullable
    private Entity shedBy;

    public FireLingeringEntity(EntityType<? extends FireLingeringEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    public static FireLingeringEntity spawn(Level level, double x, double y, double z,
                                            float width, float height, int duration, FireType type) {
        FireLingeringEntity fire = new FireLingeringEntity(FireSystem.FIRE_LINGERING.get(), level);
        fire.setPos(x, y, z);
        fire.setArea(width, height);
        fire.setDuration(duration);
        fire.setType(type);
        level.addFreshEntity(fire);
        return fire;
    }

    static FireLingeringEntity spawnBox(Level level, double minX, double minY, double minZ,
                                               float sizeX, float sizeY, float sizeZ, int duration, FireType type) {
        FireLingeringEntity fire = new FireLingeringEntity(FireSystem.FIRE_LINGERING.get(), level);
        fire.setDuration(duration);
        fire.setType(type);
        fire.setPos(minX, minY, minZ);
        fire.setBox(sizeX, sizeY, sizeZ);
        level.addFreshEntity(fire);
        return fire;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(TYPE, FireType.NORMAL.index());
        builder.define(WIDTH, 1F);
        builder.define(HEIGHT, 1F);
        builder.define(BOX_X, 0F);
        builder.define(BOX_Y, 0F);
        builder.define(BOX_Z, 0F);
        builder.define(HOST, -1);
        builder.define(HOST_PART, -1);
        builder.define(LOCAL, new Vector3f());
    }

    boolean isBox() {
        return this.entityData.get(BOX_X) > 0F;
    }

    FireLingeringEntity setArea(float width, float height) {
        this.entityData.set(WIDTH, width);
        this.entityData.set(HEIGHT, height);
        refreshDimensions();
        return this;
    }

    FireLingeringEntity setBox(float sizeX, float sizeY, float sizeZ) {
        this.entityData.set(BOX_X, sizeX);
        this.entityData.set(BOX_Y, sizeY);
        this.entityData.set(BOX_Z, sizeZ);
        this.setBoundingBox(this.makeBoundingBox());
        return this;
    }

    FireLingeringEntity setDuration(int duration) {
        this.maxAge = duration;
        return this;
    }

    public FireLingeringEntity setType(FireType type) {
        this.entityData.set(TYPE, type.index());
        return this;
    }

    public FireType getFireType() {
        return FireTypes.byIndex(this.entityData.get(TYPE));
    }

    public FireLingeringEntity setIgniteTicks(int ticks) {
        this.igniteTicks = ticks;
        return this;
    }

    @Override
    protected @NotNull AABB makeBoundingBox() {
        float bx = this.entityData.get(BOX_X);
        if (bx > 0F) {
            return new AABB(getX(), getY(), getZ(),
                    getX() + bx, getY() + this.entityData.get(BOX_Y), getZ() + this.entityData.get(BOX_Z));
        }
        return super.makeBoundingBox();
    }

    @Override
    public void tick() {
        super.tick();
        if (!isBox()) {
            if (entityData.get(HOST) >= 0) {
                followHost();
            } else if (!landed) {
                drift();
            } else if (tickCount % SUPPORT_TICKS == 0 && !supported()) {
                landed = false;
            }
        }

        if (!level().isClientSide) {
            if (!getFireType().survivesWater && this.isInWater()) {
                this.kill();
            }
            if (this.tickCount >= this.maxAge) {
                discard();
                return;
            }
            List<Entity> affected = level().getEntities(this, getBoundingBox(),
                    e -> !(e instanceof FireLingeringEntity));
            for (Entity e : affected) {
                if (e instanceof LivingEntity living) {
                    applyFire(living);
                } else {
                    e.igniteForSeconds(4);
                    NeoForge.EVENT_BUS.post(new FireContactEvent(e, getFireType(), position(), 1, null));
                }
            }
            if (tickCount % HEAT_TICKS == 0) {
                AABB box = getBoundingBox();
                Melting.heat((ServerLevel) level(), new AABB(box.minX - 0.1, box.minY - 0.1, box.minZ - 0.1,
                        box.maxX + 0.1, Math.min(box.maxY, box.minY + 0.9), box.maxZ + 0.1), getFireType().heat, HEAT_TICKS, null);
            }
        } else {
            // isClientSide is already true here; call directly (DistExecutor is gone in NeoForge).
            FireClientFX.tick(this);
        }
    }

    /** Airborne area fire sinks and drifts ({@link FireDrift}) until it rests on something; both sides step alike, no packets. */
    private void drift() {
        noPhysics = false;
        FireDrift.step(level().getGameTime(), getX(), getZ(), drift, wind);
        Vec3 step = new Vec3(drift[0], drift[1], drift[2]);
        if (!level().isClientSide && settleOnHost(position(), position().add(step))) {
            return;
        }
        move(MoverType.SELF, step);
        if (horizontalCollision) {
            drift[0] = drift[2] = 0.0;
        }
        if (onGround()) {
            drift[1] = 0;
            landed = true;
            noPhysics = true;
        }
    }

    /** Falls past {@code vehicle} instead of settling on it. */
    public FireLingeringEntity shedBy(Entity vehicle) {
        shedBy = vehicle;
        return this;
    }

    private boolean supported() {
        AABB box = getBoundingBox();
        return level().getBlockCollisions(this, new AABB(box.minX, box.minY - 0.05, box.minZ, box.maxX, box.minY, box.maxZ))
                .iterator().hasNext();
    }

    private boolean settleOnHost(Vec3 from, Vec3 to) {
        for (Entity e : level().getEntities(this, new AABB(from, to), e -> e instanceof OBBEntity && e != shedBy)) {
            List<OBB> boxes = ((OBBEntity) e).getOBBs();
            OBB.SegmentHit hit = OBB.first(boxes, from, to);
            if (hit == null) {
                continue;
            }
            int part = boxes.indexOf(hit.obb());
            entityData.set(LOCAL, HostFrame.toLocal(e, part, hit.point()));
            entityData.set(HOST_PART, part);
            entityData.set(HOST, e.getId());
            setPos(hit.point());
            return true;
        }
        return false;
    }

    private void followHost() {
        Entity host = level().getEntity(entityData.get(HOST));
        Vec3 at = host == null || host.isRemoved() ? null : HostFrame.toWorld(host, entityData.get(HOST_PART), entityData.get(LOCAL));
        if (at != null) {
            setPos(at);
        } else if (!level().isClientSide) {
            entityData.set(HOST, -1);
            landed = false;
        }
    }

    /** Settles on their boxes, not on the bounding box. */
    @Override
    public boolean canCollideWith(Entity other) {
        return !(other instanceof OBBEntity) && super.canCollideWith(other);
    }

    /** Puts out fires water can put out within {@code reach} of {@code at}. */
    public static void douse(Level level, Vec3 at, double reach) {
        for (FireLingeringEntity fire : level.getEntitiesOfClass(FireLingeringEntity.class, new AABB(at, at).inflate(reach),
                f -> !f.getFireType().survivesWater)) {
            fire.discard();
        }
    }

    private void applyFire(LivingEntity living) {
        FireType type = getFireType();
        WFFire.ignite(living, type, igniteTicks > 0 ? igniteTicks : type.burnTicks);
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        try {
            float bx = this.entityData.get(BOX_X);
            if (bx > 0F) {
                float by = this.entityData.get(BOX_Y);
                float bz = this.entityData.get(BOX_Z);
                return EntityDimensions.scalable(Math.max(Math.max(bx, bz), 0.2F), Math.max(by, 0.2F));
            }
            float width = this.entityData.get(WIDTH);
            float height = this.entityData.get(HEIGHT);
            return EntityDimensions.scalable(Math.max(width, 0.2F), Math.max(height, 0.2F));
        } catch (Exception ignored) {
            return EntityDimensions.scalable(1F, 1F);
        }
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        if (BOX_X.equals(key) || BOX_Y.equals(key) || BOX_Z.equals(key)) {
            this.setBoundingBox(this.makeBoundingBox());
        } else if (WIDTH.equals(key) || HEIGHT.equals(key)) {
            refreshDimensions();
        }
        super.onSyncedDataUpdated(key);
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean displayFireAnimation() {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }
}
