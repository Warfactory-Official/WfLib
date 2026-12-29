package com.wf.wflib.world.preview;

import com.wf.wflib.world.api.AllocationIndex;
import com.wf.wflib.world.api.AllocationIndexManager;

import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.synth.BlendedNoise;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import org.jetbrains.annotations.Nullable;
import com.wf.wflib.platform.ids.Ids;

import java.lang.reflect.Method;

/**
 * What a preview samples. {@code settings.noiseRouter()} unwired, {@code randomState.router()} wired; both after
 * lithostitched's router/function wraps. {@code noise} clamped to the dimension height.
 */
public record PreviewSource(String label, long seed, NoiseGeneratorSettings settings, RandomState randomState,
        BiomeSource biomes, NoiseSettings noise, int seaLevel, RegistryAccess registries,
        ResourceKey<Level> dimension, @Nullable AllocationIndex allocation) {

    public static PreviewSource of(ServerLevel level) {
        if (!(level.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator generator)) {
            throw new IllegalStateException(level.dimension().location() + " is not noise-generated");
        }
        NoiseGeneratorSettings settings = generator.generatorSettings().value();
        return new PreviewSource(level.dimension().location().toString(), level.getSeed(), settings,
                level.getChunkSource().randomState(), generator.getBiomeSource(),
                settings.noiseSettings().clampToHeightAccessor(level), generator.getSeaLevel(), level.registryAccess(),
                level.dimension(), AllocationIndexManager.get(level));
    }

    /** {@code NoiseRouterExtension.c2me$getOriginalNoiseRouter}; null: C2ME's density function compiler off. */
    @Nullable
    private static final Method C2ME_ORIGINAL = c2meOriginal();

    @Nullable
    private static Method c2meOriginal() {
        try {
            return NoiseRouter.class.getMethod("c2me$getOriginalNoiseRouter");
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    /** Wired router. C2ME-compiled functions: {@code codec()} throws, tree inaccessible => its pre-compile router. */
    NoiseRouter router() {
        NoiseRouter router = randomState.router();
        if (C2ME_ORIGINAL == null) {
            return router;
        }
        try {
            NoiseRouter original = (NoiseRouter) C2ME_ORIGINAL.invoke(router);
            return original != null ? original : router;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("c2me original router: " + e, e);
        }
    }

    public int cellWidth() {
        return noise.getCellWidth();
    }

    /** A registry function as this world reads it, noises unwired. */
    DensityFunction onSphere(DensityFunction function) {
        return com.wf.wflib.world.api.PlanetShapes.onSphere(randomState, function);
    }

    /** {@code RandomState}'s private noise wiring, for registry functions outside the router. */
    DensityFunction.Visitor wiring() {
        boolean legacy = settings.useLegacyRandomSource();
        return new DensityFunction.Visitor() {
            @Override
            public DensityFunction apply(DensityFunction df) {
                if (df instanceof BlendedNoise b) {
                    return b.withNewRandom(legacy ? new LegacyRandomSource(seed)
                            : randomState.random.fromHashOf(Ids.withDefaultNamespace("terrain")));
                }
                if (df instanceof DensityFunctions.EndIslandDensityFunction) {
                    return new DensityFunctions.EndIslandDensityFunction(seed);
                }
                return df;
            }

            @Override
            public DensityFunction.NoiseHolder visitNoise(DensityFunction.NoiseHolder holder) {
                var data = holder.noiseData();
                if (legacy) {
                    if (data.is(Noises.TEMPERATURE)) {
                        return new DensityFunction.NoiseHolder(data, NormalNoise.createLegacyNetherBiome(
                                new LegacyRandomSource(seed), new NormalNoise.NoiseParameters(-7, 1.0, 1.0)));
                    }
                    if (data.is(Noises.VEGETATION)) {
                        return new DensityFunction.NoiseHolder(data, NormalNoise.createLegacyNetherBiome(
                                new LegacyRandomSource(seed + 1L), new NormalNoise.NoiseParameters(-7, 1.0, 1.0)));
                    }
                    if (data.is(Noises.SHIFT)) {
                        return new DensityFunction.NoiseHolder(data, NormalNoise.create(
                                randomState.random.fromHashOf(Noises.SHIFT.location()),
                                new NormalNoise.NoiseParameters(0, 0.0)));
                    }
                }
                var key = data.unwrapKey().orElseThrow(() -> new IllegalStateException("inline noise " + data));
                return new DensityFunction.NoiseHolder(data, randomState.getOrCreateNoise(key));
            }
        };
    }
}
