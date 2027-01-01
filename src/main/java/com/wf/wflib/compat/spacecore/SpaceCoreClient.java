package com.wf.wflib.compat.spacecore;

import com.wf.wflib.core.api.WFSystems;
import com.wf.wflib.cam.api.client.CameraLink;
import com.wf.wflib.orbital.api.client.SpaceMapGlobes;
import com.wf.wflib.missile.api.MissileEntity;
import com.golem.spacecore.api.planet.PlanetEvent;
import com.golem.spacecore.api.suit.client.SuitClientEvent;
import com.golem.spacecore.api.map.client.StarSystemEditor;

import com.wf.wflib.spacesuit.api.SpaceSuit;
import com.wf.wflib.spacesuit.api.SpaceSuits;
import com.wf.wflib.spacesuit.api.client.SuitFuel;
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
        if (WFSystems.enabled("spacesuit")) {
            NeoForge.EVENT_BUS.addListener((SuitClientEvent.Flight event) -> {
                SpaceSuit.Thrusters t = SpaceSuits.thrusters(event.player());
                if (t != null) {
                    event.setSpeed(Math.min(event.limit(), t.speed() / 20));
                    event.setThrust(t.thrust() / 400);
                    event.setBraking(t.thrust() / 400);
                }
            });
            NeoForge.EVENT_BUS.addListener((SuitClientEvent.Flown event) -> {
                SpaceSuit.Thrusters t = SpaceSuits.thrusters(event.player());
                if (t != null) {
                    SuitFuel.burn(event.thrust().length() * 400 / t.thrust());
                }
            });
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
