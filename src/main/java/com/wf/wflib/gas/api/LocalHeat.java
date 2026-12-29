package com.wf.wflib.gas.api;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

@FunctionalInterface
public interface LocalHeat {
   float at(ServerLevel var1, BlockPos var2);
}
