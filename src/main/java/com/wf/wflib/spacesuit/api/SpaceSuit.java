package com.wf.wflib.spacesuit.api;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.Optional;

/**
 * What a worn piece does as a space suit.
 *
 * @param air seconds a full tank lasts in an airtight suit
 * @param thrusters empty: the wearer does not fly
 */
public record SpaceSuit(int air, Optional<Thrusters> thrusters) {

    /**
     * @param speed blocks/s
     * @param thrust blocks/s^2
     * @param fuel seconds of full thrust
     */
    public record Thrusters(double speed, double thrust, int fuel) {
        public static final Codec<Thrusters> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.doubleRange(0.1, 20).fieldOf("speed").forGetter(Thrusters::speed),
                Codec.doubleRange(0.1, 50).fieldOf("thrust").forGetter(Thrusters::thrust),
                Codec.intRange(1, 1_000_000).fieldOf("fuel").forGetter(Thrusters::fuel)).apply(i, Thrusters::new));
    }

    public static final Codec<SpaceSuit> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.intRange(1, 1_000_000).fieldOf("air").forGetter(SpaceSuit::air),
            Thrusters.CODEC.optionalFieldOf("thrusters").forGetter(SpaceSuit::thrusters)).apply(i, SpaceSuit::new));
}
