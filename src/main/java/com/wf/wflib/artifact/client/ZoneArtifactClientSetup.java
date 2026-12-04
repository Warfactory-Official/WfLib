package com.wf.wflib.artifact.client;

import com.wf.wflib.artifact.api.ArtifactContent;
import com.wf.wflib.artifact.api.ArtifactItem;
import com.wf.wflib.artifact.api.ZoneArtifact;
import com.wf.wflib.artifact.api.client.ArtifactRenderer;
import com.wf.wflib.artifact.detect.Detection;
import com.wf.wflib.artifact.detect.client.ZoneArtifactClient;
import com.wf.wflib.artifact.detect.client.ZoneArtifactRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Client wiring of {@code ZoneArtifactSystem}; the entry class stays loadable on a bare server. */
public final class ZoneArtifactClientSetup {
    private ZoneArtifactClientSetup() {
    }

    public static void register(IEventBus modBus) {
        NeoForge.EVENT_BUS.register(ArtifactRenderer.class);
        NeoForge.EVENT_BUS.register(ZoneArtifactClient.class);
        modBus.addListener(FMLClientSetupEvent.class, event -> {
            ZoneArtifact.showWhen(a -> {
                LocalPlayer p = Minecraft.getInstance().player;
                return p != null && Detection.revealed(p, a);
            });
            event.enqueueWork(ZoneArtifactClient::registerLights);
            event.enqueueWork(ArtifactRenderer::register);
        });
        modBus.addListener(EntityRenderersEvent.RegisterRenderers.class,
                event -> event.registerEntityRenderer(ArtifactContent.ZONE_ARTIFACT.get(), ZoneArtifactRenderer::new));
        modBus.addListener(RegisterClientExtensionsEvent.class, event -> {
            for (var holder : ArtifactContent.ARTIFACTS.values()) {
                ArtifactItem artifact = (ArtifactItem) holder.get();
                event.registerItem(new IClientItemExtensions() {
                    @Override
                    public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                        return ArtifactRenderer.itemRenderer(artifact);
                    }
                }, artifact);
            }
        });
    }
}
