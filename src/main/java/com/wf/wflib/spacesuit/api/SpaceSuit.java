package com.wf.wflib.spacesuit.api;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * What a worn piece does as a space suit.
 *
 * @param air seconds its own supply lasts while airtight; a {@link SuitPack} refills it
 */
public record SpaceSuit(int air) {
    public static final Codec<SpaceSuit> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.intRange(1, 1_000_000).fieldOf("air").forGetter(SpaceSuit::air)).apply(i, SpaceSuit::new));
}
