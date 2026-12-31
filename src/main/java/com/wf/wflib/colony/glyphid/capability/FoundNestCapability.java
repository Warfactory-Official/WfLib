package com.wf.wflib.colony.glyphid.capability;

import com.wf.wflib.colony.api.Colony;
import org.jetbrains.annotations.Nullable;
import com.google.gson.JsonObject;
import com.wf.wflib.colony.ColonyData;
import com.wf.wflib.colony.ColonyManager;
import com.wf.wflib.colony.api.ColonyContent;
import com.wf.wflib.colony.api.EntityGlyphid;
import com.wf.wflib.colony.api.GlyphidTasks;
import com.wf.wflib.colony.api.GlyphidWaypoint;
import com.wf.wflib.colony.api.PollutionSources;
import com.wf.wflib.colony.api.capability.GlyphidCapability;
import com.wf.wflib.colony.api.capability.GlyphidTags;
import com.wf.wflib.core.api.ChunkTicketOps;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.Set;

/**
 * How a colony becomes two: idle and unattached, picks a site (near a pollution hotspot within {@code pollution_range}
 * when there is one, scattered {@code lure_spread}; else within {@code range} of home), marks it, sits on it
 * {@code settle_ticks} (a site it was chased off is not settled anyway), then becomes the colony. Nests at least
 * {@code spacing} apart. Solitary: keeps its own orders.
 */
public final class FoundNestCapability implements GlyphidCapability<FoundNestCapability.Params, FoundNestCapability.State> {

    public record Params(int interval, int range, int pollutionRange, int lureSpread, int spacing, int settleTicks,
                         int attempts, int waypointRadius, int waypointMaxAge) {
    }

    public static final class State {
        int settling;
        /** Written by the main-thread settle op; consumed by the owning tick. 0 none, 1 founded, -1 refused. */
        volatile int settleResult;
        boolean settleQueued;
    }

    @Override
    public ResourceLocation id() {
        return Capabilities.id("found_nest");
    }

    @Override
    public Set<ResourceLocation> tags() {
        return Set.of(GlyphidTags.COLONIZE);
    }

    @Override
    public Params parse(JsonObject o) {
        return new Params(GsonHelper.getAsInt(o, "interval"), GsonHelper.getAsInt(o, "range"),
                GsonHelper.getAsInt(o, "pollution_range"), GsonHelper.getAsInt(o, "lure_spread"),
                GsonHelper.getAsInt(o, "spacing"), GsonHelper.getAsInt(o, "settle_ticks"),
                GsonHelper.getAsInt(o, "attempts"), GsonHelper.getAsInt(o, "waypoint_radius"),
                GsonHelper.getAsInt(o, "waypoint_max_age"));
    }

    @Override
    public State newState(Params params) {
        return new State();
    }

    @Override
    public boolean solitary() {
        return true;
    }

    @Override
    public void serverStep(EntityGlyphid bug, Params p, State s) {
        if (!(bug.level() instanceof ServerLevel server) || bug.tickCount % p.interval != 0) {
            return;
        }
        if (s.settleQueued) {
            applySettle(bug, s);
            return;
        }
        if (bug.getCurrentTask() != GlyphidTasks.TASK_BUILD_HIVE) {
            if (bug.getWaypoint() == null && bug.getTarget() == null) {
                chooseSite(bug, p, s, server);
            }
            return;
        }
        if (!bug.isAtDestination()) {
            s.settling = 0;
            return;
        }
        s.settling += p.interval;
        if (s.settling >= p.settleTicks) {
            s.settling = 0;
            s.settleQueued = true;
            int x = bug.getBlockX(), y = bug.getBlockY(), z = bug.getBlockZ();
            ChunkTicketOps.run(server, () -> s.settleResult = ColonyManager.settle(server, x, y, z, home(server, bug)) == null ? -1 : 1);
            applySettle(bug, s);
        }
    }

    private static @Nullable Colony home(ServerLevel server, EntityGlyphid bug) {
        Colony near = bug.hasHome ? ColonyData.get(server).nearest(bug.homeX, bug.homeZ) : null;
        return near != null && near.x == bug.homeX && near.z == bug.homeZ ? near : null;
    }

    private static void chooseSite(EntityGlyphid bug, Params p, State s, ServerLevel server) {
        ColonyData registry = ColonyData.get(server);
        BlockPos lure = PollutionSources.hotspot(server, bug.homeX, bug.homeZ, p.pollutionRange);
        int centreX = lure != null ? lure.getX() : bug.homeX;
        int centreZ = lure != null ? lure.getZ() : bug.homeZ;
        int spread = lure != null ? p.lureSpread : p.range;
        for (int attempt = 0; attempt < p.attempts; attempt++) {
            int x = centreX + bug.getRandom().nextInt(spread * 2 + 1) - spread;
            int z = centreZ + bug.getRandom().nextInt(spread * 2 + 1) - spread;
            if (!suitable(bug, p, server, registry, x, z)) {
                continue;
            }
            GlyphidWaypoint site = new GlyphidWaypoint(ColonyContent.GLYPHID_WAYPOINT.get(), server);
            site.setWaypointType(GlyphidTasks.TASK_BUILD_HIVE);
            site.radius = p.waypointRadius;
            site.maxAge = p.waypointMaxAge;
            site.moveTo(x, server.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z, 0.0F, 0.0F);
            server.addFreshEntity(site);
            bug.setCurrentTask(GlyphidTasks.TASK_BUILD_HIVE, site);
            bug.communicate(GlyphidTasks.TASK_BUILD_HIVE, site);
            s.settling = 0;
            return;
        }
    }

    private static boolean suitable(EntityGlyphid bug, Params p, ServerLevel server, ColonyData registry, int x, int z) {
        double dx = x - bug.homeX, dz = z - bug.homeZ;
        if (dx * dx + dz * dz < (double) p.spacing * p.spacing || !server.hasChunk(x >> 4, z >> 4)
                || registry.anyWithin(x, z, p.spacing)) {
            return false;
        }
        BlockPos below = new BlockPos(x, server.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
        BlockState ground = server.getBlockState(below);
        return !ground.isAir() && ground.getFluidState().isEmpty() && ground.isSolidRender(server, below);
    }

    private static void applySettle(EntityGlyphid bug, State s) {
        int result = s.settleResult;
        if (result == 0) {
            return;
        }
        s.settleResult = 0;
        s.settleQueued = false;
        if (result < 0) {
            // Too near spawn, or the colony cap is full.
            bug.setCurrentTask(GlyphidTasks.TASK_IDLE, null);
            return;
        }
        bug.discard();
    }
}
