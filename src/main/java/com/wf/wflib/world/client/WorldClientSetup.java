package com.wf.wflib.world.client;

import com.wf.wflib.world.reveal.client.RevealClient;
import com.wf.wflib.world.sea.SeaLevel;
import com.wf.wflib.world.site.client.SiteMapLayer;

import net.minecraft.client.Minecraft;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;

public final class WorldClientSetup {

    private WorldClientSetup() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(PreviewClient::onKeys);
        modBus.addListener(CreateWorldPreview::onPresetEditors);
        NeoForge.EVENT_BUS.register(PreviewClient.class);
        NeoForge.EVENT_BUS.register(CreateWorldPreview.class);
        NeoForge.EVENT_BUS.register(RevealClient.INSTANCE);
        NeoForge.EVENT_BUS.addListener(SiteMapLayer::onLogout);
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingIn e) -> {
            if (!Minecraft.getInstance().hasSingleplayerServer()) {
                SeaLevel.reset();
            }
        });
    }
}
