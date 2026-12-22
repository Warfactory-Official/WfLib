package com.wf.wflib.colony.api;

import com.wf.wflib.colony.glyphid.capability.Capabilities;
import com.wf.wflib.colony.ColonyConfig;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import com.wf.wflib.platform.nbt.Nbt;

/** A marker a glyphid colony leaves in the world: "go here, and when you arrive, do this". */
public class GlyphidWaypoint extends Entity {

    private static final EntityDataAccessor<Integer> WAYPOINT_TYPE =
            SynchedEntityData.defineId(GlyphidWaypoint.class, EntityDataSerializers.INT);

    public int maxAge = 2400;
    public int radius = 3;
    /** A high-priority waypoint interrupts whatever the bug was chasing, rather than queuing behind it. */
    boolean highPriority = false;

    protected @Nullable GlyphidWaypoint additional;
    private boolean hasSpawned = false;

    public GlyphidWaypoint(EntityType<? extends GlyphidWaypoint> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    @Override
    public boolean fireImmune() {
        return true;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(WAYPOINT_TYPE, GlyphidTasks.TASK_IDLE);
    }

    int getWaypointType() {
        return entityData.get(WAYPOINT_TYPE);
    }

    public void setWaypointType(int waypointType) {
        entityData.set(WAYPOINT_TYPE, waypointType);
    }

    void setHighPriority() {
        highPriority = true;
    }

    /**
     * Chain a second waypoint to be dropped once this one is reached, which is how a retreat lays a trail home and
     * back.
     */
    void setAdditionalWaypoint(@Nullable GlyphidWaypoint waypoint) {
        additional = waypoint;
    }

    public int getColor() {
        int type = getWaypointType();
        if (type == GlyphidTasks.TASK_RETREAT_FOR_REINFORCEMENTS) return 0x5FA6E8;
        if (type == GlyphidTasks.TASK_BUILD_HIVE || type == GlyphidTasks.TASK_INITIATE_RETREAT) return 0x127766;
        return 0x566573;
    }

    @Override
    public void tick() {
        super.tick();

        if (tickCount >= maxAge) {
            discard();
            return;
        }

        AABB bb = new AABB(getX(), getY(), getZ(), getX(), getY(), getZ()).inflate(radius);

        if (!level().isClientSide()) {
            if (tickCount % 40 == 0) {
                claim(bb);
            }
        } else if (ColonyConfig.waypointDebug()) {
            double x = bb.minX + (random.nextDouble() - 0.5) * (bb.maxX - bb.minX);
            double y = bb.minY + random.nextDouble() * (bb.maxY - bb.minY);
            double z = bb.minZ + (random.nextDouble() - 0.5) * (bb.maxZ - bb.minZ);
            level().addParticle(new DustParticleOptions(Vec3.fromRGB24(getColor()).toVector3f(), 1.0F),
                    x, y, z, 0D, 0D, 0D);
        }
    }

    /** Hand this waypoint's order to any glyphid standing in it, then retire. */
    private void claim(AABB bb) {
        List<Entity> targets = level().getEntities(this, bb);

        for (Entity e : targets) {
            if (!(e instanceof EntityGlyphid bug)) {
                continue;
            }

            if (additional != null && !hasSpawned) {
                level().addFreshEntity(additional);
                hasSpawned = true;
            }

            boolean exceptions = bug.getWaypoint() != this || bug.caste().solitary()
                    || bug.caste().params(Capabilities.DETONATE) != null;
            if (!exceptions) {
                bug.setCurrentTask(getWaypointType(), additional);
            }

            if (getWaypointType() == GlyphidTasks.TASK_BUILD_HIVE) {
                if (bug.caste().solitary()) discard();
            } else {
                discard();
                return;
            }
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag compound) {
        setWaypointType(Nbt.getInt(compound, "type"));
        if (Nbt.contains(compound, "radius")) radius = Nbt.getInt(compound, "radius");
        if (Nbt.contains(compound, "maxAge")) maxAge = Nbt.getInt(compound, "maxAge");
        highPriority = Nbt.getBoolean(compound, "highPriority");
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag compound) {
        compound.putInt("type", getWaypointType());
        compound.putInt("radius", radius);
        compound.putInt("maxAge", maxAge);
        compound.putBoolean("highPriority", highPriority);
    }
}
