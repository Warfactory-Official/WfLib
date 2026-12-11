package com.wf.wflib.mist.api.spray;

import com.wf.wflib.mist.MistSystem;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.UUID;

/**
 * One nozzle shot of a fluid ({@link SprayJet}). Contact: nearest entity on the tick's path is hit and the jet flies
 * on; a block ends it. Owner + owner's root vehicle never hit. Client steps the same physics for the look.
 */
public class SprayJetEntity extends Entity {

    /** Hit box growth around entities, NTM projectile clip. */
    private static final double CLIP_INFLATE = 0.3D;

    private static final EntityDataAccessor<String> FLUID =
            SynchedEntityData.defineId(SprayJetEntity.class, EntityDataSerializers.STRING);

    @Nullable
    private UUID ownerId;
    @Nullable
    private Entity owner;
    private int age;
    /** Resolved once: fluid is fixed after spawn sync. */
    @Nullable
    private SprayJet jet;

    public SprayJetEntity(EntityType<? extends SprayJetEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    /** @param direction normalised by the caller or not; scaled to the jet's speed */
    public static SprayJetEntity fire(ServerLevel level, Fluid fluid, Vec3 from, Vec3 direction,
                                      @Nullable Entity owner) {
        SprayJetEntity jet = new SprayJetEntity(MistSystem.SPRAY_JET.get(), level);
        jet.entityData.set(FLUID, BuiltInRegistries.FLUID.getKey(fluid).toString());
        jet.jet = jetOf(fluid);
        jet.moveTo(from.x, from.y, from.z);
        jet.setDeltaMovement(direction.normalize().scale(jet.jet().speed()));
        jet.owner = owner;
        jet.ownerId = owner == null ? null : owner.getUUID();
        level.addFreshEntity(jet);
        return jet;
    }

    public static SprayJet jetOf(Fluid fluid) {
        SprayPayload payload = SprayPayloads.get(fluid);
        if (payload != null && payload.jet() != null) {
            return payload.jet();
        }
        return Sprays.isGas(fluid) ? SprayJet.GAS : SprayJet.LIQUID;
    }

    public Fluid fluid() {
        return BuiltInRegistries.FLUID.get(ResourceLocation.parse(this.entityData.get(FLUID)));
    }

    public SprayJet jet() {
        if (this.jet == null) {
            this.jet = jetOf(fluid());
        }
        return this.jet;
    }

    public int age() {
        return this.age;
    }

    public double intensity() {
        return 1D - (double) this.age / jet().maxAge();
    }

    @Nullable
    public Entity owner() {
        if (this.owner == null && this.ownerId != null && this.level() instanceof ServerLevel server) {
            this.owner = server.getEntity(this.ownerId);
        }
        return this.owner;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(FLUID, BuiltInRegistries.FLUID.getKey(Fluids.EMPTY).toString());
    }

    @Override
    public void tick() {
        super.tick();
        SprayJet jet = jet();
        if (++this.age > jet.maxAge()) {
            if (!this.level().isClientSide) this.discard();
            return;
        }
        Vec3 from = position();
        Vec3 to = from.add(getDeltaMovement());
        BlockHitResult block = this.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, this));
        if (block.getType() != HitResult.Type.MISS) {
            to = block.getLocation();
        }
        if (this.level() instanceof ServerLevel server) {
            Fluid fluid = fluid();
            if (jet.cloud() > 0D) {
                double reach = jet.cloud() * intensity();
                for (Entity e : server.getEntities(this, getBoundingBox().inflate(reach), this::hittable)) {
                    hitEntity(server, jet, fluid, e);
                }
            } else {
                EntityHitResult entity = nearestAlong(from, to);
                if (entity != null) {
                    hitEntity(server, jet, fluid, entity.getEntity());
                }
            }
            if (isRemoved()) {
                return;
            }
            if (block.getType() != HitResult.Type.MISS) {
                hitBlock(server, jet, fluid, block);
                discard();
                return;
            }
        } else {
            SprayJetLooks.tick(this);
        }
        setPos(to);
        float drag = isInWater() ? jet.waterDrag() : jet.airDrag();
        setDeltaMovement(getDeltaMovement().scale(drag).subtract(0D, jet.gravity(), 0D));
    }

    private void hitEntity(ServerLevel level, SprayJet jet, Fluid fluid, Entity target) {
        if (jet.hit() != null) {
            jet.hit().entity(level, this, target, intensity());
            return;
        }
        SprayPayload payload = SprayPayloads.get(fluid);
        if (payload != null && payload.entities() != null) {
            payload.entities().affect(level, target, fluid);
        }
    }

    private void hitBlock(ServerLevel level, SprayJet jet, Fluid fluid, BlockHitResult hit) {
        if (jet.hit() != null) {
            jet.hit().block(level, this, hit);
            return;
        }
        SprayPayload payload = SprayPayloads.get(fluid);
        if (payload != null && payload.blocks() != null) {
            SprayEffect.Touch touch = payload.blocks().touch(level, hit.getBlockPos(),
                    level.getBlockState(hit.getBlockPos()), fluid);
            if (touch.at() != null && touch.to() != null) {
                level.setBlockAndUpdate(touch.at(), touch.to());
            }
        }
    }

    private boolean hittable(Entity e) {
        if (!e.isAlive() || e.isSpectator() || !e.isPickable()) {
            return false;
        }
        Entity owner = owner();
        return owner == null || e != owner && e.getRootVehicle() != owner.getRootVehicle();
    }

    @Nullable
    private EntityHitResult nearestAlong(Vec3 from, Vec3 to) {
        EntityHitResult best = null;
        double bestSqr = Double.MAX_VALUE;
        AABB sweep = getBoundingBox().expandTowards(to.subtract(from)).inflate(1D);
        for (Entity e : this.level().getEntities(this, sweep, this::hittable)) {
            Optional<Vec3> where = e.getBoundingBox().inflate(CLIP_INFLATE).clip(from, to);
            if (where.isPresent() && where.get().distanceToSqr(from) < bestSqr) {
                bestSqr = where.get().distanceToSqr(from);
                best = new EntityHitResult(e, where.get());
            }
        }
        return best;
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (FLUID.equals(key)) {
            this.jet = null;
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        this.entityData.set(FLUID, tag.getString("fluid"));
        this.jet = null;
        this.age = tag.getInt("age");
        this.ownerId = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putString("fluid", this.entityData.get(FLUID));
        tag.putInt("age", this.age);
        if (this.ownerId != null) {
            tag.putUUID("owner", this.ownerId);
        }
    }
}
