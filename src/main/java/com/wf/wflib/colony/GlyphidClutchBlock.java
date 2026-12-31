package com.wf.wflib.colony;

import com.wf.wflib.colony.api.GlyphidEggs;
import com.wf.wflib.platform.world.Levels;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Use => one egg; break => all of them smashed. A living colony lays ordinary eggs again, never a royal one. */
public class GlyphidClutchBlock extends Block implements EntityBlock {
    public static final int FULL = 3;
    public static final IntegerProperty EGGS = IntegerProperty.create("eggs", 0, FULL);
    /** One large egg. */
    public static final BooleanProperty ROYAL = BooleanProperty.create("royal");
    private static final VoxelShape SHAPE = box(1, 0, 1, 15, 12, 15);
    /** About a quarter of an hour per egg at the vanilla random tick speed. */
    private static final int LAY_CHANCE = 13;

    public GlyphidClutchBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(EGGS, FULL).setValue(ROYAL, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(EGGS, ROYAL);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new GlyphidClutchBlockEntity(pos, state);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (state.getValue(EGGS) == 0) {
            return InteractionResult.PASS;
        }
        if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof GlyphidClutchBlockEntity clutch) {
            boolean royal = state.getValue(ROYAL);
            level.setBlock(pos, state.setValue(EGGS, state.getValue(EGGS) - 1), UPDATE_ALL);
            player.getInventory().placeItemBackInInventory(GlyphidEggs.warm(clutch.caste(), royal, Levels.time(level)));
            GlyphidClutches.robbed(server, pos, player, 1, royal);
        }
        return level.isClientSide ? InteractionResult.SUCCESS : InteractionResult.CONSUME;
    }

    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player, boolean willHarvest,
                                       net.minecraft.world.level.material.FluidState fluid) {
        if (level instanceof ServerLevel server && state.getValue(EGGS) > 0) {
            GlyphidClutches.robbed(server, pos, player, state.getValue(EGGS), state.getValue(ROYAL));
        }
        return super.onDestroyedByPlayer(state, level, pos, player, willHarvest, fluid);
    }

    @Override
    protected boolean isRandomlyTicking(BlockState state) {
        return !state.getValue(ROYAL) && state.getValue(EGGS) < FULL;
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (random.nextInt(LAY_CHANCE) == 0 && GlyphidClutches.alive(level, pos)) {
            level.setBlock(pos, state.setValue(EGGS, state.getValue(EGGS) + 1), UPDATE_CLIENTS);
        }
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction side, BlockState neighbour, LevelAccessor level, BlockPos pos,
                                     BlockPos neighbourPos) {
        return side == Direction.DOWN && !canSurvive(state, level, pos) ? Blocks.AIR.defaultBlockState() : state;
    }
}
