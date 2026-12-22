package com.wf.wflib.mixin.world.client;

import com.wf.wflib.world.WorldSystem;
import com.wf.wflib.world.client.CreateWorldPreview;

import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CreateWorldScreen.class)
public abstract class MixinCreateWorldScreen {

    @Shadow
    private void onCreate() {
        throw new AssertionError();
    }

    @Inject(method = "onCreate", at = @At("HEAD"), cancellable = true)
    private void wflib$generateDefaultPack(CallbackInfo ci) {
        if (WorldSystem.active() && CreateWorldPreview.generateBeforeCreate((CreateWorldScreen) (Object) this,
                () -> onCreate())) {
            ci.cancel();
        }
    }
}
