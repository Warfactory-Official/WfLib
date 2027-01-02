package com.wf.wflib.tutorial.api;

import com.wf.wflib.tutorial.Script;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/** Loaded tutorials: {@code assets/<ns>/tutorials/<path>.json} => {@code <ns>:<path>}; replaced whole on reload. */
public final class Tutorials {
    /** Picture width / height. */
    public static final float ASPECT = 16 / 9f;
    /** Control bar under the picture, units. */
    public static final float CONTROLS = 20;

    private static volatile Map<ResourceLocation, Script> scripts = Map.of();

    private Tutorials() {
    }

    public static boolean exists(ResourceLocation id) {
        return scripts.containsKey(id);
    }

    @Nullable
    public static Script get(ResourceLocation id) {
        return scripts.get(id);
    }

    public static void replace(Map<ResourceLocation, Script> loaded) {
        scripts = Map.copyOf(loaded);
    }

    /** Height of an embedded player {@code width} units wide. */
    public static float height(float width) {
        return width / ASPECT + CONTROLS;
    }
}
