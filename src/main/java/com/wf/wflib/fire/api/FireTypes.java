package com.wf.wflib.fire.api;

import com.wf.wflib.core.api.WFRegistry;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** {@link FireType} registry; register at mod construction, both sides, same order. */
public final class FireTypes {
    private static final WFRegistry<FireType> REGISTRY = WFRegistry.create("fire", "fire_types");
    private static final List<FireType> ORDER = new ArrayList<>();
    private static final List<FireType> VIEW = Collections.unmodifiableList(ORDER);

    private FireTypes() {
    }

    public static synchronized FireType register(FireType type) {
        REGISTRY.register(type.id(), type);
        type.index(ORDER.size());
        ORDER.add(type);
        return type;
    }

    /** Built-ins registered ({@link FireType} class init). */
    public static void bootstrap() {
        FireType.NORMAL.index();
    }

    public static @Nullable FireType get(ResourceLocation id) {
        return REGISTRY.get(id);
    }

    public static FireType byIndex(int index) {
        return ORDER.get(index);
    }

    public static List<FireType> all() {
        return VIEW;
    }

    public static int count() {
        return ORDER.size();
    }
}
