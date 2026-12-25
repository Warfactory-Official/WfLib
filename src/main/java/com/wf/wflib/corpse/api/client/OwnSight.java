package com.wf.wflib.corpse.api.client;

import com.wf.wflib.corpse.client.DeathView;
import com.wf.wflib.platform.gui.HudPainter;

import java.util.function.DoubleSupplier;

/** What the local player still sees and hears: passing out, lying helpless and own death are one look. */
public final class OwnSight {
    /** {@link #downed} result: conscious. */
    public static final float AWAKE = -1;

    /** Drawn over the darkness. */
    public interface Overlay extends HudPainter {
    }

    private OwnSight() {
    }

    /** {@code depth}: {@link #AWAKE}, else 0 (just passed out) .. 1 (dying). Asked every frame. */
    public static void downed(DoubleSupplier depth) {
        DeathView.downed(depth);
    }

    /** The HUD is hidden while the eyes are shut; chat and these are not. Until death. */
    public static void overlay(Overlay overlay) {
        DeathView.overlay(overlay);
    }

    /** 0 = clear, 1 = black. */
    public static float shut() {
        return DeathView.shut();
    }
}
