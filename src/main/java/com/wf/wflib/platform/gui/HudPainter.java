package com.wf.wflib.platform.gui;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

import java.util.List;

/** Something drawn on the HUD outside vanilla's layers. */
@FunctionalInterface
public interface HudPainter {
    /** Vanilla's chat layer, for a hidden HUD. */
    HudPainter CHAT = (graphics, time) -> {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.gui.getChat().isChatFocused()) {
            mc.gui.getChat().render(graphics, mc.gui.getGuiTicks(), 0, 0, false);
        }
    };

    void render(GuiGraphics graphics, DeltaTracker time);

    static void paint(RenderGuiEvent.Pre e, List<HudPainter> painters) {
        painters.forEach(p -> p.render(e.getGuiGraphics(), e.getPartialTick()));
    }

    /** Black of {@code alpha} over a drawn screen. */
    static void darken(ScreenEvent.Render.Post e, float alpha) {
        e.getGuiGraphics().fill(0, 0, e.getScreen().width, e.getScreen().height, (int) (255 * alpha) << 24);
    }
}
