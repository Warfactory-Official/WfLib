package com.wf.wflib.gas.world;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Fire sitting on burning gas. */
public class GasFlameBlock extends BaseFireBlock {
    private static final MapCodec<GasFlameBlock> CODEC = simpleCodec(GasFlameBlock::new);
    private static final int CHECK_TICKS = 20;

    public GasFlameBlock(Properties properties) {
        super(properties, 1.0F);
    }

    @Override
    protected MapCodec<GasFlameBlock> codec() {
        return CODEC;
    }

    @Override
    protected boolean canBurn(BlockState state) {
        return true;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return true;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean isMoving) {
        super.onPlace(state, level, pos, oldState, isMoving);
        level.scheduleTick(pos, this, CHECK_TICKS);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (Blocks.FIRE.defaultBlockState().canSurvive(level, pos)) {
            level.setBlockAndUpdate(pos, Blocks.FIRE.defaultBlockState());
        } else if (GasStore.of(level).gasAt(pos.below()) == 0) {
            level.removeBlock(pos, false);
        } else {
            level.scheduleTick(pos, this, CHECK_TICKS);
        }
    }
}
