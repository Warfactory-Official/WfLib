package com.wf.wflib.nvg.api;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Helmets that are their own goggle: state on the helmet stack, optics of another goggle id. Re-authorable. */
public final class NvgBuiltIn {
    private static final Map<ResourceLocation, ResourceLocation> OPTICS = new ConcurrentHashMap<>();

    private NvgBuiltIn() {
    }

    /** @param optics client resource {@code <ns>:nvg/<path>.json} id; null removes */
    public static void author(ResourceLocation helmet, @Nullable ResourceLocation optics) {
        if (optics == null) {
            OPTICS.remove(helmet);
        } else {
            OPTICS.put(helmet, optics);
        }
    }

    @Nullable
    public static ResourceLocation optics(Item helmet) {
        return OPTICS.isEmpty() ? null : OPTICS.get(BuiltInRegistries.ITEM.getKey(helmet));
    }
}
