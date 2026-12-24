package com.wf.wflib.platform.gui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** Draws nothing, no cursor, takes all input; not left by Escape. */
public abstract class BlankScreen extends Screen {
    protected BlankScreen() {
        super(Component.empty());
    }

    @Override
    protected void init() {
        cursor(GLFW.GLFW_CURSOR_HIDDEN);
    }

    @Override
    public void removed() {
        cursor(GLFW.GLFW_CURSOR_NORMAL);
    }

    private void cursor(int mode) {
        GLFW.glfwSetInputMode(minecraft.getWindow().getWindow(), GLFW.GLFW_CURSOR, mode);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
