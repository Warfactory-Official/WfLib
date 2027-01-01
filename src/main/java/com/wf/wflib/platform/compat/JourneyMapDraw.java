package com.wf.wflib.platform.compat;

import com.mojang.blaze3d.vertex.VertexConsumer;

import journeymap.client.render.draw.DrawUtil;

import net.minecraft.client.gui.GuiGraphics;

/** JourneyMap loaded only. */
public final class JourneyMapDraw {

    private JourneyMapDraw() {}

    /** @param graphics the frame's GuiGraphics */
    public static void quad(Object graphics, VertexConsumer buffer, float alpha, double left, double top, double width,
            double height, double u0, double v0, double u1, double v1) {
        DrawUtil.drawQuad((GuiGraphics) graphics, buffer, 0xFFFFFF, alpha, left, top, width, height, u0, v0, u1, v1,
                0.0, false);
    }
}
