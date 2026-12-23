package com.wf.wflib.mixin.audio;

import com.wf.wflib.audio.client.SoundPhysicsCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.sonicether.soundphysics.SoundPhysics", remap = false)
public abstract class MixinSoundPhysics {
    @Inject(method = "setEnvironment", at = @At("TAIL"))
    private static void wflib$environmentSet(int sourceID, float sendGain0, float sendGain1, float sendGain2,
                                             float sendGain3, float sendCutoff0, float sendCutoff1, float sendCutoff2,
                                             float sendCutoff3, float directCutoff, float directGain, CallbackInfo ci) {
        SoundPhysicsCompat.environmentSet(sourceID, directGain, directCutoff);
    }
}
