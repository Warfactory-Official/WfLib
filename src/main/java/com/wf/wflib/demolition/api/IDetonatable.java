package com.wf.wflib.demolition.api;

import com.wf.wflib.core.api.OrderedRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import com.wf.wflib.demolition.DemolitionTags;

/** A block that can be set off by a {@link DetonatorItem}. */
public interface IDetonatable {

    /**
     * Set this block off.
     *
     * @param detonator the player holding the detonator, or {@code null} if fired without one.
     */
    void detonate(ServerLevel level, BlockPos pos, BlockState state, @Nullable Player detonator);

    /** Another mod's explosive blocks, adapted. */
    @FunctionalInterface
    interface Resolver {
        @Nullable
        IDetonatable resolve(BlockState state);
    }

    OrderedRegistry<Resolver> RESOLVERS = OrderedRegistry.create("detonatable resolvers");

    /**
     * A recognised explosive: tagged {@code wflib:explosive} (data-driven membership) and actually able to
     * be detonated in code (implements this interface), or answered by a {@link #RESOLVERS} entry.
     */
    @Nullable
    static IDetonatable of(BlockState state) {
        if (state.is(DemolitionTags.EXPLOSIVE) && state.getBlock() instanceof IDetonatable detonatable) {
            return detonatable;
        }
        for (Resolver resolver : RESOLVERS.values()) {
            IDetonatable resolved = resolver.resolve(state);
            if (resolved != null) {
                return resolved;
            }
        }
        return null;
    }

    static boolean isExplosive(BlockState state) {
        return of(state) != null;
    }

    /**
     * Detonate the block at {@code pos} if it's a recognised explosive (see {@link #of}).
     *
     * @return true if a charge was fired.
     */
    static boolean tryDetonate(ServerLevel level, BlockPos pos, @Nullable Player cause) {
        BlockState state = level.getBlockState(pos);
        IDetonatable detonatable = of(state);
        if (detonatable != null) {
            detonatable.detonate(level, pos, state, cause);
            return true;
        }
        return false;
    }
}
