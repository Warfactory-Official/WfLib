package com.wf.wflib.flag.api;

import com.wf.wflib.compat.api.WarforgeCompat;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.DeferredHolder;

/** Holders registered by {@code FlagSystem}. */
public final class FlagContent {
    public static final DeferredHolder<Item, Item> CLOTH_FLAG =
            DeferredHolder.create(Registries.ITEM, Ids.of(WFLib.MODID, "cloth_flag"));
    public static final DeferredHolder<Item, Item> PAINTED_FLAG =
            DeferredHolder.create(Registries.ITEM, Ids.of(WFLib.MODID, "painted_flag"));
    /** Picture, size and hang; absent until picked. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<FlagChoice>> FLAG_CHOICE =
            DeferredHolder.create(Registries.DATA_COMPONENT_TYPE, Ids.of(WFLib.MODID, "flag_choice"));
    /** Flag showing a faction: its WarForge flag id, server-resolved; absent = none. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> FACTION_FLAG =
            DeferredHolder.create(Registries.DATA_COMPONENT_TYPE, Ids.of(WFLib.MODID, "faction_flag"));
    /** Was a placed flag; set while {@link WarforgeCompat#factionFlagsOnly}. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Unit>> TAKEN_FLAG =
            DeferredHolder.create(Registries.DATA_COMPONENT_TYPE, Ids.of(WFLib.MODID, "taken_flag"));
    public static final DeferredHolder<EntityType<?>, EntityType<FlagEntity>> FLAG =
            DeferredHolder.create(Registries.ENTITY_TYPE, Ids.of(WFLib.MODID, "flag"));

    private FlagContent() {
    }

    /** Item of a placed flag. */
    public static ItemStack stack(boolean painted, FlagChoice choice, String factionFlag) {
        ItemStack stack = new ItemStack(painted ? PAINTED_FLAG.get() : CLOTH_FLAG.get());
        stack.set(FLAG_CHOICE.get(), choice);
        if (!factionFlag.isEmpty()) {
            stack.set(FACTION_FLAG.get(), factionFlag);
        }
        if (WarforgeCompat.factionFlagsOnly()) {
            stack.set(TAKEN_FLAG.get(), Unit.INSTANCE);
        }
        return stack;
    }
}
