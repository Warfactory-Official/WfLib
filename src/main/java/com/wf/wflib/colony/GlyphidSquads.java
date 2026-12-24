package com.wf.wflib.colony;

import com.wf.wflib.colony.debug.SwarmProfiler;
import com.wf.wflib.colony.api.EntityGlyphid;
import com.wf.wflib.colony.api.GlyphidTasks;
import com.wf.wflib.colony.glyphid.GlyphidTracker;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.wf.wflib.colony.api.GlyphidCastes;
import com.wf.wflib.colony.api.GlyphidObjective;
import net.minecraft.resources.ResourceLocation;
import java.util.Arrays;
import java.util.function.ToDoubleFunction;

/**
 * Splits a swarm into squads and gives each something different to do: a swarm is several problems at once. Each
 * squad's doctrine tags are filled first, the rest balanced by power. Between reforms {@link GlyphidTactics} runs per
 * squad. A host too small to split is one squad on its primary objective, members left on their march.
 */
public final class GlyphidSquads {

    /** Ticks between tactic passes. */
    static final int TACTIC_INTERVAL = 20;
    /** Squads from the last reform, per level. Server thread. */
    private static final Map<ServerLevel, List<GlyphidSquad>> SQUADS = new HashMap<>();

    /** Ticks between reassignments. Also how stale a squad's fix on a moving player can get. */
    public static final int REFORM_INTERVAL = 100;
    /** Most squads one swarm will divide into, however many objectives are going. */
    public static final int MAX_SQUADS = 4;
    /** Below this many bugs a squad is not a squad, it is a casualty. Bounds the split for small swarms. */
    public static final int MIN_PER_SQUAD = 4;
    /** How far from the swarm something has to be before it stops being worth splitting up over. */
    private static final double OBJECTIVE_RANGE = 96.0;
    /** How far to look along the line to an objective for the wall in the way. */
    private static final double BREACH_REACH = 48.0;
    /** How far apart two machine objectives must be to be different parts of a base: about a room. */
    private static final double MACHINE_SEPARATION = 24.0;
    /** Size of the cell that decides two glyphids came from the same place, as a power of two. */
    private static final int HOME_CELL_BITS = 6;

    private GlyphidSquads() {
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        SQUADS.remove(event.getLevel());
    }

    public static void tick(ServerLevel level) {
        if (level.getGameTime() % REFORM_INTERVAL != 0L) {
            if (level.getGameTime() % TACTIC_INTERVAL == 0L) {
                List<GlyphidSquad> squads = SQUADS.get(level);
                if (squads != null) {
                    squads.removeIf(squad -> !squad.alive());
                    for (GlyphidSquad squad : squads) {
                        GlyphidTactics.run(level, squad);
                    }
                }
            }
            return;
        }
        SQUADS.put(level, new ArrayList<>());
        Set<EntityGlyphid> swarm = GlyphidTracker.glyphids(level);
        if (swarm.isEmpty()) {
            return;
        }
        long t = SwarmProfiler.begin();
        try {
            split(level, swarm);
        } finally {
            SwarmProfiler.end(SwarmProfiler.Phase.SQUAD, t);
        }
    }

    private static void split(ServerLevel level, Set<EntityGlyphid> swarm) {

        Map<Long, List<EntityGlyphid>> hosts = new HashMap<>();
        for (EntityGlyphid bug : swarm) {
            if (!splits(bug)) {
                continue;
            }
            hosts.computeIfAbsent(homeCell(bug), k -> new ArrayList<>()).add(bug);
        }
        for (List<EntityGlyphid> host : hosts.values()) {
            if (splittable(host.size())) {
                assign(level, host);
            } else {
                double cx = median(host, EntityGlyphid::getX), cy = median(host, EntityGlyphid::getY);
                double cz = median(host, EntityGlyphid::getZ);
                SQUADS.get(level).add(new GlyphidSquad(discover(level, host, cx, cy, cz).get(0), host));
            }
        }
    }

    /** Whether a group this size is worth dividing, rather than being one squad already. */
    public static boolean splittable(int hostSize) {
        return hostSize >= MIN_PER_SQUAD * 2;
    }

    /** Whether this glyphid takes part in the split at all. */
    public static boolean splits(EntityGlyphid bug) {
        return bug.hasHome && !bug.caste().solitary();
    }

    /**
     * Which group of warbands this glyphid belongs to: where it came from, quantised, since a warband spreads as it
     * lands and the exact block would give forty hosts of one.
     */
    public static long homeCell(EntityGlyphid bug) {
        return ((long) (bug.homeX >> HOME_CELL_BITS) << 32) ^ (bug.homeZ >> HOME_CELL_BITS) & 0xFFFFFFFFL;
    }

    private static void assign(ServerLevel level, List<EntityGlyphid> members) {
        double centreX = median(members, EntityGlyphid::getX);
        double centreY = median(members, EntityGlyphid::getY);
        double centreZ = median(members, EntityGlyphid::getZ);

        List<GlyphidObjective> objectives = discover(level, members, centreX, centreY, centreZ);
        int squads = Math.min(Math.min(objectives.size(), MAX_SQUADS), members.size() / MIN_PER_SQUAD);
        if (squads <= 0) {
            return;
        }

        // Sorted by power descending, then by id so an unchanged roster splits the same way twice running.
        members.sort(Comparator.comparingDouble((EntityGlyphid bug) -> -bug.getStats().power())
                .thenComparingInt(EntityGlyphid::getId));

        List<Map<ResourceLocation, Integer>> wants = new ArrayList<>(squads);
        for (int i = 0; i < squads; i++) {
            wants.add(GlyphidCastes.wants(objectives.get(i).kind()));
        }
        List<Vec3> at = new ArrayList<>(squads);
        for (int i = 0; i < squads; i++) {
            at.add(new Vec3(objectives.get(i).x() + 0.5, objectives.get(i).y(), objectives.get(i).z() + 0.5));
        }
        List<List<EntityGlyphid>> rosters = GlyphidComposition.split(members, wants, at, level.getGameTime());
        for (int i = 0; i < squads; i++) {
            for (EntityGlyphid bug : rosters.get(i)) {
                order(level, bug, i, objectives.get(i));
            }
            SQUADS.get(level).add(new GlyphidSquad(objectives.get(i), rosters.get(i)));
        }
    }

    /** Point one glyphid at its squad's objective. */
    private static void order(ServerLevel level, EntityGlyphid bug, int squad, GlyphidObjective objective) {
        // Captured before the first overwrite, or the warband's own destination is lost on the first split.
        if (!bug.hasRally) {
            GlyphidObjective rally = rallyOf(bug);
            bug.hasRally = true;
            bug.rallyX = rally.x();
            bug.rallyY = rally.y();
            bug.rallyZ = rally.z();
        }
        bug.squad = squad;
        bug.objective = objective;
        if (bug.order() != null) {
            // Carrying a command: its march resumes when the order ends.
            return;
        }
        bug.taskX = objective.x();
        bug.taskZ = objective.z();
        bug.taskY = level.hasChunk(objective.x() >> 4, objective.z() >> 4)
                ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, objective.x(), objective.z())
                : objective.y();
        if (bug.getCurrentTask() != GlyphidTasks.TASK_FOLLOW) {
            bug.setCurrentTask(GlyphidTasks.TASK_FOLLOW, null);
        }
    }

    /** What is worth splitting up over, best first. */
    private static List<GlyphidObjective> discover(ServerLevel level, List<EntityGlyphid> members,
                                                   double centreX, double centreY, double centreZ) {
        List<GlyphidObjective> out = new ArrayList<>();

        List<ServerPlayer> players = new ArrayList<>(level.players());
        players.sort(Comparator.comparingDouble(p -> distanceSq(p.getX(), p.getZ(), centreX, centreZ)));
        for (ServerPlayer player : players) {
            if (player.isSpectator() || player.isCreative()) {
                continue;
            }
            if (distanceSq(player.getX(), player.getZ(), centreX, centreZ) > OBJECTIVE_RANGE * OBJECTIVE_RANGE) {
                continue;
            }
            out.add(GlyphidObjective.player(player.getUUID(), player.getX(), player.getY(), player.getZ()));
            if (out.size() >= MAX_SQUADS) {
                break;
            }
        }

        addMachines(level, out, centreX, centreZ);

        EntityGlyphid first = members.get(0);
        GlyphidObjective rally = rallyOf(first);

        GlyphidObjective primary = out.isEmpty() ? rally : out.get(0);
        BlockPos wall = obstruction(level, centreX, centreY, centreZ, primary);
        if (wall != null) {
            out.add(GlyphidObjective.breach(wall.getX(), wall.getY(), wall.getZ()));
        }

        out.add(rally);
        return out;
    }

    /**
     * Where a squad with nothing better to do goes: one rule read at three times, being whatever this glyphid was
     * doing before any squad touched it.
     */
    private static GlyphidObjective rallyOf(EntityGlyphid bug) {
        if (bug.hasRally) {
            return GlyphidObjective.rally(bug.rallyX, bug.rallyY, bug.rallyZ);
        }
        return bug.getCurrentTask() == GlyphidTasks.TASK_FOLLOW
                ? GlyphidObjective.rally(bug.taskX, bug.taskY, bug.taskZ)
                : GlyphidObjective.rally(bug.homeX, bug.homeY, bug.homeZ);
    }

    /**
     * What there is to wreck, best first: the block-precise machine where the base is loaded, the cluster centre
     * where it is not.
     */
    private static void addMachines(ServerLevel level, List<GlyphidObjective> out,
                                    double centreX, double centreZ) {
        BlockPos first = ColonyIndustry.pressingMachine(level, centreX, centreZ, OBJECTIVE_RANGE, null, 0.0);
        if (first != null) {
            out.add(GlyphidObjective.machines(first.getX(), first.getY(), first.getZ()));
            BlockPos second = ColonyIndustry.pressingMachine(level, centreX, centreZ, OBJECTIVE_RANGE,
                    first, MACHINE_SEPARATION);
            if (second != null) {
                out.add(GlyphidObjective.machines(second.getX(), second.getY(), second.getZ()));
            }
            return;
        }

        ColonyIndustry.Base base = ColonyIndustry.baseWithin(level, centreX, centreZ, OBJECTIVE_RANGE);
        if (base == null) {
            return;
        }
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, base.centerX(), base.centerZ());
        out.add(GlyphidObjective.machines(base.centerX(), y, base.centerZ()));
    }

    /** The first wall between the swarm and where it wants to be, or null if the way is open enough. */
    private static @Nullable BlockPos obstruction(ServerLevel level, double x, double y, double z,
                                                  GlyphidObjective towards) {
        Vec3 from = new Vec3(x, y + 1.5, z);
        Vec3 to = new Vec3(towards.x() + 0.5, towards.y() + 1.5, towards.z() + 0.5);
        if (from.distanceTo(to) > BREACH_REACH) {
            to = from.add(to.subtract(from).normalize().scale(BREACH_REACH));
        }
        BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, CollisionContext.empty()));
        if (hit.getType() != HitResult.Type.BLOCK) {
            return null;
        }
        if (!hit.getDirection().getAxis().isHorizontal()) {
            return null;
        }
        BlockPos wall = hit.getBlockPos();
        return level.getBlockState(wall.above()).isSolidRender(level, wall.above()) ? wall : null;
    }

    private static double median(List<EntityGlyphid> members, ToDoubleFunction<EntityGlyphid> axis) {
        double[] values = new double[members.size()];
        for (int i = 0; i < values.length; i++) {
            values[i] = axis.applyAsDouble(members.get(i));
        }
        Arrays.sort(values);
        return values[values.length / 2];
    }

    private static double distanceSq(double ax, double az, double bx, double bz) {
        double dx = ax - bx;
        double dz = az - bz;
        return dx * dx + dz * dz;
    }
}
