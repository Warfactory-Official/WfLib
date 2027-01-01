package com.wf.wflib.gas.client;

import com.wf.wflib.platform.world.Levels;

import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.core.api.WFLib;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import net.neoforged.bus.api.SubscribeEvent;

public final class GasExplosionSound {
   private static final ResourceLocation GAS_EXPLOSION = Ids.of(WFLib.MODID, "gas.explosion");
   private static final double SAME_PLACE_SQUARED = 16.0;
   private static final long WINDOW_TICKS = 3L;
   private static double lastX;
   private static double lastY;
   private static double lastZ;
   private static long lastTick = Long.MIN_VALUE;

   private GasExplosionSound() {
   }

   @SubscribeEvent
   public static void onPlaySound(PlaySoundEvent event) {
      SoundInstance sound = event.getOriginalSound();
      if (sound != null && Minecraft.getInstance().level != null) {
         long now = Levels.time(Minecraft.getInstance().level);
         if (GAS_EXPLOSION.equals(sound.getLocation())) {
            lastX = sound.getX();
            lastY = sound.getY();
            lastZ = sound.getZ();
            lastTick = now;
         } else {
            if (SoundEvents.GENERIC_EXPLODE.value().getLocation().equals(sound.getLocation()) && now - lastTick <= 3L) {
               double dx = sound.getX() - lastX;
               double dy = sound.getY() - lastY;
               double dz = sound.getZ() - lastZ;
               if (dx * dx + dy * dy + dz * dz <= 16.0) {
                  event.setSound(null);
               }
            }
         }
      }
   }
}
