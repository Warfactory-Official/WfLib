package com.wf.wflib.tutorial.client;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.tutorial.api.Tutorials;
import com.wf.wflib.ui.api.Ui;
import com.wf.wflib.ui.api.UiEval;
import com.wf.wflib.ui.api.UiHud;
import com.wf.wflib.ui.api.UiInstance;
import com.wf.wflib.ui.api.Widget;
import com.wf.wflib.ui.api.WidgetDef;
import net.minecraft.client.Minecraft;

/** Picture in picture: a tutorial in the HUD's top left corner while its embed is out of sight. */
final class TutorialPip {
    private static final float SHARE = 0.3f;
    private static final float MIN = 150;
    private static final float MAX = 260;
    private static final float MARGIN = 6;
    private static final long LINGER_NANOS = 3_000_000_000L;

    private static TutorialSession session;
    private static long endedNanos;

    private TutorialPip() {
    }

    static void register() {
        WidgetDef root = binder -> new Corner();
        UiInstance[] instance = new UiInstance[1];
        UiHud.addSource(UiHud.Layer.MAIN, Ids.of(WFLib.MODID, "tutorial_pip"), 0, out -> {
            if (!visible()) {
                return;
            }
            if (instance[0] == null) {
                instance[0] = Ui.layout(Ids.of(WFLib.MODID, "tutorial_pip"), root).absolute().instantiate();
            }
            out.add(instance[0]);
        });
    }

    static boolean shows(TutorialSession s) {
        return session == s;
    }

    static void toggle(TutorialSession s) {
        boolean opens = session != s;
        session = opens ? s : null;
        endedNanos = 0;
        if (opens) {
            if (!s.playback.playing()) {
                s.toggle();
            }
            if (Minecraft.getInstance().screen instanceof TutorialScreen) {
                Minecraft.getInstance().setScreen(null);
            }
        }
    }

    static void close() {
        session = null;
    }

    private static boolean visible() {
        if (session == null || session.embeddedNow() || Minecraft.getInstance().screen instanceof TutorialScreen) {
            return false;
        }
        if (!session.playback.ended()) {
            endedNanos = 0;
        } else if (endedNanos == 0) {
            endedNanos = System.nanoTime();
        } else if (System.nanoTime() - endedNanos > LINGER_NANOS) {
            close();
            return false;
        }
        return true;
    }

    private static final class Corner extends Widget {
        @Override
        public void measure(UiEval ev) {
            width = Math.clamp(ev.width * SHARE, MIN, MAX) + MARGIN;
            height = width / Tutorials.ASPECT + MARGIN;
        }

        @Override
        public void draw(UiEval ev, float x, float y, float w, float h) {
            PlayerView.mini(ev.canvas, session, x + MARGIN, y + MARGIN, Math.clamp(ev.width * SHARE, MIN, MAX));
        }
    }
}
