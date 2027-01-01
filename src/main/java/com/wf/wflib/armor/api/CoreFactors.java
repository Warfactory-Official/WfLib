package com.wf.wflib.armor.api;

import com.wf.wflib.damage.api.Core;

/** Multiplier on a row's {@code rating} per round {@link Core}; {@link Core#SOFT} + {@link Core#EXPANDING} are always 1. */
public record CoreFactors(double tip, double hard, double tungsten) {

    public static final double MAX = 2.0D;
    public static final CoreFactors NONE = new CoreFactors(1.0D, 1.0D, 1.0D);

    public CoreFactors {
        for (double f : new double[]{tip, hard, tungsten}) {
            if (!(f > 0.0D && f <= MAX)) {
                throw new IllegalArgumentException("core factor outside (0, " + MAX + "]: " + f);
            }
        }
    }

    public double of(Core core) {
        return switch (core) {
            case SOFT, EXPANDING -> 1.0D;
            case TIP -> tip;
            case HARD -> hard;
            case TUNGSTEN -> tungsten;
        };
    }
}
