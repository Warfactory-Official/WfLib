package com.wf.wflib.tutorial.client;

import com.wf.wflib.pda.api.client.PdaClient;
import com.wf.wflib.ui.api.UiEval;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

public final class EmbeddedPlayer {
    private EmbeddedPlayer() {
    }

    public static void draw(UiEval ev, ResourceLocation id, float x, float y, float width) {
        TutorialSession session = TutorialSession.of(id);
        // Covered by the full-screen player.
        if (session != null && !(Minecraft.getInstance().screen instanceof TutorialScreen)) {
            if (PdaClient.raise(1) > 0.5f) {
                session.embedded();
            }
            PlayerView.draw(ev, session, x, y, width, false, false);
        }
    }
}
