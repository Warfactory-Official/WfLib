package com.wf.wflib.orbital.client;

import com.wf.wflib.orbital.SatReplyPacket;
import com.wf.wflib.orbital.SatStatusPacket;
import com.wf.wflib.orbital.SpotOpenPacket;
import com.wf.wflib.orbital.SurveyOpenPacket;
import com.wf.wflib.orbital.api.OrbitalContent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import com.wf.wflib.orbital.api.SurveyTilePacket;
import com.wf.wflib.orbital.api.client.SurveyCache;
import com.wf.wflib.orbital.spacemap.SpaceMapUpdatePacket;
import com.wf.wflib.orbital.spacemap.client.SpaceMapScreen;
import net.minecraft.client.Minecraft;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/** Client wiring of {@code OrbitalSystem}; the entry class stays loadable on a bare server. */
public final class OrbitalClient {
    private OrbitalClient() {
    }

    public static void register(IEventBus modBus) {
        modBus.addListener(FMLClientSetupEvent.class, event -> event.enqueueWork(SatellitesApp::register));
        modBus.addListener(EntityRenderersEvent.RegisterRenderers.class, event ->
                event.registerEntityRenderer(OrbitalContent.SATELLITE.get(), SatelliteRenderer::new));
    }

    public static void surveyTile(SurveyTilePacket pkt) {
        SurveyCache.accept(pkt);
    }

    public static void surveyOpen(SurveyOpenPacket pkt) {
        Minecraft.getInstance().setScreen(new SurveyScreen(pkt.netId(), pkt.centreX(), pkt.centreZ()));
    }

    public static void satStatus(SatStatusPacket pkt) {
        SatellitesApp.accept(pkt);
    }

    public static void satReply(SatReplyPacket pkt) {
        SatellitesApp.accept(pkt);
    }

    public static void spaceMap(SpaceMapUpdatePacket pkt) {
        SpaceMapScreen.accept(pkt);
    }

    public static void spot(SpotOpenPacket pkt) {
        SatellitesApp.spot(pkt.feedId());
    }
}
