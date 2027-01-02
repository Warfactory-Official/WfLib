package com.wf.wflib.tutorial.client;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.tutorial.api.Tutorials;
import com.wf.wflib.ui.api.EmbeddedScreen;
import com.wf.wflib.ui.api.Ui;
import com.wf.wflib.ui.api.UiContext;
import com.wf.wflib.ui.api.UiEval;
import com.wf.wflib.ui.api.UiLayout;
import com.wf.wflib.ui.api.UiScreen;
import com.wf.wflib.ui.api.Widget;
import com.wf.wflib.ui.api.WidgetDef;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** A tutorial over the whole window; the PDA stays raised behind it ({@link EmbeddedScreen.Standalone}). */
final class TutorialScreen extends UiScreen implements EmbeddedScreen.Standalone {
    private static final long LIST_NANOS = 2_500_000_000L;
    private static UiLayout layout;
    private static TutorialSession shown;

    private TutorialScreen(TutorialSession session) {
        super(sharedLayout(), UiContext.EMPTY, Component.literal(session.playback.script().title()),
                new Options(false, false, null, null));
    }

    static void toggle(TutorialSession session) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof TutorialScreen) {
            mc.setScreen(null);
        } else {
            shown = session;
            mc.setScreen(new TutorialScreen(session));
        }
    }

    private static UiLayout sharedLayout() {
        if (layout == null) {
            WidgetDef root = binder -> new Player();
            layout = Ui.layout(Ids.of(WFLib.MODID, "tutorial_full"), root).absolute();
        }
        return layout;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        switch (key) {
            case GLFW.GLFW_KEY_SPACE -> shown.toggle();
            case GLFW.GLFW_KEY_LEFT -> shown.playback.step(-1);
            case GLFW.GLFW_KEY_RIGHT -> shown.playback.step(1);
            case GLFW.GLFW_KEY_F -> toggle(shown);
            default -> {
                return super.keyPressed(key, scan, modifiers);
            }
        }
        return true;
    }

    private static final class Player extends Widget {
        private float lastX;
        private float lastY;
        private long movedAt = System.nanoTime();

        @Override
        public void measure(UiEval ev) {
            width = ev.width;
            height = ev.height;
        }

        @Override
        public void draw(UiEval ev, float x, float y, float w, float h) {
            ev.canvas.fill(x, y, x + w, y + h, 0xFF000000);
            if (ev.input.pointerX() != lastX || ev.input.pointerY() != lastY) {
                lastX = ev.input.pointerX();
                lastY = ev.input.pointerY();
                movedAt = System.nanoTime();
            }
            float pw = Math.min(w, (h - Tutorials.CONTROLS) * Tutorials.ASPECT);
            boolean list = !shown.playback.playing() || System.nanoTime() - movedAt < LIST_NANOS;
            PlayerView.draw(ev, shown, x + (w - pw) / 2, y + (h - Tutorials.height(pw)) / 2, pw, true, list);
        }
    }
}
