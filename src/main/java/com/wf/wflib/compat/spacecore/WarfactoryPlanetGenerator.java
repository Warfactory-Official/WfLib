package com.wf.wflib.compat.spacecore;

import com.golem.spacecore.api.land.LandLock;
import com.golem.spacecore.planet.world.PlanetGeometry;
import com.golem.spacecore.planet.world.PlanetSettings;
import com.golem.spacecore.planet.world.gen.CubePlanetChunkGenerator;
import com.golem.spacecore.planet.world.gen.SphereRemap;
import com.golem.spacecore.space.land.CarriesSystem;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import com.wf.wflib.world.api.PlanetShapes;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderOwner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.StructureSet;

import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * {@code wflib:planet}: the wfworld pack's noise settings on a cube planet. No Space Core recipe => nothing of its
 * designer applies, terrain keeps the pack's own height (a recipe would press everything over y200).
 *
 * <p>Lithostitched rewrites registry functions right before levels are made, after this was read: the settings are put
 * on the sphere when first asked for, and again after {@link #refresh}.
 */
public final class WarfactoryPlanetGenerator extends CubePlanetChunkGenerator implements CarriesSystem,
        LandLock {

    /** {@code standard_system}: the system of Space Core's own world type, unless {@code system} says one. */
    public static final MapCodec<WarfactoryPlanetGenerator> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            BiomeSource.CODEC.fieldOf("biome_source").forGetter(ChunkGenerator::getBiomeSource),
            NoiseGeneratorSettings.CODEC.fieldOf("settings").forGetter(CubePlanetChunkGenerator::originalSettings),
            PlanetSettings.CODEC.fieldOf("planet").forGetter(g -> g.geometry().settings()),
            com.mojang.serialization.Codec.BOOL.optionalFieldOf("standard_system", false).forGetter(g -> false),
            CompoundTag.CODEC.optionalFieldOf("system").forGetter(g -> g.taken ? Optional.empty() : g.system))
            .apply(i, (biomes, settings, planet, standard, system) -> new WarfactoryPlanetGenerator(biomes, settings,
                    new PlanetGeometry(planet), system.or(() -> standard ? StandardSystem.get() : Optional.empty()))));

    private final Optional<CompoundTag> system;
    /** Read by whichever thread writes level.dat. */
    private volatile boolean taken;

    public WarfactoryPlanetGenerator(BiomeSource biomes, Holder<NoiseGeneratorSettings> settings, PlanetGeometry geometry,
            Optional<CompoundTag> system) {
        super(biomes, settings, new OnSphere(settings, geometry), geometry, Optional.empty());
        this.system = system;
    }

    /** For a look at land that no world has: {@code settings} as they are, on the sphere already. */
    static WarfactoryPlanetGenerator preview(BiomeSource biomes, NoiseGeneratorSettings settings, PlanetGeometry geometry) {
        WarfactoryPlanetGenerator g = new WarfactoryPlanetGenerator(biomes, Holder.direct(settings), geometry,
                Optional.empty());
        ((OnSphere) g.generatorSettings()).made = settings;
        return g;
    }

    /** Registry functions changed: read them anew. Before any level of this generator is made. */
    public void refresh() {
        ((OnSphere) generatorSettings()).forget();
    }

    @Override
    public WarfactoryPlanetGenerator withPlanet(PlanetSettings planet) {
        return new WarfactoryPlanetGenerator(biomeSource, originalSettings, new PlanetGeometry(planet), system);
    }

    @Override
    public WarfactoryPlanetGenerator withSystem(Optional<CompoundTag> system) {
        return new WarfactoryPlanetGenerator(biomeSource, originalSettings, geometry, system);
    }

    @Override
    public Optional<CompoundTag> system() {
        return taken ? Optional.empty() : system;
    }

    @Override
    public void systemTaken() {
        taken = true;
    }

    @Override
    public int landRules() {
        return SpaceCoreShape.LAND_RULES;
    }

    @Override
    protected boolean edgeWater() {
        return true;
    }

    @Override
    public Component landLock() {
        return Component.translatable("screen.wflib.planet.land_lock");
    }

    @Override
    public int getSeaLevel() {
        return originalSettings.value().seaLevel();
    }

    @Override
    public ChunkGeneratorStructureState createState(HolderLookup<StructureSet> sets, RandomState random, long seed) {
        PlanetShapes.bind(random, SpaceCoreShape.of(geometry));
        return super.createState(sets, random, seed);
    }

    @Override
    protected MapCodec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    /** The settings with their router on the sphere, made on demand. */
    private static final class OnSphere implements Holder<NoiseGeneratorSettings> {

        private final Holder<NoiseGeneratorSettings> flat;
        private final PlanetGeometry geometry;
        private volatile NoiseGeneratorSettings made;

        OnSphere(Holder<NoiseGeneratorSettings> flat, PlanetGeometry geometry) {
            this.flat = flat;
            this.geometry = geometry;
        }

        void forget() {
            made = null;
        }

        @Override
        public NoiseGeneratorSettings value() {
            NoiseGeneratorSettings v = made;
            if (v == null) {
                synchronized (this) {
                    v = made;
                    if (v == null) {
                        NoiseGeneratorSettings s = flat.value();
                        v = made = with(s, s.noiseRouter().mapAll(new SphereRemap(geometry, null,
                                SpaceCoreShape.LAND_RULES)));
                    }
                }
            }
            return v;
        }

        @Override
        public boolean isBound() {
            return flat.isBound();
        }

        @Override
        public boolean is(ResourceLocation id) {
            return false;
        }

        @Override
        public boolean is(ResourceKey<NoiseGeneratorSettings> key) {
            return false;
        }

        @Override
        public boolean is(Predicate<ResourceKey<NoiseGeneratorSettings>> test) {
            return false;
        }

        @Override
        public boolean is(TagKey<NoiseGeneratorSettings> tag) {
            return false;
        }

        @Override
        @Deprecated
        public boolean is(Holder<NoiseGeneratorSettings> holder) {
            return holder == this;
        }

        @Override
        public Stream<TagKey<NoiseGeneratorSettings>> tags() {
            return Stream.of();
        }

        @Override
        public Either<ResourceKey<NoiseGeneratorSettings>, NoiseGeneratorSettings> unwrap() {
            return Either.right(value());
        }

        @Override
        public Optional<ResourceKey<NoiseGeneratorSettings>> unwrapKey() {
            return Optional.empty();
        }

        @Override
        public Kind kind() {
            return Kind.DIRECT;
        }

        @Override
        public boolean canSerializeIn(HolderOwner<NoiseGeneratorSettings> owner) {
            return true;
        }
    }
}
