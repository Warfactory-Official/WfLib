package com.wf.wflib.world.api;

import com.google.common.collect.MapMaker;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.WorldDimensions;

import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/** Which generators and noise states belong to a planet. Without a {@link Provider} (Space Core absent) every world is flat. */
public final class PlanetShapes {

    public interface Provider {

        /** Null: not a planet. */
        @Nullable
        PlanetShape of(ChunkGenerator generator);

        PlanetShape forFace(int faceSize);

        /** The registered settings behind a planet's own copy. */
        Holder<NoiseGeneratorSettings> settings(NoiseBasedChunkGenerator generator);

        /** The same planet with faces of another size. */
        ChunkGenerator resized(ChunkGenerator generator, int faceSize);

        /** Registry density functions were rewritten since {@code generator} was read. */
        void refresh(ChunkGenerator generator);
    }

    @Nullable
    private static volatile Provider provider;
    /** Functions outside the noise router are wired by RandomState alone, which does not know its generator. */
    private static final Map<RandomState, PlanetShape> BOUND = new MapMaker().weakKeys().makeMap();

    private PlanetShapes() {}

    public static void install(Provider p) {
        provider = p;
    }

    public static boolean available() {
        return provider != null;
    }

    @Nullable
    public static PlanetShape of(ChunkGenerator generator) {
        Provider p = provider;
        return p == null ? null : p.of(generator);
    }

    public static void refresh(ChunkGenerator generator) {
        Provider p = provider;
        if (p != null) {
            p.refresh(generator);
        }
    }

    /** @throws IllegalStateException without Space Core */
    public static PlanetShape forFace(int faceSize) {
        Provider p = provider;
        if (p == null) {
            throw new IllegalStateException("planet worlds need the mod Space Core");
        }
        return p.forFace(faceSize);
    }

    /** A new world's dimensions with the overworld planet at this size. */
    public static WorldDimensions resized(WorldDimensions world, int faceSize) {
        LevelStem stem = world.dimensions().get(LevelStem.OVERWORLD);
        PlanetShape shape = of(stem.generator());
        if (shape == null || shape.faceSize() == faceSize) {
            return world;
        }
        Map<ResourceKey<LevelStem>, LevelStem> all = new HashMap<>(world.dimensions());
        all.put(LevelStem.OVERWORLD, new LevelStem(stem.type(), provider.resized(stem.generator(), faceSize)));
        return new WorldDimensions(all);
    }

    /** As registered: what a pack rewrites. */
    public static Holder<NoiseGeneratorSettings> settings(NoiseBasedChunkGenerator generator) {
        Provider p = provider;
        return p == null ? generator.generatorSettings() : p.settings(generator);
    }

    public static NoiseGeneratorSettings onSphere(PlanetShape shape, NoiseGeneratorSettings s) {
        NoiseRouter r = s.noiseRouter();
        return new NoiseGeneratorSettings(s.noiseSettings(), s.defaultBlock(), s.defaultFluid(), new NoiseRouter(
                shape.onSphere(r.barrierNoise()), shape.onSphere(r.fluidLevelFloodednessNoise()),
                shape.onSphere(r.fluidLevelSpreadNoise()), shape.onSphere(r.lavaNoise()),
                shape.onSphere(r.temperature()), shape.onSphere(r.vegetation()), shape.onSphere(r.continents()),
                shape.onSphere(r.erosion()), shape.onSphere(r.depth()), shape.onSphere(r.ridges()),
                shape.onSphere(r.initialDensityWithoutJaggedness()), shape.onSphere(r.finalDensity()),
                shape.onSphere(r.veinToggle()), shape.onSphere(r.veinRidged()), shape.onSphere(r.veinGap())),
                s.surfaceRule(), s.spawnTarget(), s.seaLevel(), s.disableMobGeneration(), s.aquifersEnabled(),
                s.oreVeinsEnabled(), s.useLegacyRandomSource());
    }

    public static void bind(RandomState randomState, @Nullable PlanetShape shape) {
        if (shape != null) {
            BOUND.put(randomState, shape);
        }
    }

    @Nullable
    public static PlanetShape of(RandomState randomState) {
        return BOUND.get(randomState);
    }

    /** A registry function as the world of {@code randomState} reads it, noises unwired. */
    public static DensityFunction onSphere(RandomState randomState, DensityFunction function) {
        PlanetShape shape = of(randomState);
        return shape == null ? function : shape.onSphere(function);
    }
}
