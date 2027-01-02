package com.wf.wflib.tutorial.client;

import com.wf.wflib.platform.event.ClientReloads;
import com.wf.wflib.platform.event.Events;
import com.wf.wflib.platform.event.Frames;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.level.LevelEvent;

public final class TutorialClient {
    private TutorialClient() {
    }

    public static void register(IEventBus modBus) {
        TutorialPip.register();
        ClientReloads.register(modBus, new TutorialLoader());
        // Before UiSurfaces samples the pictures.
        Frames.before(EventPriority.HIGH, TutorialSession::frame);
        Events.listen(LevelEvent.Unload.class, e -> {
            if (e.getLevel().isClientSide()) {
                TutorialSession.closeAll();
            }
        });
    }
}
