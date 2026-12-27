package com.wf.wflib.fire.client;

import com.wf.wflib.fire.FireSystem;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

public final class FireClient {
    private FireClient() {
    }

    public static void register(IEventBus modBus) {
        FoamSprite.register();
        modBus.addListener(RegisterClientExtensionsEvent.class, event ->
                event.registerItem(new ExtinguisherItemClient(), FireSystem.EXTINGUISHER.get()));
        modBus.addListener(EntityRenderersEvent.RegisterRenderers.class,
                event -> event.registerEntityRenderer(FireSystem.FIRE_LINGERING.get(), NoopRenderer::new));
    }
}
