package com.wf.wflib.mixin.resistance;

import com.wf.wflib.resistance.FixedResistance;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(BlockBehaviour.class)
public abstract class MixinBlockBehaviourResistance implements FixedResistance {
    @Shadow
    @Final
    @Mutable
    protected float explosionResistance;

    @Unique
    private boolean wflib$fixed;

    @Override
    public boolean wflib$fixed() {
        return wflib$fixed;
    }

    @Override
    public float wflib$resistance() {
        return explosionResistance;
    }

    @Override
    public void wflib$fix(float resistance) {
        explosionResistance = resistance;
        wflib$fixed = true;
    }
}
