package com.wf.wflib.recon;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

public class EarlyWarningRadarBlockEntity extends RadarSurveillanceBlockEntity {

    public static final double RANGE = 10_000.0;
    public static final double BEAM_WIDTH = 0.004;

    public EarlyWarningRadarBlockEntity(BlockPos pos, BlockState state) {
        super(ReconSystem.earlyWarningRadarType(), pos, state);
    }

    @Override
    public double range() {
        return RANGE;
    }

    @Override
    protected double beamWidth() {
        return BEAM_WIDTH;
    }
}
