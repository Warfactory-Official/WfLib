package com.wf.wflib.mist.api.spray;

import com.wf.wflib.mist.api.MistEffect;
import org.jetbrains.annotations.Nullable;

/**
 * Everything a sprayable fluid does, bound to the fluid by {@link SprayPayloads}. A fluid with a payload is fillable
 * into spray tanks.
 *
 * @param blocks    curtain column / jet block contact; null => {@link SprayEffect#plain}
 * @param entities  curtain / jet entity contact; null => entity-safe
 * @param gas       mist behaviour; non-null => the fluid sprays as a {@code GasCloud} puff
 * @param color     ARGB particle tint, -1 => the fluid's render colour
 * @param jet       nozzle stream; null => {@link SprayJet#LIQUID}/{@link SprayJet#GAS}
 * @param flammable jet parcels catch from fire / lava blocks and burning parcels
 * @param douses    jet parcels put out burning parcels they overlap
 */
public record SprayPayload(@Nullable SprayEffect blocks, @Nullable SprayEntityEffect entities,
                           @Nullable MistEffect gas, int color, @Nullable SprayJet jet, boolean flammable,
                           boolean douses) {

    public static final SprayPayload INERT = new SprayPayload(null, null, null, -1, null, false, false);

    public SprayPayload blocks(SprayEffect effect) {
        return new SprayPayload(effect, entities, gas, color, jet, flammable, douses);
    }

    public SprayPayload entities(SprayEntityEffect effect) {
        return new SprayPayload(blocks, effect, gas, color, jet, flammable, douses);
    }

    public SprayPayload gas(MistEffect effect) {
        return new SprayPayload(blocks, entities, effect, color, jet, flammable, douses);
    }

    public SprayPayload color(int argb) {
        return new SprayPayload(blocks, entities, gas, argb, jet, flammable, douses);
    }

    public SprayPayload jet(SprayJet value) {
        return new SprayPayload(blocks, entities, gas, color, value, flammable, douses);
    }

    public SprayPayload asFlammable() {
        return new SprayPayload(blocks, entities, gas, color, jet, true, douses);
    }

    public SprayPayload asDousing() {
        return new SprayPayload(blocks, entities, gas, color, jet, flammable, true);
    }
}
