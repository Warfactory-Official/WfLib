package com.wf.wflib.world.gen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.wf.wflib.world.api.Dj;

/** Go biomes.go: lithostitched worldgen modifiers + biome injectors. */
final class Modifiers {

    private Modifiers() {}

    private record BandBiome(String name, double lo, double hi, String biome) {}

    /** Biome replacing a bogus river in that temperature band. */
    private static final List<BandBiome> BAND_BIOMES = List.of(
            new BandBiome("frozen", -1.00, -0.45, "minecraft:snowy_plains"),
            new BandBiome("cold", -0.45, -0.15, "minecraft:plains"),
            new BandBiome("temperate", -0.15, 0.20, "minecraft:forest"),
            new BandBiome("warm", 0.20, 0.55, "minecraft:savanna"),
            new BandBiome("hot", 0.55, 1.01, "minecraft:desert"));

    /** 0 inside a channel, 1 outside; same noise as lithosphere's river_mask. */
    private static JsonObject riverGate() {
        return Dj.spline(Dj.abs(Dj.noise("lithosphere:rivers", 0.7)), Dj.pts(new double[] { 0.000, 0.0, 0.0 },
                new double[] { 0.020, 0.0, 0.0 }, new double[] { 0.030, 1.0, 0.0 }, new double[] { 1.000, 1.0, 0.0 }));
    }

    /** Hard -1/+1: lithosphere's own variation split. */
    private static JsonObject variationSign() {
        return Dj.spline(Dj.noise("lithosphere:biome_variation", 1.0), Dj.pts(new double[] { -0.00001, -1.0, 0.0 },
                new double[] { 0.00001, 1.0, 0.0 }));
    }

    private static JsonObject wrapDF(int priority, String target, JsonElement wrapper) {
        return Dj.obj("type", "lithostitched:wrap_density_function", "priority", priority, "target_function", target,
                "wrapper_function", wrapper);
    }

    private static JsonObject wrapRouter(String target, Object wrapper) {
        return Dj.obj("type", WRAP_ROUTER, "priority", 1000, "dimension", "minecraft:overworld",
                "target", target, "wrapper_function", wrapper);
    }

    static final String WRAP_ROUTER = "lithostitched:wrap_noise_router";

    /**
     * Router wraps written into {@code noise_router}: lithostitched applies them as the level's noises are wired, when a
     * planet's generator has put its router on the sphere already, so theirs would stay flat.
     */
    static void bake(Fields f, JsonObject noiseSettings) {
        JsonObject router = noiseSettings.getAsJsonObject("noise_router");
        for (JsonElement m : worldgen(f).values()) {
            JsonObject mod = m.getAsJsonObject();
            if (mod.get("type").getAsString().equals(WRAP_ROUTER)) {
                String target = mod.get("target").getAsString();
                router.add(target, unmarked(mod.get("wrapper_function"), router.get(target)));
            }
        }
    }

    private static JsonElement unmarked(JsonElement wrapper, JsonElement original) {
        if (wrapper instanceof JsonArray a) {
            JsonArray out = new JsonArray();
            a.forEach(e -> out.add(unmarked(e, original)));
            return out;
        }
        if (!(wrapper instanceof JsonObject o)) {
            return wrapper;
        }
        if (o.equals(Dj.marker())) {
            return original;
        }
        JsonObject out = new JsonObject();
        o.entrySet().forEach(e -> out.add(e.getKey(), unmarked(e.getValue(), original)));
        return out;
    }

    /** Registry wraps freeze references at application time => priorities order them, continents first. */
    static Map<String, JsonElement> worldgen(Fields f) {
        WfConfig c = f.cfg;
        Map<String, JsonElement> mods = new LinkedHashMap<>();
        mods.put("continents", wrapDF(100, Fields.LITHO_CONTINENTS, f.continents));
        // Full replacement: no marker, original noise discarded.
        mods.put("temperature", wrapRouter("temperature", f.ref("temperature")));
        mods.put("vegetation", wrapRouter("vegetation", f.ref("moisture")));
        mods.put("no_mushroom_fields", wrapRouter("continents", Dj.max(Dj.marker(), Fields.MUSHROOM_FLOOR)));
        mods.putAll(Relief.modifiers(c));
        // weirdness = gate * (ridges + sign * floor): 0 exactly in a channel, lifted off zero elsewhere.
        if (c.ridgesFloor > 0) {
            JsonObject lifted = Dj.add(Dj.marker(), Dj.mul(variationSign(), c.ridgesFloor));
            mods.put("ridges_floor", wrapDF(150, "minecraft:overworld/ridges", Dj.clamp(Dj.mul(riverGate(), lifted),
                    -1.0, 1.0)));
        }
        // erosion = target + gate * (erosion - target): addValleys lists river only for erosion bands 2-5.
        if (c.riverErosion != null) {
            double t = c.riverErosion;
            mods.put("river_erosion", wrapRouter("erosion", Dj.clamp(Dj.add(t, Dj.mul(riverGate(),
                    Dj.add(Dj.marker(), -t))), -1.0, 1.0)));
        }
        return mods;
    }

    private static JsonObject rng(@Nullable Double lo, @Nullable Double hi) {
        JsonObject out = new JsonObject();
        if (lo != null) {
            out.addProperty("min_inclusive", lo);
        }
        if (hi != null) {
            out.addProperty("max_inclusive", hi);
        }
        return out;
    }

    /** Off unless river_injectors; ~17% of worldgen CPU and redundant with ridges_floor. */
    static Map<String, JsonElement> injectors(Fields f) {
        WfConfig c = f.cfg;
        String ns = c.namespace;
        Map<String, JsonElement> inj = new LinkedHashMap<>();
        if (!c.riverInjectors) {
            return inj;
        }
        for (BandBiome b : BAND_BIOMES) {
            JsonArray targets = new JsonArray();
            targets.add("minecraft:river");
            targets.add("minecraft:frozen_river");
            inj.put("river_cleanup_" + b.name, Dj.obj("type", "lithostitched:replace_partially", "dimension",
                    "minecraft:overworld", "priority", 900, "targets", targets, "replacement", b.biome,
                    "parameters", Dj.obj("lithosphere:river_mask", rng(c.riverWidth, null),
                            ns + ":temperature", rng(b.lo, b.hi))));
        }
        inj.put("river_place", Dj.obj("type", "lithostitched:force_placement", "dimension", "minecraft:overworld",
                "priority", 1000, "biome", "minecraft:river", "parameters", Dj.obj(
                        "lithosphere:river_mask", rng(null, c.riverWidth),
                        ns + ":landmask", rng(0.18, null),
                        "depth", rng(null, 0.2))));
        inj.put("river_freeze", Dj.obj("type", "lithostitched:replace_partially", "dimension", "minecraft:overworld",
                "priority", 1100, "targets", "minecraft:river", "replacement", "minecraft:frozen_river",
                "parameters", Dj.obj(ns + ":temperature", rng(null, c.riverFreezeTemp))));
        return inj;
    }
}
