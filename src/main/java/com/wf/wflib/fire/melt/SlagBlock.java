package com.wf.wflib.fire.melt;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Set metal, 1..8 layers. */
public final class SlagBlock extends Block {
    private static final MapCodec<SlagBlock> CODEC = simpleCodec(SlagBlock::new);
    public static final IntegerProperty LAYERS = BlockStateProperties.LAYERS;
    static final VoxelShape[] SHAPES = new VoxelShape[9];

    static {
        for (int i = 0; i <= 8; i++) {
            SHAPES[i] = Block.box(0, 0, 0, 16, 2 * i, 16);
        }
    }

    public SlagBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(LAYERS, 8));
    }

    @Override
    protected MapCodec<SlagBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LAYERS);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(LAYERS)];
    }

    @Override
    protected boolean useShapeForLightOcclusion(BlockState state) {
        return true;
    }
}
