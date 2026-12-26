package com.wf.wflib.fire.melt;

import com.mojang.serialization.MapCodec;
import com.wf.wflib.fire.api.FireSounds;
import com.wf.wflib.fire.FireSystem;
import com.wf.wflib.fire.api.FireType;
import com.wf.wflib.fire.api.WFFire;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Molten metal, finite: layers conserved while it drops, merges and levels out; at rest {@link #HEAT} runs down and
 * it sets as {@link SlagBlock}. Water sets it at once.
 */
public final class MoltenMetalBlock extends Block {
    private static final MapCodec<MoltenMetalBlock> CODEC = simpleCodec(MoltenMetalBlock::new);
    public static final int FULL = 8;
    public static final int HOTTEST = 3;
    public static final IntegerProperty LAYERS = BlockStateProperties.LAYERS;
    public static final IntegerProperty HEAT = IntegerProperty.create("heat", 0, HOTTEST);
    private static final int FLOW_TICKS = 6, COOL_ODDS = 8;

    public MoltenMetalBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(LAYERS, FULL).setValue(HEAT, HOTTEST));
    }

    public static int light(BlockState state) {
        return 6 + 3 * state.getValue(HEAT);
    }

    /** Fresh melt of {@code layers}, clamped to 1..{@link #FULL}. */
    public static BlockState of(int layers) {
        return state(Math.clamp(layers, 1, FULL), HOTTEST);
    }

    private static BlockState state(int layers, int heat) {
        return FireSystem.MOLTEN_METAL.get().defaultBlockState().setValue(LAYERS, layers).setValue(HEAT, heat);
    }

    @Override
    protected MapCodec<MoltenMetalBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LAYERS, HEAT);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SlagBlock.SHAPES[state.getValue(LAYERS)];
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        level.scheduleTick(pos, this, FLOW_TICKS);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (wet(level, pos)) {
            level.setBlock(pos, slag(state), UPDATE_ALL);
            level.playSound(null, pos, FireSounds.QUENCH.get(), SoundSource.BLOCKS, 0.8f, 1.1f);
            level.sendParticles(ParticleTypes.CLOUD, pos.getX() + 0.5, pos.getY() + 0.8, pos.getZ() + 0.5, 6, 0.3, 0.1, 0.3, 0.02);
            return;
        }
        if (fall(state, level, pos) || spread(state, level, pos, random)) {
            return;
        }
        level.scheduleTick(pos, this, FLOW_TICKS);
        if (random.nextInt(COOL_ODDS) != 0) {
            return;
        }
        if (level.getGameRules().getBoolean(GameRules.RULE_DOFIRETICK)) {
            ignite(level, pos.relative(Direction.getRandom(random)));
        }
        int heat = state.getValue(HEAT);
        level.setBlock(pos, heat == 0 ? slag(state) : state.setValue(HEAT, heat - 1), UPDATE_ALL);
    }

    private boolean fall(BlockState state, ServerLevel level, BlockPos pos) {
        BlockPos below = pos.below();
        if (level.isOutsideBuildHeight(below)) {
            return false;
        }
        int mine = state.getValue(LAYERS), heat = state.getValue(HEAT);
        int there = layers(level.getBlockState(below));
        if (there < 0 || there == FULL) {
            return false;
        }
        int moved = Math.min(mine, FULL - there);
        level.setBlock(below, state(there + moved, heat), UPDATE_ALL);
        shrink(state, level, pos, moved);
        return true;
    }

    /** One layer to the lowest side at least 2 layers below this one, an open drop first. */
    private boolean spread(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        int mine = state.getValue(LAYERS);
        BlockPos to = null;
        int lowest = mine - 1;
        for (Direction side : Direction.Plane.HORIZONTAL.shuffledCopy(random)) {
            BlockPos next = pos.relative(side);
            int there = level.isLoaded(next) ? layers(level.getBlockState(next)) : -1;
            if (there == 0 && mine > 1 && layers(level.getBlockState(next.below())) >= 0
                    && layers(level.getBlockState(next.below())) < FULL) {
                there = -FULL;
            } else if (there < 0) {
                continue;
            }
            if (there < lowest) {
                lowest = there;
                to = next;
            }
        }
        if (to == null) {
            return false;
        }
        level.setBlock(to, state(Math.max(lowest, 0) + 1, state.getValue(HEAT)), UPDATE_ALL);
        shrink(state, level, pos, 1);
        return true;
    }

    /** Layers a melt can top up there; 0 = free, -1 = blocked. */
    private static int layers(BlockState state) {
        if (state.getBlock() instanceof MoltenMetalBlock || state.getBlock() instanceof SlagBlock) {
            return state.getValue(LAYERS);
        }
        return state.isAir() || state.canBeReplaced() && state.getFluidState().isEmpty() ? 0 : -1;
    }

    private void shrink(BlockState state, ServerLevel level, BlockPos pos, int by) {
        int left = state.getValue(LAYERS) - by;
        if (left == 0) {
            level.removeBlock(pos, false);
        } else {
            level.setBlock(pos, state.setValue(LAYERS, left), UPDATE_ALL);
            level.scheduleTick(pos, this, FLOW_TICKS);
        }
    }

    private static BlockState slag(BlockState state) {
        return FireSystem.SLAG.get().defaultBlockState().setValue(LAYERS, state.getValue(LAYERS));
    }

    private static boolean wet(ServerLevel level, BlockPos pos) {
        for (Direction side : Direction.values()) {
            if (level.getFluidState(pos.relative(side)).is(FluidTags.WATER)) {
                return true;
            }
        }
        return false;
    }

    private static void ignite(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos) || !level.getBlockState(pos).isAir()) {
            return;
        }
        for (Direction side : Direction.values()) {
            BlockPos fuel = pos.relative(side);
            if (level.getBlockState(fuel).isFlammable(level, fuel, side.getOpposite())) {
                level.setBlock(pos, BaseFireBlock.getState(level, pos), UPDATE_ALL);
                return;
            }
        }
    }

    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (level.isClientSide || !entity.getBoundingBox().intersects(getShape(state, level, pos, CollisionContext.empty()).bounds().move(pos))) {
            return;
        }
        if (entity instanceof LivingEntity living) {
            living.hurt(level.damageSources().lava(), 4.0f);
            WFFire.ignite(living, FireType.NORMAL, FireType.NORMAL.burnTicks);
        } else {
            entity.igniteForSeconds(4);
        }
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        double top = pos.getY() + state.getValue(LAYERS) / 8.0;
        if (state.getValue(HEAT) > 0 && random.nextInt(6) == 0) {
            level.addParticle(ParticleTypes.LAVA, pos.getX() + random.nextDouble(), top, pos.getZ() + random.nextDouble(), 0, 0, 0);
        }
        if (random.nextInt(4) == 0) {
            level.addParticle(ParticleTypes.SMOKE, pos.getX() + random.nextDouble(), top, pos.getZ() + random.nextDouble(), 0, 0.03, 0);
        }
    }
}
