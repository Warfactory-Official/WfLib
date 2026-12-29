package com.wf.wflib.world.api;

import com.wf.wflib.world.site.SiteData;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;

import java.util.List;

public final class KnownSites {

    private KnownSites() {}

    /** Centre (y 0) of every overworld resource site shown on all players' maps; empty until the first scan ends. */
    public static List<BlockPos> centres(MinecraftServer server) {
        SiteData data = SiteData.get(server);
        return data.sites().stream().filter(data::known).map(s -> new BlockPos(s.x(), 0, s.z())).toList();
    }
}
