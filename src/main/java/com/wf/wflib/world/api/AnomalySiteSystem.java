package com.wf.wflib.world.api;

import com.google.gson.JsonArray;


import net.minecraft.core.RegistryAccess;
import net.minecraft.server.MinecraftServer;

/** Anomaly sites: multiplier on a tier's stock site rate; target = {@code wflib:anomaly_site_tier_<1-4>}. */
public final class AnomalySiteSystem implements AllocationSystem {

    public static final AnomalySiteSystem INSTANCE = new AnomalySiteSystem();
    public static final String TARGET_PREFIX = "wflib:anomaly_site_tier_";

    private AnomalySiteSystem() {}

    @Override
    public String id() {
        return "wflib:anomaly_site";
    }

    @Override
    public String alias() {
        return "anomaly";
    }

    @Override
    public boolean knows(RegistryAccess access, String target) {
        return target.matches("wflib:anomaly_site_tier_[1-4]");
    }

    @Override
    public JsonArray catalog(RegistryAccess access, MinecraftServer server) {
        return null;
    }
}
