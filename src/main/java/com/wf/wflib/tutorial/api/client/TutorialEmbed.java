package com.wf.wflib.tutorial.api.client;

import com.wf.wflib.tutorial.client.EmbeddedPlayer;
import com.wf.wflib.ui.api.UiEval;
import net.minecraft.resources.ResourceLocation;

/** Inline tutorial player for canvas-drawn pages. */
public final class TutorialEmbed {
    private TutorialEmbed() {
    }

    /** {@code width x Tutorials.height(width)} units at {@code (x, y)}; call only while it is in view: unseen ones pause. */
    public static void draw(UiEval ev, ResourceLocation id, float x, float y, float width) {
        EmbeddedPlayer.draw(ev, id, x, y, width);
    }
}
