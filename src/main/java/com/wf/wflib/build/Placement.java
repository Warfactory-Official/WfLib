package com.wf.wflib.build;

import com.wf.wflib.build.api.BlockSettings;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.FrontAndTop;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.AbstractCauldronBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BellAttachType;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.ComparatorMode;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.block.state.properties.RedstoneSide;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.level.block.state.properties.WallSide;

import java.util.Arrays;
import java.util.Set;
import java.util.function.UnaryOperator;

/** What a block state means for the order work gets done in, and whether it needs an order at all. */
public final class Placement {

    public static final int TIERS = 2;
    public static final int TIER_STRUCTURAL = 0;
    public static final int TIER_ATTACHMENT = 1;

    /** How a block stands and joins its neighbours; everything else about a state is something done to it later. */
    private static final Set<Class<?>> SHAPE_TYPES = Set.of(Direction.class, Direction.Axis.class, FrontAndTop.class,
            Half.class, DoubleBlockHalf.class, BedPart.class, SlabType.class, StairsShape.class, ChestType.class,
            AttachFace.class, BellAttachType.class, DoorHingeSide.class, WallSide.class, RedstoneSide.class,
            RailShape.class, ComparatorMode.class);
    private static final Set<Property<?>> SHAPE = Set.of(BlockStateProperties.NORTH, BlockStateProperties.EAST,
            BlockStateProperties.SOUTH, BlockStateProperties.WEST, BlockStateProperties.UP, BlockStateProperties.DOWN,
            BlockStateProperties.OPEN, BlockStateProperties.IN_WALL, BlockStateProperties.HANGING,
            BlockStateProperties.INVERTED, BlockStateProperties.ROTATION_16, BlockStateProperties.DELAY,
            BlockStateProperties.NOTE);
    private static final Set<IntegerProperty> COUNTS = Set.of(BlockStateProperties.CANDLES, BlockStateProperties.PICKLES,
            BlockStateProperties.EGGS, BlockStateProperties.LAYERS, BlockStateProperties.FLOWER_AMOUNT);

    private Placement() {
    }

    /** What its item can place: no water, charge, honey, crop growth or lava that nobody paid for. */
    public static BlockState plain(BlockState state) {
        Block block = state.getBlock() instanceof AbstractCauldronBlock ? Blocks.CAULDRON : state.getBlock();
        BlockState out = block.defaultBlockState();
        for (Property<?> property : state.getProperties()) {
            if (out.hasProperty(property) && (SHAPE.contains(property) || COUNTS.contains(property)
                    || SHAPE_TYPES.contains(property.getValueClass()))) {
                out = copy(state, out, property);
            }
        }
        for (UnaryOperator<BlockState> correction : BlockSettings.CORRECTIONS) {
            out = correction.apply(out);
        }
        return out.trySetValue(BlockStateProperties.PERSISTENT, true);
    }

    private static <T extends Comparable<T>> BlockState copy(BlockState from, BlockState to, Property<T> property) {
        return to.setValue(property, from.getValue(property));
    }

    /** Items it takes. */
    public static int cost(BlockState state) {
        for (IntegerProperty count : COUNTS) {
            if (state.hasProperty(count)) {
                return state.getValue(count);
            }
        }
        if (state.getBlock() instanceof MultifaceBlock) {
            return Math.max(1, (int) Arrays.stream(Direction.values()).filter(face -> MultifaceBlock.hasFace(state, face)).count());
        }
        return state.hasProperty(BlockStateProperties.SLAB_TYPE)
                && state.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.DOUBLE ? 2 : 1;
    }

    /** True: building something else already creates this cell; left out of the plan entirely. */
    public static boolean derived(BlockState state) {
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) {
            return true;
        }
        if (state.hasProperty(BlockStateProperties.BED_PART)
                && state.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD) {
            return true;
        }
        return state.is(Blocks.PISTON_HEAD) || state.is(Blocks.MOVING_PISTON);
    }

    /** Heuristic: no collision shape => attachment (torches, signs, ...), else structural. */
    public static int tier(BlockState state) {
        try {
            return state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty()
                    ? TIER_ATTACHMENT : TIER_STRUCTURAL;
        } catch (RuntimeException ignored) {
            return TIER_STRUCTURAL;
        }
    }

    /** Layers ascend; within a layer, structure before what hangs off it. */
    public static int buildSequence(int y, BlockState state) {
        return y * TIERS + tier(state);
    }

    /** Mirror of {@link #buildSequence}: descending from {@code topY}, attachments before structure. */
    public static int salvageSequence(int y, int topY, BlockState state) {
        return (topY - y) * TIERS + (tier(state) == TIER_ATTACHMENT ? TIER_STRUCTURAL : TIER_ATTACHMENT);
    }
}
