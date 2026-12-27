package com.wf.wflib.mixin.flag;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wf.wflib.flag.client.WarforgePoleCloth;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.flansmod.warforge.client.PoleFlagRenderer", remap = false)
public class MixinPoleFlagRenderer {
    @Inject(method = "renderFlag", at = @At("HEAD"), cancellable = true)
    private static void wflib$cloth(PoseStack pose, MultiBufferSource buffers, Level level, int light, int overlay, String flag,
                                    float bannerTop, float partialTicks, CallbackInfo ci) {
        if (WarforgePoleCloth.draw(pose.last().pose(), level.getGameTime(), partialTicks, light, overlay, flag, bannerTop)) {
            ci.cancel();
        }
    }
}
