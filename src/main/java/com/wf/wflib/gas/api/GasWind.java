package com.wf.wflib.gas.api;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

@FunctionalInterface
public interface GasWind {
   Vec3 at(ServerLevel var1, BlockPos var2);
}
