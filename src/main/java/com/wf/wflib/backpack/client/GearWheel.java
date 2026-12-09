package com.wf.wflib.backpack.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.wf.wflib.backpack.BackpackPackets;
import com.wf.wflib.backpack.api.WornGear;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.List;

/** Held {@link BackpackClient#WEAR}: worn gear around the centre; release / click over one => taken off. */
final class GearWheel extends Screen {
    private static final int RADIUS = 48;
    private static final int CELL = 40;
    private static final int DEAD = 14;
    private static final int CELL_BG = 0xB0202124;
    private static final int CELL_HOT = 0xE0586A38;

    private final List<WornGear> worn;

    private GearWheel(List<WornGear> worn) {
        super(Component.translatable("wflib.gear.wheel"));
        this.worn = worn;
    }

    /** Gear worn as its own item (built-in gear is not removable). */
    static List<WornGear> removable() {
        var p = Minecraft.getInstance().player;
        return p == null ? List.of() : Arrays.stream(WornGear.values()).filter(g -> !g.worn(p).isEmpty()).toList();
    }

    static void open() {
        List<WornGear> w = removable();
        if (!w.isEmpty()) {
            Minecraft.getInstance().setScreen(new GearWheel(w));
        }
    }

    private float angle(int i) {
        return Mth.TWO_PI * i / worn.size() - Mth.HALF_PI;
    }

    /** Segment under the mouse direction; -1 inside the dead zone. */
    private int hot(double mx, double my) {
        double dx = mx - width / 2.0;
        double dy = my - height / 2.0;
        if (dx * dx + dy * dy < DEAD * DEAD) {
            return -1;
        }
        double a = Math.atan2(dy, dx) + Mth.HALF_PI;
        return Math.floorMod((int) Math.round(a / (Mth.TWO_PI / worn.size())), worn.size());
    }

    @Override
    public void renderBackground(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public void render(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        var p = Minecraft.getInstance().player;
        int cx = width / 2;
        int cy = height / 2;
        int hot = hot(mouseX, mouseY);
        g.drawCenteredString(font, title, cx, cy - 4, 0xFFE6E8EB);
        for (int i = 0; i < worn.size(); i++) {
            int x = cx + Math.round(Mth.cos(angle(i)) * RADIUS) - CELL / 2;
            int y = cy + Math.round(Mth.sin(angle(i)) * RADIUS) - CELL / 2;
            g.fill(x, y, x + CELL, y + CELL, i == hot ? CELL_HOT : CELL_BG);
            ItemStack stack = worn.get(i).worn(p);
            g.renderItem(stack, x + (CELL - 16) / 2, y + 6);
            g.drawCenteredString(font, Component.translatable("wflib.gear." + worn.get(i).key), x + CELL / 2,
                    y + CELL - 12, 0xFFE6E8EB);
        }
    }

    private boolean pick(double mx, double my) {
        int hot = hot(mx, my);
        if (hot >= 0) {
            PacketDistributor.sendToServer(new BackpackPackets.Action(BackpackPackets.Action.Kind.REMOVE, worn.get(hot)));
        }
        onClose();
        return true;
    }

    private double mx() {
        return minecraft.mouseHandler.xpos() * width / minecraft.getWindow().getScreenWidth();
    }

    private double my() {
        return minecraft.mouseHandler.ypos() * height / minecraft.getWindow().getScreenHeight();
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        return BackpackClient.WEAR.matches(keyCode, scanCode) ? pick(mx(), my()) : super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return BackpackClient.WEAR.matchesMouse(button) || button == InputConstants.MOUSE_BUTTON_LEFT
                ? pick(mouseX, mouseY) : super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
