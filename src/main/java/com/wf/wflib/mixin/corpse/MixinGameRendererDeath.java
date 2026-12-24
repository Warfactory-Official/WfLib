package com.wf.wflib.mixin.corpse;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.wf.wflib.corpse.client.DeathView;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** {@link DeathView} replaces the death tilt and zoom. */
@Mixin(GameRenderer.class)
public abstract class MixinGameRendererDeath {
    @WrapOperation(method = {"getFov", "bobHurt"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;isDeadOrDying()Z"))
    private boolean wflib$ownFall(LivingEntity entity, Operation<Boolean> original) {
        return original.call(entity) && !DeathView.active();
    }
}
