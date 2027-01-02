package com.wf.wflib.probe.client;

import com.wf.gemrender.ui.Canvas;
import com.wf.wflib.core.api.WFNetwork;
import com.wf.wflib.probe.ProbeActionPacket;
import com.wf.wflib.probe.api.ProbeAction;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/** Text for a {@link ProbeAction#input()} row. Enter sends, Esc drops, Tab cycles suggestions. */
final class ProbeTextScreen extends Screen {

    private static final int MAX_SUGGESTIONS = 8;

    private final BlockPos pos;
    private final int entityId;
    private final ProbeAction action;
    private EditBox box;
    /** Prefix Tab completes against; null = none since last edit. */
    private String stem;
    private int cycle;
    private boolean completing;

    ProbeTextScreen(BlockPos pos, int entityId, ProbeAction action) {
        super(action.label());
        this.pos = pos;
        this.entityId = entityId;
        this.action = action;
    }

    @Override
    protected void init() {
        ProbeAction.Input input = action.input();
        box = new EditBox(font, width / 2 - 100, height / 2 - 10, 200, 20, input.prompt());
        box.setMaxLength(input.maxLength());
        box.setResponder(text -> {
            if (!completing) stem = null;
        });
        addRenderableOnly((graphics, mouseX, mouseY, partial) -> drawPlate(graphics));
        addRenderableWidget(box);
        setInitialFocus(box);
    }

    private List<String> matches() {
        String prefix = stem == null ? box.getValue() : stem;
        return action.input().suggestions().stream().filter(s -> s.startsWith(prefix)).toList();
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        switch (key) {
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                String text = box.getValue().strip();
                if (!text.isEmpty()) {
                    ProbeJobOverlay.sent(action);
                    WFNetwork.sendToServer(new ProbeActionPacket(pos, entityId, action.id(), action.arg(), text));
                }
                onClose();
                return true;
            }
            case GLFW.GLFW_KEY_TAB -> {
                if (stem == null) {
                    stem = box.getValue();
                    cycle = 0;
                }
                List<String> matches = matches();
                if (!matches.isEmpty()) {
                    completing = true;
                    box.setValue(matches.get(cycle++ % matches.size()));
                    completing = false;
                }
                return true;
            }
            default -> {
                return super.keyPressed(key, scan, mods);
            }
        }
    }

    private void drawPlate(GuiGraphics graphics) {
        ProbeTheme theme = ProbeTheme.current();
        if (!theme.plates()) {
            return;
        }
        int shown = Math.min(matches().size(), MAX_SUGGESTIONS);
        int bottom = height / 2 + 18 + (shown == 0 ? 0 : shown * 10 + 4);
        Canvas canvas = Canvas.shared().begin(graphics);
        try {
            theme.box(canvas, width / 2 - 108, height / 2 - 31, width / 2 + 108, bottom, 18);
        } finally {
            canvas.end();
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        super.render(graphics, mouseX, mouseY, partial);
        ProbeTheme theme = ProbeTheme.current();
        graphics.drawCenteredString(font, action.input().prompt(), width / 2, height / 2 - 24, theme.prompt());
        List<String> matches = matches();
        int y = height / 2 + 16;
        for (int i = 0; i < Math.min(matches.size(), MAX_SUGGESTIONS); i++, y += 10) {
            graphics.drawString(font, matches.get(i), width / 2 - 100, y, theme.suggestion());
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
