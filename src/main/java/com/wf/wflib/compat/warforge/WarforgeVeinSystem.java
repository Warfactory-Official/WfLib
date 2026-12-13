package com.wf.wflib.compat.warforge;

import com.google.gson.JsonArray;

import com.wf.wflib.world.api.AllocationSystem;

import net.minecraft.core.RegistryAccess;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.jetbrains.annotations.Nullable;

/** WarForge claim vein roll; target = vein translation key. WarForge absent => rules inert. */
public final class WarforgeVeinSystem implements AllocationSystem {

    public static final WarforgeVeinSystem INSTANCE = new WarforgeVeinSystem();

    private WarforgeVeinSystem() {}

    static boolean loaded() {
        return ModList.get().isLoaded("warforge");
    }

    @Override
    public String id() {
        return "warforge:vein";
    }

    @Override
    public String alias() {
        return "warforge";
    }

    /** WarForge vein queries are server-thread only: elsewhere unchecked. */
    @Override
    public boolean knows(RegistryAccess access, String target) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        return !loaded() || server == null || !server.isSameThread() || WarforgeVeinAllocation.knows(target);
    }

    /** No server (Create World) => veins.toml, absent => none. */
    @Override
    @Nullable
    public JsonArray catalog(RegistryAccess access, @Nullable MinecraftServer server) {
        if (!loaded()) {
            return new JsonArray();
        }
        if (server == null) {
            return WarforgeVeinAllocation.catalogFromConfig();
        }
        return server.isSameThread() ? WarforgeVeinAllocation.catalog()
                : server.submit(WarforgeVeinAllocation::catalog).join();
    }

    @Override
    @Nullable
    public String rolled(ServerLevel level, int chunkX, int chunkZ) {
        return loaded() ? WarforgeVeinAllocation.rolled(level, chunkX, chunkZ) : null;
    }
}
