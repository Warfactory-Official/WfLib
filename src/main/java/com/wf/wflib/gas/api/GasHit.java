package com.wf.wflib.gas.api;

import net.minecraft.core.BlockPos;

public record GasHit(BlockPos pos, int distance, GasReading.Gas gas) {
}
