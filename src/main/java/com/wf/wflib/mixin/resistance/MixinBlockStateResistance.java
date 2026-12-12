package com.wf.wflib.mixin.resistance;

import com.wf.wflib.resistance.FixedResistance;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.extensions.IBlockStateExtension;
import org.spongepowered.asm.mixin.Mixin;

/** Overrides the {@link IBlockStateExtension} default: fixed block => field; mod overrides of hook/getter ignored. */
@Mixin(BlockState.class)
public abstract class MixinBlockStateResistance implements IBlockStateExtension {
    @Override
    public float getExplosionResistance(BlockGetter level, BlockPos pos, Explosion explosion) {
        BlockState self = (BlockState) (Object) this;
        FixedResistance fixed = (FixedResistance) self.getBlock();
        return fixed.wflib$fixed() ? fixed.wflib$resistance() : self.getBlock().getExplosionResistance(self, level, pos, explosion);
    }
}
