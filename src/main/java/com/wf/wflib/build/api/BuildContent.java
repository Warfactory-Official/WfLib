package com.wf.wflib.build.api;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredHolder;

/** Holders dependents name; registered by {@code BuildSystem}. */
public final class BuildContent {
    public static final DeferredHolder<Item, Item> BLUEPRINT_ITEM =
            DeferredHolder.create(Registries.ITEM, Ids.of(WFLib.MODID, "building_blueprint"));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<BlueprintRef>> BLUEPRINT = component("building_blueprint");
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<BlueprintSpot>> SPOT = component("blueprint_spot");

    private BuildContent() {
    }

    private static <T> DeferredHolder<DataComponentType<?>, DataComponentType<T>> component(String path) {
        return DeferredHolder.create(Registries.DATA_COMPONENT_TYPE, Ids.of(WFLib.MODID, path));
    }
}
