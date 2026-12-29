package com.wf.wflib.compat.spacecore;

import com.golem.spacecore.api.map.client.StarSystemEditor;

import com.wf.wflib.world.api.client.PlanetGlobe;
import com.wf.wflib.world.api.client.StarSystems;

/** Loaded only with Space Core on a client. */
public final class SpaceCoreClient {

    private SpaceCoreClient() {}

    public static void init() {
        PlanetGlobe.Provider.install(SpaceCoreGlobe::new);
        StarSystems.install(screen -> StarSystemEditor.forNewWorld(screen, screen.getUiState().getSettings()));
    }
}
