package com.wf.wflib.artifact.client;

import com.wf.wflib.artifact.api.client.DetectorClient;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Client wiring of {@code ArtifactSystem}; the entry class stays loadable on a bare server. */
public final class ArtifactClientSetup {
    private ArtifactClientSetup() {
    }

    public static void register(IEventBus modBus) {
        NeoForge.EVENT_BUS.register(DetectorClient.class);
        modBus.addListener(FMLClientSetupEvent.class, DetectorClient::onClientSetup);
        modBus.addListener(EntityRenderersEvent.RegisterRenderers.class, DetectorClient::onRegisterRenderers);
        modBus.addListener(RegisterGuiLayersEvent.class, DetectorClient::onRegisterLayers);
        modBus.addListener(RegisterClientExtensionsEvent.class, DetectorClient::onClientExtensions);
    }
}
