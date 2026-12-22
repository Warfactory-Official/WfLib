package com.wf.wflib.pda.api;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredHolder;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;

/** Holders dependents name; registered by {@code PdaSystem}. */
public final class PdaContent {
    public static final DeferredHolder<Item, Item> PDA =
            DeferredHolder.create(Registries.ITEM, Ids.of(WFLib.MODID, "pda"));

    private PdaContent() {
    }
}
