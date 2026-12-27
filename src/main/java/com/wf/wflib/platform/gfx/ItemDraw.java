package com.wf.wflib.platform.gfx;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wf.wflib.platform.threading.MainThreadOnly;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

public final class ItemDraw {
    private ItemDraw() {
    }

    /** Item model centred on {@code pose}, as in an item frame. */
    @MainThreadOnly
    public static void fixed(ItemStack stack, PoseStack pose, MultiBufferSource buffers, int light) {
        Minecraft mc = Minecraft.getInstance();
        mc.getItemRenderer().renderStatic(stack, ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY, pose, buffers,
                mc.level, 0);
    }
}
