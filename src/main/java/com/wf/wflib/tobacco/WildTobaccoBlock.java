package com.wf.wflib.tobacco;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Two-block wild plant; burns like a large fern. */
public final class WildTobaccoBlock extends DoublePlantBlock {
    public static final MapCodec<WildTobaccoBlock> CODEC = simpleCodec(WildTobaccoBlock::new);

    public WildTobaccoBlock(Properties properties) {
        super(properties);
    }

    @Override
    public MapCodec<WildTobaccoBlock> codec() {
        return CODEC;
    }

    @Override
    public int getFlammability(BlockState state, BlockGetter level, BlockPos pos, Direction face) {
        return 100;
    }

    @Override
    public int getFireSpreadSpeed(BlockState state, BlockGetter level, BlockPos pos, Direction face) {
        return 60;
    }
}
