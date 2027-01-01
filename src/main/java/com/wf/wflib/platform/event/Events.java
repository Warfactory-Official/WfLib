package com.wf.wflib.platform.event;

import com.wf.wflib.platform.threading.AnyThread;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;

import java.util.function.Consumer;

@AnyThread
public final class Events {
    private Events() {
    }

    /** On the game bus, on the calling thread. */
    public static <T extends Event> T post(T event) {
        return NeoForge.EVENT_BUS.post(event);
    }

    /** @return removes the listener */
    public static <T extends Event> Runnable listen(Class<T> type, Consumer<T> listener) {
        NeoForge.EVENT_BUS.addListener(type, listener);
        return () -> NeoForge.EVENT_BUS.unregister(listener);
    }
}
