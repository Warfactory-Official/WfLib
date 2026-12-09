package com.wf.wflib.ui.api;

import com.mojang.blaze3d.platform.InputConstants;
import com.wf.wflib.ui.api.input.RadialPick;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.function.IntConsumer;

/**
 * Radial menu host: a {@link UiScreen} over the whole GUI, no pause, no dimming. Layout holds one
 * {@link com.wf.wflib.ui.api.widget.Radial} writing {@code pick}. Hold-to-use: releasing {@code hold} (key or mouse
 * button) selects the hovered segment (centre / nothing = cancel); a release inside {@link #TAP_S} keeps it open for a
 * click instead. Left click selects, Esc cancels. Selection closes first, then {@code onSelect(index)}.
 */
public final class RadialScreen extends UiScreen {
    public static final float TAP_S = 0.25F;

    private final RadialPick pick;
    @Nullable
    private final KeyMapping hold;
    private final IntConsumer onSelect;
    private final long opened = System.nanoTime();
    private boolean released;
    private boolean tapped;

    private RadialScreen(UiLayout layout, UiContext context, Component title, RadialPick pick,
                         @Nullable KeyMapping hold, IntConsumer onSelect) {
        super(layout, context, title, new Options(false, false, null, null));
        this.pick = pick;
        this.hold = hold;
        this.onSelect = onSelect;
    }

    /** {@code hold} null => click-only. */
    public static RadialScreen open(UiLayout layout, UiContext context, Component title, RadialPick pick,
                                    @Nullable KeyMapping hold, IntConsumer onSelect) {
        RadialScreen screen = new RadialScreen(layout, context, title, pick, hold, onSelect);
        pick.hovered = -1;
        Minecraft.getInstance().setScreen(screen);
        return screen;
    }

    private boolean held() {
        return (System.nanoTime() - opened) * 1e-9F < TAP_S;
    }

    private void choose() {
        int index = pick.hovered;
        onClose();
        if (index >= 0) {
            onSelect.accept(index);
        }
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
    }

    private void keyUp() {
        if (held()) {
            tapped = true;
        } else {
            released = true;
            choose();
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (hold != null && !released && !tapped && !down(hold.getKey())) {
            keyUp();
        }
    }

    private static boolean down(InputConstants.Key key) {
        long window = Minecraft.getInstance().getWindow().getWindow();
        return key.getType() == InputConstants.Type.MOUSE
                ? GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS
                : InputConstants.isKeyDown(window, key.getValue());
    }

    @Override
    public boolean keyReleased(int key, int scan, int modifiers) {
        if (hold != null && !released && !tapped && hold.matches(key, scan)) {
            keyUp();
            return true;
        }
        return super.keyReleased(key, scan, modifiers);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (hold != null && !released && !tapped && hold.matchesMouse(button)) {
            keyUp();
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            if (pick.hovered < 0) {
                onClose();
            } else {
                choose();
            }
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
