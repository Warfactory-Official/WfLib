package com.wf.wflib.spacesuit.api;

import net.neoforged.neoforge.fluids.FluidStack;

import java.util.function.Predicate;

/**
 * Implemented by a {@link com.wf.wflib.backpack.api.BackpackItem} that feeds the worn suit and flies its wearer, from
 * the fluid containers in its pouch slots. General slots do not feed.
 */
public interface SuitPack {
    Supply supply();

    /**
     * @param air     breathed, and burned with {@code fuel}
     * @param breath  mB/s of air in an airtight suit
     * @param burn    mB/s at full thrust, of air and of fuel each
     * @param airFull mB shown as full
     * @param fuelFull mB shown as full
     * @param speed   blocks/s
     * @param thrust  blocks/s^2
     */
    record Supply(Predicate<FluidStack> air, Predicate<FluidStack> fuel, double breath, double burn, int airFull,
                  int fuelFull, double speed, double thrust) {
    }
}
