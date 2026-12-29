package com.wf.wflib.gas.api;

import net.minecraft.world.entity.LivingEntity;

/** Runs every server tick for each gas a living entity stands in, ahead of {@link GasProtection}. */
@FunctionalInterface
public interface GasContact {
    void contact(LivingEntity entity, GasReading.Gas gas);
}
