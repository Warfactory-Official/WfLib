package com.wf.wflib.platform.event;

import com.wf.wflib.platform.threading.MainThreadOnly;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Client only. */
public final class Frames {
    private Frames() {
    }

    /** Before anything of a frame is drawn: the only safe point to create or resize render targets. */
    @MainThreadOnly
    public static void before(EventPriority priority, Runnable run) {
        NeoForge.EVENT_BUS.addListener(priority, RenderFrameEvent.Pre.class, event -> run.run());
    }
}
