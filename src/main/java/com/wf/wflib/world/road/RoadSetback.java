package com.wf.wflib.world.road;

import com.wf.wflib.world.WorldSystem;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.feature.Feature;


/**
 * Neighbour chunks decorate after this chunk's road and write up to 16 blocks into it => features in these tags
 * are refused near a road. Worldgen only: saplings and bone meal grow anywhere.
 */
public final class RoadSetback {

    /** Trees, huge mushrooms / fungi: canopy radius, trunk height. */
    public static final TagKey<Feature<?>> CANOPY = TagKey.create(Registries.FEATURE, WorldSystem.id("road_setback/canopy"));
    /** {@code LakeFeature}: 16 x 8 x 16 box centred on origin, lowered 4. */
    public static final TagKey<Feature<?>> POOL = TagKey.create(Registries.FEATURE, WorldSystem.id("road_setback/pool"));

    /** GTCEu {@code FluidSproutFeature}: buried sphere r <= 13, 3-wide column up to a surface fountain. */
    public static final TagKey<Feature<?>> SPROUT = TagKey.create(Registries.FEATURE, WorldSystem.id("road_setback/sprout"));

    private static final double CANOPY_REACH = 5.0;
    private static final int CANOPY_HEIGHT = 32;
    /** Box corner: 8 * sqrt(2). */
    private static final double POOL_REACH = 11.5;
    private static final int POOL_DEPTH = 4;
    private static final int SPROUT_REACH = 13;

    private RoadSetback() {}

    public static boolean refuses(WorldGenLevel level, Feature<?> feature, BlockPos origin) {
        if (!(level instanceof WorldGenRegion)) {
            return false;
        }
        Holder<Feature<?>> holder = BuiltInRegistries.FEATURE.wrapAsHolder(feature);
        int y = origin.getY();
        if (holder.is(CANOPY)) {
            return refusesTree(level, origin, CANOPY_REACH);
        }
        double reach;
        int minY;
        int maxY;
        if (holder.is(POOL)) {
            reach = POOL_REACH;
            minY = y - POOL_DEPTH;
            maxY = y + POOL_DEPTH;
        } else if (holder.is(SPROUT)) {
            reach = SPROUT_REACH;
            minY = y - SPROUT_REACH;
            maxY = Integer.MAX_VALUE;
        } else {
            return false;
        }
        return near(level, origin, reach, minY, maxY);
    }

    /** {@code canopy}: leaf radius; raised to the vanilla tree reach. */
    public static boolean refusesTree(LevelAccessor level, BlockPos origin, double canopy) {
        // Origin up to sweep height over the deck still hangs leaves into it.
        return level instanceof WorldGenRegion region && near(region, origin, Math.max(canopy, CANOPY_REACH),
                origin.getY() - RoadRasterizer.CANOPY_REACH, origin.getY() + CANOPY_HEIGHT);
    }

    private static boolean near(WorldGenLevel level, BlockPos origin, double reach, int minY, int maxY) {
        RoadIndex index = RoadIndexManager.get(level.getLevel());
        return !index.isEmpty() && index.near(origin.getX(), origin.getZ(), reach, minY, maxY);
    }
}
