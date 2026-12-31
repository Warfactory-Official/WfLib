package com.wf.wflib.colony;

import com.mojang.logging.LogUtils;
import com.wf.wflib.colony.api.Colony;
import com.wf.wflib.colony.api.ColonyContent;
import com.wf.wflib.colony.api.ColonyNestEvent;
import com.wf.wflib.colony.api.SpawnProfile;
import com.wf.wflib.colony.nest.NestPlan;
import com.wf.wflib.colony.nest.NestShape;
import com.wf.wflib.platform.event.Events;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The blocks a colony is, once somebody is close enough for it to need any. */
public final class GlyphidNest {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** Rooms of a colony without buds. */
    public static final int FIRST_ROOMS = 2;
    private static final int MAX_NEST_TIER = 4;
    /** Slope fitting: ground cleared around and above the nest, legs grown below it. */
    private static final int APRON = 3;
    private static final int CLEAR_HEIGHT = 16;
    private static final int LEG_DEPTH = 12;

    /** @param reinforced how many of {@code blocks} were hardened flesh */
    public record Result(int blocks, int reinforced, List<BlockPos> chambers) {
    }

    private GlyphidNest() {
    }

    public static int budCap(int tier) {
        return Math.min(ColonyConfig.budCapBase() + ColonyConfig.budCapPerTier() * tier,
                NestShape.stages(nestTier(tier)) - FIRST_ROOMS);
    }

    private static int nestTier(int tier) {
        return Math.min(tier, MAX_NEST_TIER);
    }

    private static NestPlan plan(Colony colony, int buds) {
        return NestPlan.of(colony.nestShape, colony.id.getMostSignificantBits() ^ colony.id.getLeastSignificantBits(),
                nestTier(colony.tier), FIRST_ROOMS + buds);
    }

    /** The nest as it stands; null while unbuilt. */
    public static @Nullable NestPlan standing(Colony colony) {
        return colony.built ? colony.standingPlan(() -> plan(colony, colony.laidBuds)) : null;
    }

    /** World y of the plan's y 0. */
    public static int baseY(Colony colony) {
        return colony.y - 1;
    }

    /**
     * Lay whatever the colony has dug and not built yet, once every chunk it reaches is loaded.
     *
     * @return null when there is nothing to lay or a chunk is missing
     */
    public static @Nullable Result build(ServerLevel level, Colony colony) {
        if (!colony.hasResolvedY() || colony.built && colony.laidBuds >= colony.buds || !loaded(level, colony)) {
            return null;
        }
        if (colony.nestShape == null) {
            colony.nestShape = shape(level, colony);
        }
        NestPlan before = standing(colony);
        NestPlan plan = plan(colony, colony.buds);
        Result result = lay(level, colony, before, plan);
        colony.spawners = (before == null ? 0 : colony.spawners) + result.chambers().size();
        colony.laidBuds = colony.buds;
        colony.nestReach = plan.radius();
        colony.built = true;
        ColonyData.get(level).setDirty();
        offerSites(level, colony, before, plan);
        LOGGER.debug("[wflib] laid {}: {} blocks ({} reinforced), {} chambers", colony, result.blocks(),
                result.reinforced(), result.chambers().size());
        return result;
    }

    private static boolean loaded(ServerLevel level, Colony colony) {
        int reach = NestPlan.MAX_RADIUS + APRON;
        for (int x = colony.x - reach >> 4; x <= colony.x + reach >> 4; x++) {
            for (int z = colony.z - reach >> 4; z <= colony.z + reach >> 4; z++) {
                if (level.getChunkSource().getChunkNow(x, z) == null) {
                    return false;
                }
            }
        }
        return true;
    }

    /** The profile's shape; TOWER where the ground is too shallow for it. */
    private static NestShape shape(ServerLevel level, Colony colony) {
        SpawnProfile profile = ColonySpawns.profile(level, colony);
        NestShape wanted = profile == null ? NestShape.SPIRAL : profile.nest();
        colony.nestShape = wanted;
        int depth = plan(colony, NestShape.stages(nestTier(colony.tier)) - FIRST_ROOMS).depth();
        return baseY(colony) - depth > level.getMinBuildHeight() ? wanted : NestShape.TOWER;
    }

    private static Result lay(ServerLevel level, Colony colony, @Nullable NestPlan before, NestPlan plan) {
        int base = baseY(colony);
        double crust = crustShare(ColonyData.get(level).evolution());
        int hardAbove = -(int) Math.floor(crust * (plan.depth() + 1));
        Block flesh = ColonyContent.GLYPHID_NEST.get();
        Block hardened = ColonyContent.GLYPHID_NEST_REINFORCED.get();
        int[] counts = new int[2];

        fitToGround(level, colony, plan, crust < 0 ? flesh : hardened);
        plan.changes(before, (x, y, z, solid) -> {
            boolean hard = solid && crust >= 0 && y > hardAbove;
            if (put(level, new BlockPos(colony.x + x, base + y, colony.z + z), !solid ? Blocks.AIR : hard ? hardened : flesh)) {
                counts[0]++;
                counts[1] += hard ? 1 : 0;
            }
        });

        List<BlockPos> chambers = new ArrayList<>();
        for (NestPlan.Site site : added(before, plan)) {
            BlockPos pos = at(colony, site.hatch()).below();
            if (put(level, pos, ColonyContent.GLYPHID_SPAWNER.get())) {
                chambers.add(pos);
            }
        }
        return new Result(counts[0], counts[1], chambers);
    }

    private static List<NestPlan.Site> added(@Nullable NestPlan before, NestPlan plan) {
        Set<NestPlan.Spot> old = new HashSet<>();
        if (before != null) {
            before.sites().forEach(site -> old.add(site.hatch()));
        }
        return plan.sites().stream().filter(site -> !old.contains(site.hatch())).toList();
    }

    private static BlockPos at(Colony colony, NestPlan.Spot spot) {
        return new BlockPos(colony.x + spot.x(), baseY(colony) + spot.y(), colony.z + spot.z());
    }

    private static boolean put(ServerLevel level, BlockPos pos, Block block) {
        if (level.isOutsideBuildHeight(pos) || level.getBlockState(pos).getDestroySpeed(level, pos) < 0) {
            return false;
        }
        PendingChunkEditData.get(level).submit(level, pos, block);
        return true;
    }

    private static void fitToGround(ServerLevel level, Colony colony, NestPlan plan, Block flesh) {
        int reach = NestPlan.MAX_RADIUS;
        boolean[][] raised = new boolean[reach * 2 + 1][reach * 2 + 1];
        for (int x = -reach; x <= reach; x++) {
            for (int z = -reach; z <= reach; z++) {
                raised[x + reach][z + reach] = !plan.untouched(x, 1, z) || !plan.untouched(x, 2, z);
            }
        }
        int base = baseY(colony);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = -reach; x <= reach; x++) {
            for (int z = -reach; z <= reach; z++) {
                if (!near(raised, x + reach, z + reach)) {
                    continue;
                }
                int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, colony.x + x, colony.z + z) - 1 - base;
                for (int y = 1; y <= Math.min(top, CLEAR_HEIGHT); y++) {
                    cursor.set(colony.x + x, base + y, colony.z + z);
                    BlockState state = level.getBlockState(cursor);
                    if (plan.untouched(x, y, z) && !state.isAir() && state.getFluidState().isEmpty()
                            && !state.is(ColonyContent.GLYPHID_NEST.get()) && !state.is(ColonyContent.GLYPHID_NEST_REINFORCED.get())) {
                        put(level, cursor.immutable(), Blocks.AIR);
                    }
                }
                if (plan.untouched(x, 1, z)) {
                    continue;
                }
                for (int y = 0; y > -LEG_DEPTH && plan.untouched(x, y, z); y--) {
                    cursor.set(colony.x + x, base + y, colony.z + z);
                    if (!level.getBlockState(cursor).canBeReplaced()) {
                        break;
                    }
                    put(level, cursor.immutable(), flesh);
                }
            }
        }
    }

    private static boolean near(boolean[][] raised, int x, int z) {
        for (int i = Math.max(0, x - APRON); i <= Math.min(raised.length - 1, x + APRON); i++) {
            for (int j = Math.max(0, z - APRON); j <= Math.min(raised.length - 1, z + APRON); j++) {
                if (raised[i][j]) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void offerSites(ServerLevel level, Colony colony, @Nullable NestPlan before, NestPlan plan) {
        List<ColonyNestEvent.Site> sites = new ArrayList<>();
        for (NestPlan.Site site : added(before, plan)) {
            sites.add(new ColonyNestEvent.Site(at(colony, site.hatch()).below(), ColonyNestEvent.Kind.SPAWNER));
            ColonyNestEvent.Kind kind = switch (site.room()) {
                case GUARD -> ColonyNestEvent.Kind.GUARD_FLOOR;
                case BROOD -> ColonyNestEvent.Kind.BROOD_FLOOR;
                case QUEEN -> ColonyNestEvent.Kind.QUEEN_FLOOR;
            };
            Set<BlockPos> laid = GlyphidClutches.lay(level, colony, site.room(), at(colony, site.hatch()),
                    site.floor().stream().map(spot -> at(colony, spot)).toList(), before == null);
            site.floor().stream().filter(spot -> !laid.contains(at(colony, spot))).forEach(spot -> sites.add(new ColonyNestEvent.Site(at(colony, spot), kind)));
        }
        Events.post(new ColonyNestEvent(level, colony, sites));
    }

    /** Share of the nest's depth laid as hardened flesh, top down; the mound itself from 0 on. -1 => none. */
    static double crustShare(float evolution) {
        double start = ColonyConfig.reinforcedEvolution();
        if (evolution < start) {
            return -1;
        }
        return start >= 1.0 ? 1.0 : (evolution - start) / (1.0 - start);
    }
}
