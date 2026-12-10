package com.wf.wflib.respiration.api;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Filter item, counted while in a worn mask's slots ({@code WornGear.MASK}). Life = item durability in ticks at full
 * concentration; damage >= max => spent (no protection, kept).
 */
public interface RespiratorFilter {
    /** Share of {@code threat} stopped, [0, 1]. */
    double rating(ItemStack stack, ResourceLocation threat);
}
