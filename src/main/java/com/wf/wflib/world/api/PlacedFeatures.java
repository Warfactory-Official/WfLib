package com.wf.wflib.world.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import com.wf.wflib.platform.ids.Ids;

/** {@code minecraft:placed_feature}: multiplier = expected placements per chunk; target = placed feature id. */
public final class PlacedFeatures implements AllocationSystem {

    public static final PlacedFeatures SYSTEM = new PlacedFeatures();

    private PlacedFeatures() {}

    @Override
    public String id() {
        return "minecraft:placed_feature";
    }

    @Override
    public String alias() {
        return "feature";
    }

    @Override
    public boolean exclusive() {
        return false;
    }

    @Override
    public boolean knows(RegistryAccess access, String target) {
        ResourceLocation id = Ids.tryParse(target);
        return id != null && access.registryOrThrow(Registries.PLACED_FEATURE).containsKey(id);
    }

    @Override
    public JsonArray catalog(RegistryAccess access, MinecraftServer server) {
        return AllocationSystem.registry(access.registryOrThrow(Registries.PLACED_FEATURE), d -> new JsonObject());
    }
}
