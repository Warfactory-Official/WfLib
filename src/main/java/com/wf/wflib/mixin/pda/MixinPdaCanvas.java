package com.wf.wflib.mixin.pda;

import com.wf.wflib.pda.PdaSystem;
import com.wf.gemrender.ui.Canvas;
import com.wf.wflib.ui.api.theme.PdaFont;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Canvas.class, remap = false)
public abstract class MixinPdaCanvas {
    @Inject(method = "fontVersion", at = @At("RETURN"), cancellable = true)
    private void wflib$fontVersion(CallbackInfoReturnable<Integer> cir) {
        if (!PdaSystem.active()) {
            return;
        }
        cir.setReturnValue(cir.getReturnValueI() * 31 + PdaFont.variant());
    }
}
