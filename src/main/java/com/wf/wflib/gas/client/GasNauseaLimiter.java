package com.wf.wflib.gas.client;

import net.neoforged.neoforge.client.event.ClientTickEvent;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.gas.rules.GasProperties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.effect.MobEffects;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;

public final class GasNauseaLimiter {
   private GasNauseaLimiter() {
   }

   @SubscribeEvent
   public static void onClientTick(ClientTickEvent.Post event) {
      {
         LocalPlayer player = Minecraft.getInstance().player;
         if (player != null && player.hasEffect(MobEffects.CONFUSION)) {
            BlockPos eye = BlockPos.containing(player.getEyePosition());
            if (ClientGasGrid.cell(eye.getX(), eye.getY(), eye.getZ()) != 0) {
               float limit = GasProperties.nauseaStrength();
               player.spinningEffectIntensity = Math.min(player.spinningEffectIntensity, limit);
               player.oSpinningEffectIntensity = Math.min(player.oSpinningEffectIntensity, limit);
            }
         }
      }
   }
}
