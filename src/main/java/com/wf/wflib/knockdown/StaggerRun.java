package com.wf.wflib.knockdown;

import com.wf.ahf.hook.AhfHooks;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** {@link Steps} of one entity in its level; by entity id, one store per logical side. */
public final class StaggerRun implements Steps.Ground {

    /** Own motion left after a tick on the ground. */
    private static final double DRAG = 0.546;
    private static final double STEP_UP = 0.6, SOLE = 0.06;
    /** Obstacle up to the hips: into it faster than this, m/s, the body goes over. */
    private static final double HIP = 1.05, TRIP = 0.6;
    private static final double NEAR = 1.0e-3;
    private static final int FADE_IN = 2, FADE_OUT = 4;

    private static final Map<Integer, StaggerRun> SERVER = new ConcurrentHashMap<>(), CLIENT = new ConcurrentHashMap<>();

    static final AhfHooks.Footing HOOK = (e, pt, x, y, z, out) -> {
        StaggerRun run = of(e.level().isClientSide).get(e.getId());
        if (run == null) {
            return 0.0;
        }
        for (int i = 0; i < 2; i++) {
            run.steps.foot(i, pt, out, i * 3);
            out[i * 3] -= x;
            out[i * 3 + 1] -= y;
            out[i * 3 + 2] -= z;
        }
        out[6] = run.steps.lean(0, pt);
        out[7] = run.steps.lean(1, pt);
        return run.weight(pt);
    };

    public final Steps steps;
    private final Entity entity;
    private double carryX, carryZ;
    private int age, ended = -1;

    /** @param moving own motion, blocks/tick */
    public StaggerRun(LivingEntity entity, Vec3 moving) {
        this.entity = entity;
        steps = new Steps(entity.getX(), entity.getY(), entity.getZ(), entity.yBodyRot);
        carryX = moving.x;
        carryZ = moving.z;
    }

    public static Map<Integer, StaggerRun> of(boolean client) {
        return client ? CLIENT : SERVER;
    }

    /** False: over and faded. */
    public boolean tick() {
        age++;
        if (steps.done()) {
            return ++ended < FADE_OUT;
        }
        ended = -1;
        steps.tick(this, carryX, carryZ);
        carryX *= DRAG;
        carryZ *= DRAG;
        return true;
    }

    /** The body moves through the level by itself, not the entity. */
    public boolean glide() {
        if (!tick()) {
            return false;
        }
        if (ended < 0) {
            double x = steps.x() - steps.stepX(), z = steps.z() - steps.stepZ();
            Vec3 want = new Vec3(steps.stepX(), 0, steps.stepZ());
            Vec3 got = through(x, z, steps.floor() + STEP_UP, want);
            moved(got.x != want.x, got.z != want.z, x + got.x, z + got.z);
        }
        return true;
    }

    /** The entity moves the body: takes over where it got since the last tick. */
    public void follow(Entity e) {
        if (age > 0 && ended < 0) {
            boolean held = e.horizontalCollision;
            moved(held && Math.abs(e.getX() - steps.x()) > NEAR, held && Math.abs(e.getZ() - steps.z()) > NEAR, e.getX(), e.getZ());
        }
    }

    private void moved(boolean stoppedX, boolean stoppedZ, double x, double z) {
        double into = Math.max(stoppedX ? Math.abs(steps.speed(0)) : 0, stoppedZ ? Math.abs(steps.speed(1)) : 0);
        if (into > TRIP) {
            Vec3 way = new Vec3(stoppedX ? Math.copySign(SOLE, steps.speed(0)) : 0, 0, stoppedZ ? Math.copySign(SOLE, steps.speed(1)) : 0);
            if (through(x, z, steps.floor() + HIP, way).equals(way)) {
                steps.trip();
            }
        }
        steps.at(stoppedX, stoppedZ, x, z);
    }

    private Vec3 through(double x, double z, double bottom, Vec3 way) {
        double half = entity.getBbWidth() / 2;
        AABB box = new AABB(x - half, bottom, z - half, x + half, Math.max(steps.floor() + entity.getBbHeight(), bottom + SOLE), z + half);
        return Entity.collideBoundingBox(entity, way, box, entity.level(), List.of());
    }

    @Override
    public double under(double x, double z, double y) {
        Level level = entity.level();
        AABB sole = new AABB(x - SOLE, y + STEP_UP, z - SOLE, x + SOLE, y + STEP_UP + SOLE, z + SOLE);
        double fall = -2 * STEP_UP;
        for (VoxelShape shape : level.getBlockCollisions(entity, sole.expandTowards(0, fall, 0))) {
            for (AABB part : shape.toAabbs()) {
                if (part.intersects(sole)) {
                    return Double.POSITIVE_INFINITY;
                }
            }
            fall = shape.collide(Direction.Axis.Y, sole, fall);
        }
        return fall <= -2 * STEP_UP ? Double.NaN : y + STEP_UP + fall;
    }

    /** Of the run over the normal pose and view, 0..1. */
    public double weight(float pt) {
        return Math.min(Math.min(1.0, (age + pt) / FADE_IN), ended < 0 ? 1.0 : 1.0 - (ended + pt) / FADE_OUT);
    }

    public boolean over() {
        return ended >= 0;
    }
}
