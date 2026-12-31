package com.wf.wflib.colony.glyphid.nav;

import com.wf.wflib.colony.ColonyData;
import com.wf.wflib.colony.GlyphidNest;
import com.wf.wflib.colony.api.Colony;
import com.wf.wflib.colony.api.EntityGlyphid;
import com.wf.wflib.colony.api.GlyphidMind;
import com.wf.wflib.colony.api.GlyphidTasks;
import com.wf.wflib.colony.glyphid.brain.GlyphidBrain;
import com.wf.wflib.colony.nest.NestPlan;
import com.wf.wflib.platform.world.Levels;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Ways through a nest: out of it, and to a target inside it. The flow field has one floor per column. */
public final class NestRoutes {

    private static final int RECHECK_TICKS = 20;
    private static final int LOOKAHEAD = 3;
    /** Outside, a bug heads for the entrance from this far. */
    private static final double ENTRANCE_RANGE = 32.0;
    private static final double CHARGE_SQ = GlyphidBrain.CHARGE_RANGE * GlyphidBrain.CHARGE_RANGE;
    /** Any looser: feet a hair under a ledge never get onto it. */
    private static final double ARRIVED_SQ = 1.0E-6;
    private static final int RETARGET_TICKS = 30;
    /** Per block; coarser misses corners. */
    private static final int CLEAR_SAMPLES = 6;

    /** @param cells target first, daylight last */
    public record Route(NestPlan plan, int x, int y, int z, List<int[]> cells) {
    }

    private NestRoutes() {
    }

    /** Where its feet go next, or null where ordinary movement will do. */
    public static @Nullable Vec3 step(ServerLevel level, EntityGlyphid bug, @Nullable LivingEntity target, boolean targetVisible) {
        if (bug.isAirborne() || bug.mind().chewing || bug.feeding() || bug.isPassenger() || bug.hasBridgeSlot()) {
            return null;
        }
        Colony colony = nest(level, bug);
        NestPlan plan = colony == null ? null : GlyphidNest.standing(colony);
        if (plan == null) {
            return null;
        }
        int baseY = GlyphidNest.baseY(colony);
        int x = bug.getBlockX() - colony.x, y = feet(bug) - baseY, z = bug.getBlockZ() - colony.z;
        boolean inside = plan.dug(x, y, z);

        List<int[]> next = null;
        if (target != null) {
            Route route = route(colony, plan, target.blockPosition(), baseY);
            if (route != null) {
                if (targetVisible && inside && bug.distanceToSqr(target) < CHARGE_SQ) {
                    return null;
                }
                next = along(route, x, y, z);
                if (next == null && !inside) {
                    int[] entrance = route.cells.get(route.cells.size() - 1);
                    double dx = entrance[0] - x, dz = entrance[2] - z;
                    bug.mind().tunnelTo = null;
                    return dx * dx + dz * dz > ENTRANCE_RANGE * ENTRANCE_RANGE ? null : world(colony, baseY, entrance);
                }
            }
        } else if (!wantsOut(bug)) {
            return null;
        }
        if (next == null) {
            next = inside ? out(plan, x, y, z) : List.of();
        }
        return next.isEmpty() ? null : reachable(level, bug, colony, plan, new int[]{x, y, z}, next);
    }

    /** The furthest of {@code next} in a clear straight line; kept until reached. */
    private static Vec3 reachable(ServerLevel level, EntityGlyphid bug, Colony colony, NestPlan plan, int[] here, List<int[]> next) {
        GlyphidMind mind = bug.mind();
        int baseY = GlyphidNest.baseY(colony);
        if (mind.tunnelTo != null && bug.position().distanceToSqr(mind.tunnelTo) > ARRIVED_SQ
                && (bug.tickCount < mind.tunnelUntil || clear(level, bug, mind.tunnelTo))) {
            return mind.tunnelTo;
        }
        Vec3 to = null;
        for (int i = next.size() - 1; i >= 0 && to == null; i--) {
            Vec3 at = world(colony, baseY, next.get(i));
            to = clear(level, bug, at) ? at : null;
        }
        if (to == null) {
            to = nearestFit(level, bug, colony, plan, here);
        }
        if (to == null) {
            Vec3 centre = world(colony, baseY, here);
            to = bug.position().distanceToSqr(centre) > ARRIVED_SQ ? centre : world(colony, baseY, next.get(0));
        }
        mind.tunnelTo = to;
        mind.tunnelUntil = bug.tickCount + RETARGET_TICKS;
        return to;
    }

    /** Off the route, in a corner: back to the closest spot on it. */
    private static @Nullable Vec3 nearestFit(ServerLevel level, EntityGlyphid bug, Colony colony, NestPlan plan, int[] here) {
        Vec3 best = null;
        double nearest = Double.MAX_VALUE;
        for (int dy = -1; dy <= 1; dy++) {
            for (int dz = -2; dz <= 2; dz++) {
                for (int dx = -2; dx <= 2; dx++) {
                    if (plan.stepsOut(here[0] + dx, here[1] + dy, here[2] + dz) == 0) {
                        continue;
                    }
                    Vec3 at = world(colony, GlyphidNest.baseY(colony), new int[]{here[0] + dx, here[1] + dy, here[2] + dz});
                    double distance = bug.position().distanceToSqr(at);
                    if (distance > ARRIVED_SQ && distance < nearest && clear(level, bug, at)) {
                        nearest = distance;
                        best = at;
                    }
                }
            }
        }
        return best;
    }

    private static boolean clear(ServerLevel level, EntityGlyphid bug, Vec3 to) {
        Vec3 way = to.subtract(bug.position());
        int parts = Math.max(1, Mth.ceil(way.length() * CLEAR_SAMPLES));
        for (int i = 1; i <= parts; i++) {
            if (!level.noBlockCollision(bug, Levels.moved(bug.getBoundingBox(), way.scale((double) i / parts)).deflate(1.0E-4))) {
                return false;
            }
        }
        return true;
    }

    /** Whether a bug without a target has a way out of its nest to walk. */
    public static boolean leaving(ServerLevel level, EntityGlyphid bug) {
        return wantsOut(bug) && !bug.isAirborne() && !bug.feeding() && underground(level, bug);
    }

    /** Every other idle defender patrols outside. */
    private static boolean wantsOut(EntityGlyphid bug) {
        return bug.getCurrentTask() != GlyphidTasks.TASK_IDLE || bug.garrison && (bug.getId() & 1) == 0;
    }

    /** In its own nest's tunnels or rooms. */
    public static boolean underground(ServerLevel level, EntityGlyphid bug) {
        Colony colony = nest(level, bug);
        NestPlan plan = colony == null ? null : GlyphidNest.standing(colony);
        return plan != null && plan.dug(bug.getBlockX() - colony.x, feet(bug) - GlyphidNest.baseY(colony), bug.getBlockZ() - colony.z);
    }

    /** Rounding can leave the feet just under the floor. */
    private static int feet(EntityGlyphid bug) {
        return Mth.floor(bug.getY() + 0.01);
    }

    private static @Nullable Colony nest(ServerLevel level, EntityGlyphid bug) {
        GlyphidMind mind = bug.mind();
        if (bug.tickCount >= mind.nestCheckAt) {
            mind.nestCheckAt = bug.tickCount + RECHECK_TICKS;
            mind.nest = ColonyData.get(level).nearestOwning(bug.getX(), bug.getZ(), ENTRANCE_RANGE);
        }
        return mind.nest;
    }

    private static @Nullable Route route(Colony colony, NestPlan plan, BlockPos target, int baseY) {
        int x = target.getX() - colony.x, y = target.getY() - baseY, z = target.getZ() - colony.z;
        Route known = colony.route;
        if (known != null && known.plan == plan && known.x == x && known.y == y && known.z == z) {
            return known.cells.isEmpty() ? null : known;
        }
        List<int[]> cells = new ArrayList<>();
        if (plan.dug(x, y, z)) {
            for (int[] at = {x, y, z}; at != null; at = plan.wayOut(at[0], at[1], at[2])) {
                cells.add(at);
            }
        }
        Route route = new Route(plan, x, y, z, cells);
        colony.route = route;
        return cells.isEmpty() ? null : route;
    }

    private static @Nullable List<int[]> along(Route route, int x, int y, int z) {
        for (int i = 0; i < route.cells.size(); i++) {
            int[] at = route.cells.get(i);
            if (Math.abs(at[0] - x) <= 1 && Math.abs(at[1] - y) <= 1 && Math.abs(at[2] - z) <= 1) {
                List<int[]> next = new ArrayList<>(LOOKAHEAD);
                for (int j = i - 1; j >= Math.max(0, i - LOOKAHEAD); j--) {
                    next.add(route.cells.get(j));
                }
                return next;
            }
        }
        return null;
    }

    private static List<int[]> out(NestPlan plan, int x, int y, int z) {
        List<int[]> next = new ArrayList<>(LOOKAHEAD);
        int[] at = {x, y, z};
        while (next.size() < LOOKAHEAD && (at = plan.wayOut(at[0], at[1], at[2])) != null) {
            next.add(at);
        }
        return next;
    }

    private static Vec3 world(Colony colony, int baseY, int[] at) {
        return Levels.vec(colony.x + at[0] + 0.5, baseY + at[1], colony.z + at[2] + 0.5);
    }
}
