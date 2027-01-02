package com.wf.wflib.flag.client;

import com.wf.wflib.flag.api.FlagContent;
import com.wf.wflib.flag.api.client.FlagImages;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.List;

public final class FlagClient {
    private FlagClient() {
    }

    public static void register(IEventBus modBus) {
        NeoForge.EVENT_BUS.register(FlagHand.class);
        NeoForge.EVENT_BUS.register(HeldFlag.class);
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> ServedFlags.offer(List.of()));
        modBus.addListener(RegisterClientExtensionsEvent.class, event ->
                event.registerItem(HeldFlag.extensions(), FlagContent.CLOTH_FLAG.get()));
        modBus.addListener(RegisterClientReloadListenersEvent.class, event -> event.registerReloadListener(new FlagImages()));
        modBus.addListener(EntityRenderersEvent.RegisterRenderers.class, event ->
                event.registerEntityRenderer(FlagContent.FLAG.get(), FlagEntityRenderer::new));
    }
}
