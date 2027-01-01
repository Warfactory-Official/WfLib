package com.wf.wflib.platform.gui;

import net.minecraft.client.gui.GuiGraphics;

/** Something that draws itself into a screen. */
@FunctionalInterface
public interface GuiPainter {
    void paint(GuiGraphics graphics);
}
