package com.wf.wflib.world.gen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.ToIntFunction;
import com.wf.wflib.world.api.Dj;
import com.wf.wflib.world.api.GoFmt;

/** Go pack.go + build.Assemble + readme.go: the generated datapack in memory, path -> bytes. */
public final class WfPack {

    /** 1.21.1 data pack format; range mirrors lithosphere's permissive mcmeta. */
    static final int PACK_FORMAT = 48;
    static final int[] SUPPORTED_FORMATS = { 48, 900 };
    /** Pack-root copy of the config (not read by MC): the in-game viewer's source of settings. */
    public static final String CONFIG_FILE = "wfworld.json";

    public final WfConfig cfg;
    public final Fields fields;
    public final Map<String, byte[]> files = new TreeMap<>();

    private WfPack(WfConfig cfg, Fields fields) {
        this.cfg = cfg;
        this.fields = fields;
    }

    public Layout layout() {
        return fields.layout;
    }

    void put(String path, JsonElement v) {
        files.put(path, (WfConfig.GSON.toJson(v) + "\n").getBytes(StandardCharsets.UTF_8));
    }

    /** Every density function, noise, modifier, injector, override and the resource allocation; roads separate. */
    public static WfPack build(WfConfig c, @Nullable Layout layout, ToIntFunction<String> firstOctave,
            Overrides.RefData ref) {
        Fields f = Fields.build(c, layout != null ? layout : Layout.place(c), firstOctave);
        WfPack p = new WfPack(c, f);
        String ns = c.namespace;
        JsonArray formats = new JsonArray();
        for (int v : SUPPORTED_FORMATS) {
            formats.add(v);
        }
        p.put("pack.mcmeta", Dj.obj("pack", Dj.obj("pack_format", PACK_FORMAT, "supported_formats", formats,
                "description", c.packDescription)));
        f.functions.forEach((path, fn) -> p.put("data/" + ns + "/worldgen/density_function/" + path + ".json", fn));
        (c.isPlanet() ? Fields.planetNoises(Fields.packNoises()) : Fields.packNoises()).forEach((name, d) -> {
            if (c.naturalRelief == 0 && (name.equals("ranges") || name.equals("spurs"))) {
                return;
            }
            JsonArray amps = new JsonArray();
            for (double a : d.amplitudes()) {
                amps.add(a);
            }
            p.put("data/" + ns + "/worldgen/noise/" + name + ".json", Dj.obj("firstOctave", d.firstOctave(),
                    "amplitudes", amps));
        });
        Modifiers.worldgen(f).forEach((name, m) -> {
            if (!c.isPlanet() || !m.getAsJsonObject().get("type").getAsString().equals(Modifiers.WRAP_ROUTER)) {
                p.put("data/" + ns + "/lithostitched/worldgen_modifier/" + name + ".json", m);
            }
        });
        Modifiers.injectors(f).forEach((name, inj) -> p.put("data/" + ns + "/lithostitched/biome_injector/" + name +
                ".json", inj));
        Map<String, JsonElement> lithosphere = Overrides.lithosphere(c, ref);
        if (c.isPlanet()) {
            Modifiers.bake(f, lithosphere.get(Overrides.NOISE_SETTINGS_PATH).getAsJsonObject());
        }
        lithosphere.forEach(p::put);
        Overrides.structures(c, ref).forEach(p::put);
        if (c.relative()) {
            p.put("data/" + ns + "/wflib/rock_layers/" + RockGen.ROCK_LAYERS_NAME + ".json", RockGen.json(c));
        }
        if (!c.resources.isEmpty()) {
            p.put("data/" + ns + "/wflib/resource_allocation/main.json", ResourcesGen.json(c, f.layout));
        }
        if (!c.spawns().isEmpty()) {
            p.put("data/" + ns + "/wflib/spawn_areas/main.json", Dj.obj("areas", WfConfig.GSON.toJsonTree(c.spawns)));
        }
        return p;
    }

    /** Roads, layout.json, README.md, config copy. roads.json: full record; data/: geometry wflib re-solves. */
    public void assemble(@Nullable RoadRouter.Network net) {
        String ns = cfg.namespace;
        if (cfg.roads && net != null) {
            put("roads.json", net.json(cfg.seaLevel));
            put("data/" + ns + "/wflib/road_network/main.json", net.datapackJson("minecraft:overworld",
                    cfg.seaLevel));
        }
        put("layout.json", layoutJson());
        files.put("README.md", readme(net).getBytes(StandardCharsets.UTF_8));
        files.put(CONFIG_FILE, (cfg.json() + "\n").getBytes(StandardCharsets.UTF_8));
    }

    private static JsonArray discs(List<Layout.Disc> ds) {
        JsonArray out = new JsonArray();
        for (Layout.Disc d : ds) {
            JsonArray a = new JsonArray();
            a.add(d.x());
            a.add(d.z());
            a.add(d.r());
            out.add(a);
        }
        return out;
    }

    /** What was generated, for reference. */
    public JsonObject layoutJson() {
        JsonArray conts = new JsonArray();
        for (Layout.Continent ct : layout().continents) {
            conts.add(Dj.obj("index", ct.index(), "x", ct.x(), "z", ct.z(), "radius", ct.radius(), "lobes",
                    discs(ct.lobes()), "bites", discs(ct.bites()), "islands", discs(ct.islands())));
        }
        return Dj.obj("config", cfg.toJsonTree(), "continents", conts, "separation_achieved", layout().relaxed);
    }

    private String readme(@Nullable RoadRouter.Network net) {
        WfConfig c = cfg;
        String ns = c.namespace;
        StringBuilder b = new StringBuilder();
        java.util.function.Consumer<String> w = s -> b.append(s).append('\n');
        w.accept("# " + ns + " worldgen\n");
        w.accept("Generated by `wfworld build` — do not hand-edit; regenerate instead.\n");
        w.accept("## Requirements\n");
        w.accept("- Minecraft **1.21.1**, NeoForge");
        w.accept("- **Lithostitched** >= 1.7.13");
        w.accept("- **Lithosphere** >= 1.8.1");
        w.accept("- **wflib**: `wflib:continent_skeleton`, `wflib:distance` density functions");
        w.accept("- Level seed **" + c.worldSeed + "**: terrain parity and road routing assume it\n");
        w.accept("## This world\n");
        w.accept("- Land zone: **" + RoadRouter.comma(c.size) + " blocks across**, " + c.zoneShape + " (half-width " +
                RoadRouter.comma(c.zoneRadius()) + ", centred on 0,0)");
        w.accept("- Continents: **" + c.continents + "**");
        w.accept("- Layout seed: `" + c.layoutSeed + "`");
        w.accept("- Land fraction: " + GoFmt.f(c.landFraction * 100, 0) + "% of the zone\n");
        w.accept("Latitude runs along **Z**: equator at `z = 0`, poles at `z = ±" + RoadRouter.comma(c.zoneRadius()) +
                "`.\n");
        w.accept("### Continents\n");
        w.accept("| # | centre X | centre Z | radius | lobes | bites | islands | centre latitude |");
        w.accept("|---|---------:|---------:|-------:|---:|---:|---:|----------------:|");
        for (Layout.Continent ct : layout().continents) {
            w.accept("| " + ct.index() + " | " + RoadRouter.comma(ct.x()) + " | " + RoadRouter.comma(ct.z()) + " | " +
                    RoadRouter.comma(ct.radius()) + " | " + ct.lobes().size() + " | " + ct.bites().size() + " | " +
                    ct.islands().size() + " | " + GoFmt.f(Math.min(1, Math.abs(ct.z()) / c.zoneRadius()), 2) + " |");
        }
        if (layout().relaxed < c.minSeparation - 1e-9) {
            w.accept("\n> min_separation " + GoFmt.g(c.minSeparation) + " not satisfiable; packing settled at " +
                    GoFmt.f(layout().relaxed, 2) + ".");
        }
        double[] edges = Climate.bandEdges(c.bands);
        w.accept("\n### Climate bands (|z| from the equator)\n");
        w.accept("| band | temperature | moisture | from | to | thickness |");
        w.accept("|---|---|---:|---:|---:|---:|");
        for (int i = 0; i < c.bands.size(); i++) {
            WfConfig.Band bd = c.bands.get(i);
            double lo = edges[i] * c.zoneRadius(), hi = edges[i + 1] * c.zoneRadius();
            w.accept("| " + bd.name + " | " + bd.temperature + " | " + GoFmt.f(bd.moisture, 2) + " | " +
                    RoadRouter.comma(lo) + " | " + RoadRouter.comma(hi) + " | " + RoadRouter.comma(hi - lo) + " |");
        }
        if (net != null && !net.links.isEmpty()) {
            w.accept("\n### Roads\n");
            net.summary().forEach(line -> w.accept("- " + line));
            w.accept("\nRasterised by **wflib** from `data/" + ns + "/wflib/road_network/main.json`; road classes " +
                    "at `data/<ns>/wflib/road_type/`.");
        }
        if (!c.resources.isEmpty()) {
            w.accept("\n### Resources\n");
            w.accept("`data/" + ns + "/wflib/resource_allocation/main.json`, read by **wflib**.\n");
            for (JsonObject r : c.resources.rules == null ? List.<JsonObject>of() : c.resources.rules) {
                w.accept("- " + ResourcesGen.ruleLabel(r));
            }
        }
        if (!c.spawns().isEmpty()) {
            w.accept("\n### Spawn areas\n");
            w.accept("`data/" + ns + "/wflib/spawn_areas/main.json`, read by **wflib**.\n");
            for (WfConfig.SpawnArea a : c.spawns) {
                w.accept("- " + a.x + ", " + a.z + ", radius " + a.radius);
            }
        }
        w.accept("\n### Relief\n");
        boolean changed = false;
        Object[][] knobs = { { "mountain_amplitude", c.mountainAmplitude, 1.0 },
                { "mountain_coverage", c.mountainCoverage, 1.0 },
                { "natural_relief", c.naturalRelief, 0.0 }, { "cliff_amplitude", c.cliffAmplitude, 1.0 },
                { "land_relief", c.landRelief, 1.0 }, { "land_height", c.landHeight, 0.0 },
                { "sea_level", (double) c.seaLevel, Relief.STOCK_SEA_LEVEL_Y }, { "ocean_depth", c.oceanDepth, 0.0 } };
        for (Object[] k : knobs) {
            double v = (double) k[1], def = (double) k[2];
            if (Math.abs(v - def) > 1e-9) {
                if (!changed) {
                    w.accept("| knob | value |\n|---|---:|");
                }
                changed = true;
                w.accept("| `" + k[0] + "` | " + GoFmt.g(v) + " |");
            }
        }
        if (!changed) {
            w.accept("Stock lithosphere.");
        }
        if (c.relative()) {
            w.accept("\nDeeprock (`wflib:deeprock`) below max(y" + c.deeprockFloor + ", surface − " + c.deeprockDepth +
                    "), deepslate below max(y" + RockGen.DEEPSLATE_FLOOR_Y + ", surface − " + c.deepslateDepth + "), " +
                    RockGen.DEEPROCK_BLEND + "-block dither under each; surface = `" + ns + ":" + RockGen.SURFACE_PATH +
                    "`. GT vein heights remapped onto these layers. Layers: `data/" + ns + "/wflib/rock_layers/" +
                    RockGen.ROCK_LAYERS_NAME + ".json`, read by **wflib**.");
        } else if (c.deeprockFloor != null) {
            int lo = c.deeprockFloor - RockGen.DEEPROCK_BLEND;
            w.accept("\nDeeprock (`wflib:deeprock`) below y" + lo + ", blended over y" + lo + ".." + c.deeprockFloor +
                    ".");
        }
        if (!c.vanillaStructures) {
            w.accept("\nVanilla structure sets emptied (strongholds included).");
        }
        w.accept("\n## Published density functions\n");
        w.accept("| ID | Meaning |\n|---|---|");
        w.accept("| `" + ns + ":landmask` | > 0.142 land, < 0.092 ocean |");
        w.accept("| `" + ns + ":latitude` | 0 equator, 1 poles |");
        w.accept("| `" + ns + ":zone_distance` | " + c.zoneShape + " distance from centre / zone half-width |");
        w.accept("| `" + ns + ":continent/<n>` | per-continent mask |");
        w.accept("| `" + ns + ":temperature` | latitude temperature parameter |");
        w.accept("| `" + ns + ":moisture` | latitude moisture parameter |");
        if (c.relative()) {
            w.accept("| `" + ns + ":" + RockGen.SURFACE_PATH + "` | terrain surface y, caves ignored |");
        }
        w.accept("\nWorldgen datapacks only affect newly generated chunks: enable at world creation.");
        return b.toString();
    }
}
