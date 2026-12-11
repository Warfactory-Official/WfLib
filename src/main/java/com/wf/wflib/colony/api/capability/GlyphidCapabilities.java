package com.wf.wflib.colony.api.capability;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** id -> capability singleton. Register at mod construction (before packs load); duplicates throw. */
public final class GlyphidCapabilities {

    private static final Map<ResourceLocation, GlyphidCapability<?, ?>> ALL = new ConcurrentHashMap<>();

    private GlyphidCapabilities() {
    }

    public static <C extends GlyphidCapability<?, ?>> C register(C capability) {
        if (ALL.putIfAbsent(capability.id(), capability) != null) {
            throw new IllegalStateException("glyphid capability " + capability.id() + " registered twice");
        }
        return capability;
    }

    public static @Nullable GlyphidCapability<?, ?> get(ResourceLocation id) {
        return ALL.get(id);
    }
}
