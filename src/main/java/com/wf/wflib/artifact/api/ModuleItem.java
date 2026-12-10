package com.wf.wflib.artifact.api;

import net.minecraft.world.item.ItemStack;

/** An item that works worn as a module. Foreign items: {@link Modules#ADAPTERS}. */
public interface ModuleItem {
    Module module(ItemStack stack);
}
