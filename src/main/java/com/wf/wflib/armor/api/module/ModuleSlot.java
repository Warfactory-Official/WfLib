package com.wf.wflib.armor.api.module;

import net.minecraft.resources.ResourceLocation;

/** {@code count} module slots of one {@code kind} on an armour piece. */
public record ModuleSlot(ResourceLocation kind, int count) {
    public ModuleSlot {
        if (count < 1) {
            throw new IllegalArgumentException("module slot count " + count);
        }
    }
}
