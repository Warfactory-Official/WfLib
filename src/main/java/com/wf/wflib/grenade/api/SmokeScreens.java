package com.wf.wflib.grenade.api;

import com.wf.wflib.gas.api.VolatileApi;
import com.wf.wflib.mist.api.MistGases;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Mob line of sight fails through {@link #OPAQUE} blocks of smoke. */
public final class SmokeScreens {

    /** Blocks of smoke along a sight line that hide what is behind it. */
    public static final double OPAQUE = 2.0;

    private SmokeScreens() {
    }

    /** Server levels only. */
    public static boolean blocked(Level level, Vec3 from, Vec3 to) {
        return level instanceof ServerLevel server
                && VolatileApi.lengthThrough(server, from, to, MistGases::isSmoke, OPAQUE) >= OPAQUE;
    }
}
