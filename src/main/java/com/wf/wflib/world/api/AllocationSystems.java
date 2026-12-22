package com.wf.wflib.world.api;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;

import com.wf.wflib.core.api.WFRegistry;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.List;
import com.wf.wflib.platform.ids.Ids;

/** Every {@link AllocationSystem}; register at mod construction. Key = {@link AllocationSystem#id()}. */
public final class AllocationSystems {

    public static final WFRegistry<AllocationSystem> REGISTRY = WFRegistry.create("allocation_systems");

    public static final Codec<AllocationSystem> CODEC = Codec.STRING.comapFlatMap(
            id -> {
                AllocationSystem s = byId(id);
                return s != null ? DataResult.success(s) : DataResult.error(() -> "unknown resource system " + id);
            },
            AllocationSystem::id);

    private AllocationSystems() {}

    public static AllocationSystem register(AllocationSystem system) {
        return REGISTRY.register(Ids.parse(system.id()), system);
    }

    @Nullable
    public static AllocationSystem byId(String id) {
        ResourceLocation key = Ids.tryParse(id);
        return key == null ? null : REGISTRY.get(key);
    }

    @Nullable
    public static AllocationSystem byAlias(String alias) {
        return all().stream().filter(s -> s.alias().equals(alias)).findFirst().orElse(null);
    }

    /** Alias, else id, else unchanged. */
    public static String canonical(String name) {
        AllocationSystem s = byAlias(name);
        return s != null ? s.id() : name;
    }

    /** By alias. */
    public static List<AllocationSystem> all() {
        return REGISTRY.values().stream().sorted(Comparator.comparing(AllocationSystem::alias)).toList();
    }
}
