package com.wf.wflib.world.api;

import com.wf.wflib.core.api.WFRegistry;

import net.minecraft.resources.ResourceLocation;

/** Every {@link ResourceGenerator}. */
public final class ResourceGenerators {

    public static final WFRegistry<ResourceGenerator> REGISTRY = WFRegistry.create("resource_generators");

    private ResourceGenerators() {}

    public static ResourceGenerator register(ResourceLocation id, ResourceGenerator generator) {
        return REGISTRY.register(id, generator);
    }
}
