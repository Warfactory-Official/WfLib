package com.wf.wflib.world.alloc;

import com.wf.wflib.world.WorldSystem;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.registries.DataPackRegistryEvent;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;


import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;
import com.wf.wflib.world.api.AllocationExtension;
import com.wf.wflib.world.api.AllocationExtensions;
import com.wf.wflib.world.api.AllocationSystem;
import com.wf.wflib.world.api.AllocationSystems;

/**
 * Where resources belong, as authored in {@code worldgen-workspace} and written to
 * {@code data/<ns>/wflib/resource_allocation/<id>.json}. Server-only datapack registry: frozen with the level's
 * registry access => safe from generator threads.
 *
 * <p>Rule density at a point: {@code m = base}; per layer in order {@code m = lerp(m, weight, zone(x, z))}; richness
 * likewise from {@code richness} over layers that set one. Weight rules on one target multiply; assign rules and
 * paint decide system cells before the stock roll (paint > assign > weight).
 *
 * <p>{@code continents}: one density function per landmass, highest value owns the point; {@code count} rules spread
 * their cells evenly over them.
 */
public record ResourceAllocation(ResourceKey<Level> dimension, Map<String, Zone> zones, List<Rule> rules,
        List<Paint> paint, Map<String, Integer> grids, List<AnomalyCaveSpec> anomalyCaves,
        Map<String, List<JsonElement>> extensions, List<ResourceLocation> continents) {

    public static final ResourceKey<Registry<ResourceAllocation>> REGISTRY =
            ResourceKey.createRegistryKey(WorldSystem.id("resource_allocation"));

    private static final MapCodec<Map<String, List<JsonElement>>> EXTENSIONS = extensionsCodec();

    public static final Codec<ResourceAllocation> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceKey.codec(Registries.DIMENSION).optionalFieldOf("dimension", Level.OVERWORLD)
                    .forGetter(ResourceAllocation::dimension),
            Zone.TABLE.optionalFieldOf("zones", Map.of()).forGetter(ResourceAllocation::zones),
            Rule.CODEC.listOf().optionalFieldOf("rules", List.of()).forGetter(ResourceAllocation::rules),
            Paint.CODEC.listOf().optionalFieldOf("paint", List.of()).forGetter(ResourceAllocation::paint),
            Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("grids", Map.of())
                    .forGetter(ResourceAllocation::grids),
            AnomalyCaveSpec.CODEC.listOf().optionalFieldOf("anomaly_caves", List.of())
                    .forGetter(ResourceAllocation::anomalyCaves),
            EXTENSIONS.forGetter(ResourceAllocation::extensions),
            ResourceLocation.CODEC.listOf().optionalFieldOf("continents", List.of())
                    .forGetter(ResourceAllocation::continents))
            .apply(i, ResourceAllocation::new));

    /** {@link AllocationExtension} keys present, entries as JSON. */
    private static MapCodec<Map<String, List<JsonElement>>> extensionsCodec() {
        return new MapCodec<>() {
            @Override
            public <T> Stream<T> keys(DynamicOps<T> ops) {
                return AllocationExtensions.all().stream().map(e -> ops.createString(e.key()));
            }

            @Override
            public <T> DataResult<Map<String, List<JsonElement>>> decode(DynamicOps<T> ops, MapLike<T> input) {
                Map<String, List<JsonElement>> out = new LinkedHashMap<>();
                for (AllocationExtension<?> e : AllocationExtensions.all()) {
                    T v = input.get(e.key());
                    if (v == null) {
                        continue;
                    }
                    JsonElement j = ops.convertTo(JsonOps.INSTANCE, v);
                    if (!(j instanceof JsonArray a)) {
                        return DataResult.error(() -> e.key() + ": not a list");
                    }
                    List<JsonElement> l = new ArrayList<>();
                    a.forEach(l::add);
                    out.put(e.key(), l);
                }
                return DataResult.success(out);
            }

            @Override
            public <T> RecordBuilder<T> encode(Map<String, List<JsonElement>> input, DynamicOps<T> ops,
                    RecordBuilder<T> prefix) {
                input.forEach((k, l) -> {
                    JsonArray a = new JsonArray();
                    l.forEach(a::add);
                    prefix.add(k, JsonOps.INSTANCE.convertTo(ops, a));
                });
                return prefix;
            }
        };
    }

    public static void register(DataPackRegistryEvent.NewRegistry event) {
        event.dataPackRegistry(REGISTRY, CODEC);
    }

    /** {@code richness} absent => layer leaves richness alone. */
    public record Layer(String zone, double weight, Optional<Double> richness) {

        public static final Codec<Layer> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("zone").forGetter(Layer::zone),
                Codec.DOUBLE.fieldOf("weight").forGetter(Layer::weight),
                Codec.DOUBLE.optionalFieldOf("richness").forGetter(Layer::richness))
                .apply(i, Layer::new));
    }

    /**
     * {@code assign}: density = probability a system cell is held by this rule (earlier rules first); target by
     * cumulative {@code shares} against the {@code select} zone's value, or a hash when absent. Target {@code *}
     * (weight only) = every target of the system. {@code known} ({@code assign} only): picks form map sites, each known
     * to every player with this chance; absent => no sites. {@code count} ({@code assign}, exclusive system): exactly
     * this many cells inside {@code zone_distance} where density > 0, {@code spacing} blocks apart, instead of the
     * density draw; each cell its own site, {@code round(known * count)} of them known.
     */
    public record Rule(AllocationSystem system, List<String> targets, boolean assign, double base, double richness,
            List<Layer> layers, Optional<List<Double>> shares, Optional<String> select, Optional<Double> known,
            Optional<Integer> count, Optional<Double> spacing) {

        public static final Codec<Rule> CODEC = RecordCodecBuilder.create(i -> i.group(
                AllocationSystems.CODEC.fieldOf("system").forGetter(Rule::system),
                Codec.STRING.listOf().fieldOf("targets").forGetter(Rule::targets),
                Codec.STRING.validate(m -> m.equals("weight") || m.equals("assign") ? DataResult.success(m)
                        : DataResult.error(() -> "mode " + m + ", expected weight or assign"))
                        .optionalFieldOf("mode", "weight").forGetter(r -> r.assign() ? "assign" : "weight"),
                Codec.DOUBLE.optionalFieldOf("base", 1.0).forGetter(Rule::base),
                Codec.DOUBLE.optionalFieldOf("richness", 1.0).forGetter(Rule::richness),
                Layer.CODEC.listOf().optionalFieldOf("layers", List.of()).forGetter(Rule::layers),
                Codec.DOUBLE.listOf().optionalFieldOf("shares").forGetter(Rule::shares),
                Codec.STRING.optionalFieldOf("select").forGetter(Rule::select),
                Codec.doubleRange(0.0, 1.0).optionalFieldOf("known").forGetter(Rule::known),
                Codec.intRange(1, 10_000).optionalFieldOf("count").forGetter(Rule::count),
                Codec.doubleRange(0.0, 1.0e8).optionalFieldOf("spacing").forGetter(Rule::spacing))
                .apply(i, (system, targets, mode, base, richness, layers, shares, select, known, count, spacing) ->
                        new Rule(system, targets, mode.equals("assign"), base, richness, layers, shares, select,
                                known, count, spacing)));
    }

    /**
     * Hand-assigned chunks; target "" => cell forced empty. Exclusive systems: one paint per cell, last wins.
     * {@code known} absent => no map site.
     */
    public record Paint(AllocationSystem system, String target, double richness, List<List<Integer>> chunks,
            Optional<Boolean> known) {

        public static final Codec<Paint> CODEC = RecordCodecBuilder.create(i -> i.group(
                AllocationSystems.CODEC.fieldOf("system").forGetter(Paint::system),
                Codec.STRING.optionalFieldOf("target", "").forGetter(Paint::target),
                Codec.DOUBLE.optionalFieldOf("richness", 1.0).forGetter(Paint::richness),
                Codec.INT.listOf(2, 2).listOf().fieldOf("chunks").forGetter(Paint::chunks),
                Codec.BOOL.optionalFieldOf("known").forGetter(Paint::known))
                .apply(i, Paint::new));
    }

    /**
     * WFLib cave anomaly fields, a fixed allotment: exactly {@code count} fields on {@code zone} (>= 0.5) land of the
     * rectangle, at least {@code spacing} blocks apart, sharing exactly {@code artefacts} artefacts by tier
     * ({@code tierShare}); {@code tiers} = relative field counts per tier 1-4.
     */
    public record AnomalyCaveSpec(int minX, int minZ, int maxX, int maxZ, int count, int artefacts,
            List<Double> tiers, List<Double> tierShare, double spacing, Optional<String> zone) {

        public static final Codec<AnomalyCaveSpec> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("min_x").forGetter(AnomalyCaveSpec::minX),
                Codec.INT.fieldOf("min_z").forGetter(AnomalyCaveSpec::minZ),
                Codec.INT.fieldOf("max_x").forGetter(AnomalyCaveSpec::maxX),
                Codec.INT.fieldOf("max_z").forGetter(AnomalyCaveSpec::maxZ),
                Codec.INT.fieldOf("count").forGetter(AnomalyCaveSpec::count),
                Codec.INT.fieldOf("artefacts").forGetter(AnomalyCaveSpec::artefacts),
                Codec.DOUBLE.listOf(4, 4).optionalFieldOf("tiers", List.of(0.4, 0.3, 0.2, 0.1))
                        .forGetter(AnomalyCaveSpec::tiers),
                Codec.DOUBLE.listOf(4, 4).optionalFieldOf("tier_share", List.of(1.0, 2.0, 3.0, 4.0))
                        .forGetter(AnomalyCaveSpec::tierShare),
                Codec.DOUBLE.optionalFieldOf("spacing", 0.0).forGetter(AnomalyCaveSpec::spacing),
                Codec.STRING.optionalFieldOf("zone").forGetter(AnomalyCaveSpec::zone))
                .apply(i, AnomalyCaveSpec::new));
    }
}
