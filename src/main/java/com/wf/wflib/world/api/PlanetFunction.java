package com.wf.wflib.world.api;

import net.minecraft.world.level.levelgen.DensityFunction;

/** Density function that only means something on a planet; its generator swaps in {@link #on} before wiring noises. */
public interface PlanetFunction extends DensityFunction {

    /** Inputs are on the sphere already. */
    DensityFunction on(PlanetShape planet);
}
