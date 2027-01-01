package com.wf.wflib.compat.spacecore;

import com.wf.wflib.core.api.WFSystems;
import com.wf.wflib.cam.api.client.CameraLink;
import com.wf.wflib.orbital.api.client.SpaceMapGlobes;
import com.wf.wflib.missile.api.MissileEntity;
import com.golem.spacecore.api.planet.PlanetEvent;
import com.golem.spacecore.api.map.client.StarSystemEditor;

import com.wf.wflib.round.api.client.ClientRounds;
import com.wf.wflib.world.api.client.PlanetGlobe;
import com.wf.wflib.world.api.client.StarSystems;

import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.common.NeoForge;

/** Loaded only with Space Core on a client. */
public final class SpaceCoreClient {

    private SpaceCoreClient() {}

    public static void init() {
        PlanetGlobe.Provider.install(SpaceCoreGlobe::new);
        if (WFSystems.enabled("orbital")) {
            SpaceMapGlobes.install(SpaceCoreMapLand::of);
        }
        NeoForge.EVENT_BUS.addListener((PlanetEvent.EntityCrossed event) -> {
            if (!event.entity().level().isClientSide()) {
                return;
            }
            if (event.entity() instanceof MissileEntity flown && CameraLink.active()
                    && CameraLink.feedId() == flown.getId()) {
                CameraLink.aim(CameraLink.yaw() + SpaceCoreGround.turn(event.map()).yaw(), CameraLink.pitch());
            }
            if (event.entity() == Minecraft.getInstance().player) {
                ClientRounds.crossed(SpaceCoreGround.turn(event.map()));
            }
        });
        StarSystems.install(screen -> StarSystemEditor.forNewWorld(screen, screen.getUiState().getSettings()));
    }
}
