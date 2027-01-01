package com.wf.wflib.orbital.api.client;

import com.wf.wflib.world.api.client.PlanetGlobe;
import net.minecraft.client.multiplayer.ClientLevel;
import org.jetbrains.annotations.Nullable;

import java.util.function.Function;

/** The space map's globe level: whoever knows a level's planet says what to show. Nobody => flat map only. */
public final class SpaceMapGlobes {

    @Nullable
    private static Function<ClientLevel, PlanetGlobe.Land> lands;

    private SpaceMapGlobes() {
    }

    public static void install(Function<ClientLevel, PlanetGlobe.Land> source) {
        lands = source;
    }

    /** @return null: no globe for this level. */
    @Nullable
    public static PlanetGlobe.Land land(ClientLevel level) {
        return lands == null ? null : lands.apply(level);
    }
}
