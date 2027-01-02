package com.wf.wflib.mixin.tutorial;

import com.wf.wflib.platform.internal.StagePass;
import dev.engine_room.flywheel.impl.visualization.VisualizationManagerImpl;
import net.minecraft.world.level.LevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** {@code RenderContext.level()} is a {@code ClientLevel} => frame uniforms would take the main level's render origin. */
@Mixin(value = VisualizationManagerImpl.class, remap = false)
public abstract class MixinStageVisuals {
    @Inject(method = "getOrThrow", at = @At("HEAD"), cancellable = true)
    private static void wflib$stage(LevelAccessor level, CallbackInfoReturnable<VisualizationManagerImpl> cir) {
        if (StagePass.visuals() instanceof VisualizationManagerImpl stage) {
            cir.setReturnValue(stage);
        }
    }
}
