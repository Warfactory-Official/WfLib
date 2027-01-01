package com.wf.wflib.colony.glyphid.nav;

import com.wf.wflib.colony.api.EntityGlyphid;
import com.wf.wflib.platform.world.Levels;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Walks a bug over walls and ceilings like an ant. Server thread of the bug. */
public final class SurfaceWalk {

    /** A lower ledge is a hop. */
    public static final double LEDGE = 1.1;
    private static final double TOUCH = 0.08;
    private static final double GOAL_BELOW = 2.0;
    private static final int LOST_TICKS = 4;

    /** Away from the surface; UP = off the wall, on the ground. */
    private Direction out = Direction.UP;
    private Direction heading = Direction.UP;
    private int untouched;

    public boolean active() {
        return out != Direction.UP;
    }

    public void stop() {
        out = Direction.UP;
        untouched = 0;
    }

    /** Start up a wall it is walking into. */
    public void approach(EntityGlyphid bug, Vec3 goal) {
        Vec3 way = goal.subtract(bug.position());
        boolean x = Math.abs(way.x) > Math.abs(way.z);
        Direction into = x ? along(Direction.Axis.X, way.x) : along(Direction.Axis.Z, way.z);
        if (way.horizontalDistanceSqr() < 0.01 || !wall(bug, into)) {
            into = x ? along(Direction.Axis.Z, way.z) : along(Direction.Axis.X, way.x);
            if (!wall(bug, into)) {
                return;
            }
        }
        out = into.getOpposite();
        heading = Direction.UP;
        untouched = 0;
    }

    private static Direction along(Direction.Axis axis, double amount) {
        return Direction.fromAxisAndDirection(axis, amount < 0 ? Direction.AxisDirection.NEGATIVE : Direction.AxisDirection.POSITIVE);
    }

    private static boolean wall(EntityGlyphid bug, Direction into) {
        AABB box = bug.getBoundingBox().deflate(1.0E-4);
        Vec3 press = Levels.vec(into).scale(TOUCH);
        return !free(bug, Levels.moved(box, press)) && !free(bug, Levels.moved(box, press.add(0, LEDGE, 0)));
    }

    /**
     * One tick on the surface.
     *
     * @param goal null => hold on
     * @return the move to make; null once it stands on the ground or has nothing to hold
     */
    public @Nullable Vec3 step(EntityGlyphid bug, @Nullable Vec3 goal, double pace) {
        AABB box = bug.getBoundingBox().deflate(1.0E-4);
        Vec3 press = Levels.vec(out).scale(-TOUCH);
        boolean touching = !free(bug, Levels.moved(box, press));
        if (goal == null) {
            if (!touching) {
                stop();
                return null;
            }
            return Vec3.ZERO;
        }
        if (out.getAxis().isHorizontal()) {
            Vec3 way = goal.subtract(bug.position());
            boolean beyond = way.x * out.getStepX() + way.z * out.getStepZ() < 0;
            if (heading == Direction.UP && way.y < -GOAL_BELOW && !beyond) {
                heading = Direction.DOWN;
            } else if (heading == Direction.DOWN && way.y > GOAL_BELOW) {
                heading = Direction.UP;
            }
        }
        if (!touching) {
            if (++untouched > LOST_TICKS) {
                stop();
                return null;
            }
            // Over the edge, less what it overshot by.
            Vec3 back = Levels.vec(heading).scale(-1);
            Vec3 flush = free(bug, Levels.moved(box, press.add(back.scale(pace)))) ? Vec3.ZERO : back.scale(gap(bug, Levels.moved(box, press), back, pace));
            Direction edge = heading;
            heading = out.getOpposite();
            out = edge;
            if (out == Direction.UP) {
                Vec3 on = Levels.vec(heading).scale(pace);
                stop();
                return on;
            }
            return Levels.vec(heading).scale(Math.max(pace, TOUCH * 2)).add(flush);
        }
        untouched = 0;
        Vec3 along = Levels.vec(heading);
        if (!free(bug, Levels.moved(box, along.scale(pace)))) {
            // Into a corner: onto the next surface.
            double left = gap(bug, box, along, pace);
            Direction next = heading.getOpposite();
            heading = out;
            out = next;
            if (out == Direction.UP) {
                stop();
                return null;
            }
            return along.scale(left);
        }
        return along.scale(pace).add(press.scale(0.5));
    }

    private static double gap(EntityGlyphid bug, AABB box, Vec3 along, double pace) {
        double free = 0;
        double blocked = pace;
        for (int i = 0; i < 5; i++) {
            double mid = (free + blocked) / 2;
            if (free(bug, Levels.moved(box, along.scale(mid)))) {
                free = mid;
            } else {
                blocked = mid;
            }
        }
        return free;
    }

    private static boolean free(EntityGlyphid bug, AABB box) {
        return bug.level().noBlockCollision(bug, box);
    }
}
