package com.wf.wflib.fire.api;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredHolder;

public final class FireSounds {
    public static final DeferredHolder<SoundEvent, SoundEvent> EXTINGUISHER = holder("fire.extinguisher");
    /** Something large and hot goes out. */
    public static final DeferredHolder<SoundEvent, SoundEvent> QUENCH = holder("fire.quench");
    public static final DeferredHolder<SoundEvent, SoundEvent> MELT = holder("fire.melt");

    private FireSounds() {
    }

    private static DeferredHolder<SoundEvent, SoundEvent> holder(String path) {
        return DeferredHolder.create(Registries.SOUND_EVENT, Ids.of(WFLib.MODID, path));
    }
}
