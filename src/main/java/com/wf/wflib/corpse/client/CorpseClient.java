package com.wf.wflib.corpse.client;

import com.wf.gemrender.direct.EntityAppearances;
import com.wf.wflib.audio.api.client.AudioMixer;
import com.wf.wflib.corpse.api.Corpses;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

public final class CorpseClient {
    private CorpseClient() {
    }

    public static void register(IEventBus modBus) {
        modBus.addListener(EntityRenderersEvent.RegisterRenderers.class,
                e -> e.registerEntityRenderer(Corpses.ENTITY.get(), CorpseRenderer::new));
        modBus.addListener(FMLClientSetupEvent.class, e -> EntityAppearances.register(Corpses.ENTITY.get(), CorpseSkeleton.APPEARANCE));
        modBus.addListener(RegisterMenuScreensEvent.class, e -> e.register(Corpses.MENU.get(), CorpseScreen::new));
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Opening.class, DeathView::onScreen);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, RenderGuiEvent.Pre.class, DeathView::onGui);
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Render.Post.class, DeathView::onScreenDrawn);
        NeoForge.EVENT_BUS.addListener(RenderHandEvent.class, DeathView::onHand);
        AudioMixer.addHearing(DeathView::deafness);
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, DeathView::onLogout);
        // The corpse is the body from the death tick on.
        NeoForge.EVENT_BUS.addListener(RenderPlayerEvent.Pre.class, e -> {
            if (e.getEntity().isDeadOrDying()) {
                e.setCanceled(true);
            }
        });
    }
}
