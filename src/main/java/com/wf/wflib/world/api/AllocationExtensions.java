package com.wf.wflib.world.api;

import com.wf.wflib.core.api.WFRegistry;

import net.minecraft.resources.ResourceLocation;

import java.util.Comparator;
import java.util.List;

/** Every {@link AllocationExtension}, keyed by its JSON key. */
public final class AllocationExtensions {

    public static final WFRegistry<AllocationExtension<?>> REGISTRY = WFRegistry.create("allocation_extensions");

    private AllocationExtensions() {}

    public static <T> AllocationExtension<T> register(AllocationExtension<T> extension) {
        REGISTRY.register(ResourceLocation.withDefaultNamespace(extension.key()), extension);
        return extension;
    }

    /** By key. */
    public static List<AllocationExtension<?>> all() {
        return REGISTRY.values().stream().sorted(Comparator.comparing(AllocationExtension::key)).toList();
    }
}
