package com.wf.wflib.armor.api.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.wf.wflib.armor.api.ViewOverlay;
import com.wf.wflib.core.api.WFLib;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import com.wf.wflib.platform.ids.Ids;

/** {@link ViewOverlay#shown} full screen over vanilla's camera overlays (pumpkin, powder snow); first person only. */
public final class ViewOverlayClient {
    private static final ResourceLocation LAYER = Ids.of(WFLib.MODID, "view_overlay");

    private ViewOverlayClient() {
    }

    public static void layers(RegisterGuiLayersEvent e) {
        e.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, LAYER, ViewOverlayClient::render);
    }

    private static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.isSpectator() || !mc.options.getCameraType().isFirstPerson()) {
            return;
        }
        ResourceLocation texture = ViewOverlay.shown(mc.player);
        if (texture == null) {
            return;
        }
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        g.blit(texture, 0, 0, -90, 0, 0, g.guiWidth(), g.guiHeight(), g.guiWidth(), g.guiHeight());
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }
}
