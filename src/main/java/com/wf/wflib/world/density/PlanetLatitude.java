package com.wf.wflib.world.density;

import com.mojang.serialization.MapCodec;

import com.wf.wflib.world.api.PlanetFunction;
import com.wf.wflib.world.api.PlanetShape;

import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

import org.jetbrains.annotations.Nullable;

/** {@code wflib:planet_latitude}: 0 equator .. 1 poles. Off a planet: 0. */
public record PlanetLatitude(@Nullable PlanetShape planet) implements DensityFunction.SimpleFunction, PlanetFunction {

    public static final MapCodec<PlanetLatitude> DATA_CODEC = MapCodec.unit(new PlanetLatitude(null));
    public static final KeyDispatchDataCodec<PlanetLatitude> CODEC = KeyDispatchDataCodec.of(DATA_CODEC);

    @Override
    public DensityFunction on(PlanetShape shape) {
        return new PlanetLatitude(shape);
    }

    @Override
    public double compute(FunctionContext ctx) {
        return planet == null ? 0.0 : PlanetShape.latitude(planet.direction(ctx.blockX(), ctx.blockZ()));
    }

    @Override
    public double minValue() {
        return 0.0;
    }

    @Override
    public double maxValue() {
        return 1.0;
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {
        return CODEC;
    }
}
