package com.wf.wflib.gas.client;

import com.wf.wflib.core.api.WFLib;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance.Attenuation;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;

public final class GasFarSounds {
   static final String FAR = ".far";
   static final double FAR_FROM = 0.5;

   private GasFarSounds() {
   }

   static boolean isFar(double distanceSquared, int reach) {
      double from = reach * 0.5;
      return distanceSquared > from * from;
   }

   @SubscribeEvent(priority = EventPriority.LOW)
   public static void onPlaySound(PlaySoundEvent event) {
      SoundInstance sound = event.getSound();
      if (sound != null && WFLib.MODID.equals(sound.getLocation().getNamespace()) && !sound.isRelative()) {
         SoundManager manager = event.getEngine().soundManager;
         ResourceLocation farId = sound.getLocation().withSuffix(".far");
         if (manager.getSoundEvent(farId) != null) {
            WeighedSoundEvents near = sound.resolve(manager);
            Vec3 ear = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            if (near != null && isFar(ear.distanceToSqr(sound.getX(), sound.getY(), sound.getZ()), sound.getSound().getAttenuationDistance())) {
               event.setSound(
                  new SimpleSoundInstance(
                     farId,
                     sound.getSource(),
                     sound.getVolume(),
                     sound.getPitch(),
                     RandomSource.create(),
                     false,
                     0,
                     Attenuation.LINEAR,
                     sound.getX(),
                     sound.getY(),
                     sound.getZ(),
                     false
                  )
               );
            }
         }
      }
   }
}
