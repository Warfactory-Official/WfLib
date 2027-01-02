package com.wf.wflib.platform.event;

import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;

/** Client only. */
public final class ClientReloads {
    private ClientReloads() {
    }

    public static void register(IEventBus modBus, PreparableReloadListener listener) {
        modBus.addListener(RegisterClientReloadListenersEvent.class, event -> event.registerReloadListener(listener));
    }
}
