package com.wf.wflib.gas.client;


import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;

import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.core.api.WFLib;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;

public final class GasSuffocationOverlay {
   private static final ResourceLocation VIGNETTE = Ids.withDefaultNamespace("textures/misc/vignette.png");
   private static final int LINGER_TICKS = 200;
   private static final float DARKENING_START_AIR = 0.7F;
   private static final float BLACKOUT_FROM = 0.5F;
   private static int gasTicks;

   private GasSuffocationOverlay() {
   }

   private static boolean active(LocalPlayer player) {
      return gasTicks > 0 && player.getAirSupply() < player.getMaxAirSupply() && !player.isEyeInFluid(FluidTags.WATER);
   }

   private static float deficit(LocalPlayer player) {
      float air = (float)Math.max(0, player.getAirSupply()) / player.getMaxAirSupply();
      return Math.min(1.0F, Math.max(0.0F, 1.0F - air));
   }

   public static final class Events {
      private Events() {
      }

      @SubscribeEvent
      public static void onClientTick(ClientTickEvent.Post event) {
         LocalPlayer player = Minecraft.getInstance().player;
         if (player != null) {
            BlockPos eye = BlockPos.containing(player.getEyePosition());
            if (ClientGasGrid.cell(eye.getX(), eye.getY(), eye.getZ()) != 0) {
               GasSuffocationOverlay.gasTicks = 200;
            } else if (GasSuffocationOverlay.gasTicks > 0) {
               GasSuffocationOverlay.gasTicks--;
            }
         }
      }

      @SubscribeEvent
      public static void onOverlay(RenderGuiLayerEvent.Pre event) {
         LocalPlayer player = Minecraft.getInstance().player;
         if (player != null && event.getName().equals(VanillaGuiLayers.AIR_LEVEL) && GasSuffocationOverlay.active(player)) {
            event.setCanceled(true);
         }
      }
   }

   public static final class Registration {
      private Registration() {
      }

      public static void onRegister(RegisterGuiLayersEvent event) {
         event.registerAboveAll(Ids.of(WFLib.MODID, "gas_suffocation"), (graphics, delta) -> {
            int width = graphics.guiWidth();
            int height = graphics.guiHeight();
            LocalPlayer player = Minecraft.getInstance().player;
            if (player != null && GasSuffocationOverlay.active(player)) {
               float deficit = Math.max(0.0F, (GasSuffocationOverlay.deficit(player) - 0.3F) / 0.7F);
               if (!(deficit <= 0.0F)) {
                  RenderSystem.disableDepthTest();
                  RenderSystem.depthMask(false);
                  RenderSystem.enableBlend();
                  RenderSystem.blendFunc(SourceFactor.ZERO, DestFactor.ONE_MINUS_SRC_COLOR);
                  graphics.setColor(deficit, deficit, deficit, 1.0F);
                  graphics.blit(GasSuffocationOverlay.VIGNETTE, 0, 0, -90, 0.0F, 0.0F, width, height, width, height);
                  graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
                  RenderSystem.defaultBlendFunc();
                  if (deficit > 0.5F) {
                     float black = Math.min(1.0F, (deficit - 0.5F) / 0.5F);
                     graphics.fill(0, 0, width, height, Math.round(black * 255.0F) << 24);
                  }

                  RenderSystem.depthMask(true);
                  RenderSystem.enableDepthTest();
               }
            }
         });
      }
   }
}
