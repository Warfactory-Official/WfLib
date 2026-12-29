package com.wf.wflib.mist.api;

import com.wf.wflib.gas.api.VolatileApi;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Releases a wall-respecting cloud of a fluid's gas into the simulation. */
public final class GasCloud {
    public static final int DEFAULT_RADIUS = 6;
    public static final int DEFAULT_MAX_CELLS = 2048;
    public static final int DEFAULT_DURATION = 300;

    private GasCloud() {
    }

    public static int spawn(Level level, Fluid fluid, Vec3 center) {
        return spawn(level, fluid, center, DEFAULT_RADIUS, DEFAULT_MAX_CELLS, DEFAULT_DURATION);
    }

    /** @return blocks filled */
    public static int spawn(Level level, Fluid fluid, Vec3 center, int radius, int maxCells, int duration) {
        return spawn(level, fluid, center, radius, maxCells, duration, -1);
    }

    /**
     * Flood-fills reachable air from {@code center}.
     *
     * @param tint dye RGB for smoke; -1 = the fluid's own colour
     * @return blocks filled
     */
    public static int spawn(Level level, Fluid fluid, Vec3 center, int radius, int maxCells, int duration, int tint) {
        if (!(level instanceof ServerLevel server)) {
            return 0;
        }
        VolumetricFill.Fill fill = VolumetricFill.flood(level, BlockPos.containing(center), radius, maxCells, true);
        if (fill == null || fill.count() == 0) {
            return 0;
        }
        List<int[]> boxes = VolumetricFill.decompose(fill);
        long[] cells = new long[fill.count()];
        int filled = 0;
        for (int[] b : boxes) {
            for (int x = b[0]; x <= b[3]; x++) {
                for (int y = b[1]; y <= b[4]; y++) {
                    for (int z = b[2]; z <= b[5]; z++) {
                        cells[filled++] = BlockPos.asLong(fill.minX() + x, fill.minY() + y, fill.minZ() + z);
                    }
                }
            }
        }
        release(server, fluid, center, radius, cells, duration, tint);
        return filled;
    }

    /** A puddle: the passable blocks of a disc {@code radius} wide and {@code height} tall, standing on {@code base}. */
    public static int pool(Level level, Fluid fluid, Vec3 base, float radius, float height, int duration) {
        if (!(level instanceof ServerLevel server)) {
            return 0;
        }
        it.unimi.dsi.fastutil.longs.LongArrayList cells = new it.unimi.dsi.fastutil.longs.LongArrayList();
        int reach = net.minecraft.util.Mth.ceil(radius);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos origin = BlockPos.containing(base);
        for (int x = -reach; x <= reach; x++) {
            for (int z = -reach; z <= reach; z++) {
                if (x * x + z * z > radius * radius + 0.5F) {
                    continue;
                }
                for (int y = 0; y < Math.max(1, Math.round(height)); y++) {
                    pos.setWithOffset(origin, x, y, z);
                    if (level.isLoaded(pos) && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) {
                        cells.add(pos.asLong());
                    }
                }
            }
        }
        release(server, fluid, base, radius, cells.toLongArray(), duration, -1);
        return cells.size();
    }

    private static void release(ServerLevel level, Fluid fluid, Vec3 center, float radius, long[] cells, int duration,
                                int tint) {
        VolatileApi.release(level, MistGases.of(fluid, tint), cells, duration);
        MistReleases.add(level, fluid, center, radius, duration);
    }
}
