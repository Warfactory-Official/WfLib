package com.wf.wflib.gas.api;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

@FunctionalInterface
public interface GasClimate {
   GasAir at(Level var1, BlockPos var2, float var3);
}
