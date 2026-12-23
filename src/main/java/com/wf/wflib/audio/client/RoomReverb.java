package com.wf.wflib.audio.client;

import org.lwjgl.openal.AL11;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.EXTEfx;

/**
 * One EFX reverb slot shaped by {@link Surroundings}, fed by wflib world sounds; idle while
 * {@link SoundPhysicsCompat#active}. Send 0.
 */
public final class RoomReverb {
    private static int slot, effect, sendFilter, sends;
    private static Surroundings.Sample shaped;

    private RoomReverb() {
    }

    /** Fresh context. */
    public static void create() {
        slot = EXTEfx.alGenAuxiliaryEffectSlots();
        effect = EXTEfx.alGenEffects();
        sendFilter = EXTEfx.alGenFilters();
        EXTEfx.alEffecti(effect, EXTEfx.AL_EFFECT_TYPE, EXTEfx.AL_EFFECT_REVERB);
        EXTEfx.alFilteri(sendFilter, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
        sends = ALC10.alcGetInteger(ALC10.alcGetContextsDevice(ALC10.alcGetCurrentContext()),
                EXTEfx.ALC_MAX_AUXILIARY_SENDS);
        shaped = null;
    }

    /** Client thread. */
    public static void shape(Surroundings.Sample here) {
        if (here.equals(shaped)) {
            return;
        }
        shaped = here;
        float size = here.size();
        EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_DECAY_TIME, Math.clamp(0.5F + 0.13F * size, 0.5F, 4));
        EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_DECAY_HFRATIO, 0.55F);
        EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_GAIN, 0.32F);
        EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_GAINHF, 0.6F);
        EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_REFLECTIONS_GAIN, 0.6F);
        EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_REFLECTIONS_DELAY, Math.clamp(size / 343, 0.004F, 0.12F));
        EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_LATE_REVERB_GAIN, 1.6F);
        EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_LATE_REVERB_DELAY, Math.clamp(size / 343, 0.005F, 0.08F));
        EXTEfx.alAuxiliaryEffectSloti(slot, EXTEfx.AL_EFFECTSLOT_EFFECT, effect);
    }

    /** Sound thread. {@code low} / {@code high}: the source's own low-pass. */
    public static void feed(int source, float low, float high) {
        EXTEfx.alFilterf(sendFilter, EXTEfx.AL_LOWPASS_GAIN, low * Surroundings.current().enclosed());
        EXTEfx.alFilterf(sendFilter, EXTEfx.AL_LOWPASS_GAINHF, high);
        AL11.alSource3i(source, EXTEfx.AL_AUXILIARY_SEND_FILTER, slot, 0, sendFilter);
    }

    /** Sound thread: no reverb from anyone. */
    public static void cut(int source) {
        for (int i = 0; i < sends; i++) {
            AL11.alSource3i(source, EXTEfx.AL_AUXILIARY_SEND_FILTER, EXTEfx.AL_EFFECTSLOT_NULL, i,
                    EXTEfx.AL_FILTER_NULL);
        }
    }
}
