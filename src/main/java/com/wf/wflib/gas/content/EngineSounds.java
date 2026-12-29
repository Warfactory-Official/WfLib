package com.wf.wflib.gas.content;

import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.core.api.WFLib;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.DeferredHolder;

public final class EngineSounds {
   public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, WFLib.MODID);
   public static final DeferredHolder<SoundEvent, SoundEvent> LEAK_BREEZE = fixed("gas.leak.breeze", 32.0F);
   public static final DeferredHolder<SoundEvent, SoundEvent> LEAK_WIND = fixed("gas.leak.wind", 40.0F);
   public static final DeferredHolder<SoundEvent, SoundEvent> LEAK_HISS = fixed("gas.leak.hiss", 40.0F);
   public static final DeferredHolder<SoundEvent, SoundEvent> LEAK_DECOMPRESSION = fixed("gas.leak.decompression", 64.0F);
   public static final DeferredHolder<SoundEvent, SoundEvent> EXPLOSION = SOUNDS.register(
      "gas.explosion", () -> SoundEvent.createFixedRangeEvent(Ids.of(WFLib.MODID, "gas.explosion"), 96.0F)
   );

   private static DeferredHolder<SoundEvent, SoundEvent> fixed(String name, float range) {
      return SOUNDS.register(name, () -> SoundEvent.createFixedRangeEvent(Ids.of(WFLib.MODID, name), range));
   }

   private EngineSounds() {
   }
}
