package com.wf.wflib.orbital.spacemap.client;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.orbital.api.client.SurveyCache;
import com.wf.wflib.orbital.spacemap.SpaceMapRequestPacket;
import com.wf.wflib.orbital.spacemap.SpaceMapUpdatePacket;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.ui.api.Ui;
import com.wf.wflib.ui.api.UiContext;
import com.wf.wflib.ui.api.UiLayout;
import com.wf.wflib.ui.api.UiScreen;
import com.wf.wflib.ui.api.input.UiKeyboard;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

public final class SpaceMapScreen extends UiScreen {
    private static final int MIN_WIDTH = 480;
    private static final int MIN_HEIGHT = 270;

    private final SpaceMapModel model;
    private final MapPane map;
    private final ConsolePane console;

    private SpaceMapScreen(UiLayout layout, SpaceMapModel model, MapPane map, ConsolePane console, Options options) {
        super(layout, UiContext.EMPTY, Component.translatable("wflib.spacemap.title.pda"), options);
        this.model = model;
        this.map = map;
        this.console = console;
    }

    private static SpaceMapScreen create() {
        SpaceMapModel model = new SpaceMapModel();
        MapPane map = new MapPane(model);
        ConsolePane console = new ConsolePane(model);
        SpaceMapView view = new SpaceMapView(model, map, new ListPane(model), new DetailPane(model),
                new OrderPane(model, console::prefill), console);
        UiLayout layout = Ui.layout(Ids.of(WFLib.MODID, "space_map"), view).absolute();
        return new SpaceMapScreen(layout, model, map, console, new Options(false, false, null, () -> {
            map.close();
            if (Minecraft.getInstance().getConnection() != null) {
                PacketDistributor.sendToServer(new SpaceMapRequestPacket(false));
            }
        }));
    }

    public static void accept(SpaceMapUpdatePacket update) {
        Minecraft mc = Minecraft.getInstance();
        SpaceMapScreen screen = mc.screen instanceof SpaceMapScreen open ? open : null;
        if (update.closed()) {
            if (screen != null) {
                mc.setScreen(null);
            }
            return;
        }
        if (update.opened()) {
            SurveyCache.clear();
            SurveyCache.bind(update.netId());
            // Replacing an open map would unsubscribe the new one.
            if (screen != null) {
                return;
            }
            screen = create();
            mc.setScreen(screen);
        }
        if (screen != null) {
            screen.model.apply(update, ConsolePane.stamp());
        }
    }

    @Override
    protected float unit() {
        Window window = Minecraft.getInstance().getWindow();
        int scale = (int) window.getGuiScale();
        int fits = Math.max(1, Math.min(window.getWidth() / MIN_WIDTH, window.getHeight() / MIN_HEIGHT));
        return (float) Math.min(scale, fits) / scale;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        float unit = unit();
        map.unit(unit);
        map.pointer(mouseX / unit, mouseY / unit);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (UiKeyboard.focused() == null && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) {
            console.input.focus();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }
}
