package com.wf.wflib.mixin.corpse;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.wf.wflib.core.api.WFSystems;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public abstract class MixinLivingEntityDeath {
    /** > {@code DeathView} END: a removed player is sent no entities, own corpse included. Ticks. */
    @Unique
    private static final int WFLIB$WATCHING = 100;

    @Unique
    private boolean wflib$leavesBody() {
        return (Object) this instanceof Player && WFSystems.enabled("corpse");
    }

    @ModifyExpressionValue(method = "tickDeath", at = @At(value = "CONSTANT", args = "intValue=20"))
    private int wflib$stay(int ticks) {
        return wflib$leavesBody() ? Math.max(ticks, WFLIB$WATCHING) : ticks;
    }

    @Inject(method = "makePoofParticles", at = @At("HEAD"), cancellable = true)
    private void wflib$noPuff(CallbackInfo ci) {
        if (wflib$leavesBody()) {
            ci.cancel();
        }
    }
}
