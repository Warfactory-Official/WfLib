package com.wf.wflib.gas.api;

import net.minecraft.core.BlockPos;

public record VisibleGas(int id, String name, GasBehavior behavior, int level) {
   public record Hit(BlockPos pos, int distance, VisibleGas gas) {
   }
}
