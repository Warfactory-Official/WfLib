package com.wf.wflib.platform.stage;

import com.wf.wflib.platform.threading.MainThreadOnly;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

/** Sound heard at the same level wherever the player stands. */
@MainThreadOnly
public final class StageSound {
    private final SoundInstance instance;

    private StageSound(SoundInstance instance) {
        this.instance = instance;
    }

    public static StageSound start(ResourceLocation id, float volume, float pitch, boolean loop) {
        SoundInstance instance = new SimpleSoundInstance(id, SoundSource.MASTER, Math.min(volume, 1), pitch,
                RandomSource.create(), loop, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true);
        Minecraft.getInstance().getSoundManager().play(instance);
        return new StageSound(instance);
    }

    public void stop() {
        Minecraft.getInstance().getSoundManager().stop(instance);
    }
}
