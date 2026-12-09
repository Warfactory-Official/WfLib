package com.wf.wflib.explosion.api;

import com.wf.wflib.explosion.debug.ExplosionTrace;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

import java.util.HashSet;
import java.util.Set;

public class BlockAllocatorStandard implements IBlockAllocator {

    protected final int resolution;

    public BlockAllocatorStandard() {
        this(16);
    }

    public BlockAllocatorStandard(int resolution) {
        this.resolution = resolution;
    }

    @Override
    public Set<BlockPos> allocate(ExplosionAEF explosion, Level level, double x, double y, double z, float size) {
        Set<BlockPos> affectedBlocks = new HashSet<>();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        for (int i = 0; i < resolution; ++i) {
            for (int j = 0; j < resolution; ++j) {
                for (int k = 0; k < resolution; ++k) {
                    // Shell cells only; interior would retrace existing rays.
                    if (i != 0 && i != resolution - 1 && j != 0 && j != resolution - 1 && k != 0 && k != resolution - 1) {
                        continue;
                    }

                    double dx = (i / (resolution - 1.0F) * 2.0F - 1.0F);
                    double dy = (j / (resolution - 1.0F) * 2.0F - 1.0F);
                    double dz = (k / (resolution - 1.0F) * 2.0F - 1.0F);
                    double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    dx /= dist;
                    dy /= dist;
                    dz /= dist;

                    float power = size * (0.7F + level.random.nextFloat() * 0.6F);
                    double cx = x, cy = y, cz = z;
                    boolean broke = false;

                    for (float step = 0.3F; power > 0.0F; power -= step * 0.75F) {
                        cursor.set(Mth.floor(cx), Mth.floor(cy), Mth.floor(cz));
                        BlockState state = level.getBlockState(cursor);

                        if (!state.isAir()) {
                            float cost = (blockResistance(explosion, level, cursor, state, power) + 0.3F) * step;
                            float before = power;
                            power -= cost;
                            if (power <= 0.0F) {
                                spent(explosion, level, cursor, state, before, cost);
                            } else if (canDestroy(explosion, level, cursor, state, power)) {
                                affectedBlocks.add(cursor.immutable());
                                broke = true;
                            }
                        }

                        cx += dx * step;
                        cy += dy * step;
                        cz += dz * step;
                    }

                    ExplosionTrace.ray(x, y, z, cx, cy, cz, broke);
                }
            }
        }

        return affectedBlocks;
    }

    protected float blockResistance(ExplosionAEF explosion, Level level, BlockPos pos, BlockState state, float power) {
        FluidState fluid = state.getFluidState();
        float resistance = Math.max(state.getExplosionResistance(level, pos, explosion.compat),
                fluid.getExplosionResistance(level, pos, explosion.compat));
        return explosion.exploder != null
                ? explosion.exploder.getBlockExplosionResistance(explosion.compat, level, pos, state, fluid, resistance)
                : resistance;
    }

    /** Ray died in {@code pos}: {@code before / cost} of a break, (0,1]. */
    protected void spent(ExplosionAEF explosion, Level level, BlockPos pos, BlockState state, float before, float cost) {
        if (canDestroy(explosion, level, pos, state, before)) {
            explosion.chip(pos, before / cost);
        }
    }

    protected boolean canDestroy(ExplosionAEF explosion, Level level, BlockPos pos, BlockState state, float power) {
        return explosion.exploder == null || explosion.exploder.shouldBlockExplode(explosion.compat, level, pos, state, power);
    }
}
