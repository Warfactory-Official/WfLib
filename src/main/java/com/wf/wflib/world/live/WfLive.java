package com.wf.wflib.world.live;

import com.wf.wflib.world.api.PlanetShape;
import com.wf.wflib.world.api.PlanetShapes;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import com.wf.wflib.world.preview.LithostitchedCompat;
import com.wf.wflib.world.preview.PreviewEngine;
import com.wf.wflib.world.preview.PreviewSource;
import com.wf.wflib.world.api.AllocationIndex;
import com.wf.wflib.world.alloc.ResourceAllocation;
import com.wf.wflib.world.api.AllocationSystem;
import com.wf.wflib.world.api.AllocationSystems;
import com.wf.wflib.world.gen.Climate;
import com.wf.wflib.world.gen.Layout;
import com.wf.wflib.world.gen.ResourcesGen;
import com.wf.wflib.world.gen.PlanetRoads;
import com.wf.wflib.world.gen.RoadRouter;
import com.wf.wflib.world.gen.Relief;
import com.wf.wflib.world.gen.Validate;
import com.wf.wflib.world.gen.WfConfig;
import com.wf.wflib.world.gen.WfPack;

import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.neoforged.neoforge.registries.DataPackRegistriesHooks;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;
import com.wf.wflib.platform.ids.Ids;

/**
 * One config made live: generated pack -> worldgen registries reloaded over the base packs -> engine, allocation.
 * Go {@code app.Engine} equivalents (overview report, roads, rules, zones, chunk window) on top.
 */
public final class WfLive {

    /** Preview and routing grids span this many zone radii (Go app.Extent). */
    public static final double EXTENT = 1.22;
    /** Terrain grid the export routes over (Go build.RoadResolution). */
    public static final int ROAD_RESOLUTION = 288;
    /** Every field read here is 2D; y only feeds 3D ones (Go terrain.SampleY). */
    static final int SAMPLE_Y = 64;
    private static final Set<ResourceKey<? extends Registry<?>>> RELOADED = Set.of(Registries.DENSITY_FUNCTION,
            Registries.NOISE, Registries.NOISE_SETTINGS, com.wf.wflib.world.api.RockLayers.REGISTRY,
            ResourceKey.createRegistryKey(Ids.of("lithostitched", "worldgen_modifier")),
            ResourceKey.createRegistryKey(Ids.of("lithostitched", "biome_injector")),
            ResourceKey.createRegistryKey(Ids.of("lithostitched", "region")));

    /** Terrain half: everything but resources/anomalies. */
    public record Terrain(String key, WfPack pack, RegistryAccess.Frozen registries, NoiseGeneratorSettings settings,
            RandomState randomState, long millis) {}

    public final WfBase base;
    public final WfConfig cfg;
    public final Terrain terrain;
    public final WfPack pack;
    @Nullable
    public final AllocationIndex allocation;
    @Nullable
    public final String allocationError;
    public final PreviewSource source;
    public final PreviewEngine engine;

    private WfLive(WfBase base, WfConfig cfg, Terrain terrain, WfPack pack, @Nullable AllocationIndex allocation,
            @Nullable String allocationError, PreviewSource source, PreviewEngine engine) {
        this.base = base;
        this.cfg = cfg;
        this.terrain = terrain;
        this.pack = pack;
        this.allocation = allocation;
        this.allocationError = allocationError;
        this.source = source;
        this.engine = engine;
    }

    /** Go terrainKey: config minus resources (+ anomalies, which only feed resources). */
    public static String terrainKey(WfConfig c) {
        JsonObject o = c.toJsonTree();
        o.remove("resources");
        o.remove("anomalies");
        o.remove("spawns");
        return o.toString();
    }

    public static Terrain terrain(WfBase base, WfConfig cfg) {
        long started = System.nanoTime();
        WfPack pack = WfPack.build(cfg, null, base::firstOctave, base.ref);
        List<PackResources> stack = new ArrayList<>(base.packs);
        stack.add(new MemoryPack("wfworld_live", pack.files));
        MultiPackResourceManager rm = new MultiPackResourceManager(PackType.SERVER_DATA, stack);
        List<RegistryDataLoader.RegistryData<?>> data = DataPackRegistriesHooks.getDataPackRegistries().stream()
                .filter(d -> RELOADED.contains(d.key())).toList();
        if (data.size() != RELOADED.size()) {
            throw new IllegalStateException("datapack registries missing: want " + RELOADED + ", have "
                    + data.stream().map(RegistryDataLoader.RegistryData::key).toList());
        }
        RegistryAccess.Frozen loaded = RegistryDataLoader.load(rm, base.context, data);
        Map<ResourceKey<? extends Registry<?>>, Registry<?>> all = new LinkedHashMap<>();
        base.context.registries().forEach(e -> all.put(e.key(), e.value()));
        loaded.registries().forEach(e -> all.put(e.key(), e.value()));
        RegistryAccess.Frozen registries = new RegistryAccess.ImmutableRegistryAccess(List.copyOf(all.values()))
                .freeze();
        if (!(base.stem.generator() instanceof NoiseBasedChunkGenerator generator)) {
            throw new IllegalStateException("overworld is not noise-generated ("
                    + base.stem.generator().getClass().getSimpleName() + "): pick a noise world type, e.g. Warfactory");
        }
        var key = PlanetShapes.settings(generator).unwrapKey()
                .orElseThrow(() -> new IllegalStateException("inline noise settings: no registry entry to rebuild"));
        NoiseGeneratorSettings settings = registries.registryOrThrow(Registries.NOISE_SETTINGS).getOrThrow(key);
        // Private registries: wraps stay applied (field views see wrapped functions), no restore.
        LithostitchedCompat compat = new LithostitchedCompat();
        try {
            compat.wrapFunctions(registries);
            settings = compat.wrapRouter(registries, base.dimension(), settings);
            if (cfg.isPlanet()) {
                settings = PlanetShapes.onSphere(cfg.planet(), settings);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("lithostitched emulation: " + e, e);
        }
        RandomState rs = RandomState.create(settings, registries.lookupOrThrow(Registries.NOISE), cfg.worldSeed);
        if (cfg.isPlanet()) {
            PlanetShapes.bind(rs, cfg.planet());
        }
        return new Terrain(terrainKey(cfg), pack, registries, settings, rs, (System.nanoTime() - started) / 1_000_000L);
    }

    /** Resources half over a built terrain; allocation failure is reported, not thrown. */
    public static WfLive build(WfBase base, WfConfig cfg, Terrain t) {
        WfPack pack = t.key().equals(terrainKey(cfg)) && cfg.json().equals(t.pack().cfg.json()) ? t.pack()
                : WfPack.build(cfg, t.pack().layout(), base::firstOctave, base.ref);
        AllocationIndex index = null;
        String error = null;
        try {
            index = allocation(base, cfg, t, pack);
        } catch (RuntimeException e) {
            error = e.getMessage();
        }
        DimensionType type = base.stem.type().value();
        var generator = (NoiseBasedChunkGenerator) base.stem.generator();
        net.minecraft.world.level.biome.BiomeSource biomes = generator.getBiomeSource();
        try {
            biomes = LithostitchedCompat.injectBiomes(t.registries(),
                    net.minecraft.world.level.dimension.LevelStem.OVERWORLD, t.settings(), t.randomState(),
                    cfg.worldSeed, biomes);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("lithostitched biome injectors: " + e, e);
        }
        PreviewSource src = new PreviewSource(base.label + ", seed " + cfg.worldSeed, cfg.worldSeed, t.settings(),
                t.randomState(), biomes, t.settings().noiseSettings().clampToHeightAccessor(
                        LevelHeightAccessor.create(type.minY(), type.height())), t.settings().seaLevel(),
                t.registries(), base.dimension(), index);
        return new WfLive(base, cfg, t, pack, index, error, src, new PreviewEngine(src));
    }

    /** Every other pack's resource_allocation files plus this config's. */
    @Nullable
    private static AllocationIndex allocation(WfBase base, WfConfig cfg, Terrain t, WfPack pack) {
        List<Map.Entry<String, ResourceAllocation>> files = new ArrayList<>();
        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, t.registries());
        String dir = "wflib/resource_allocation";
        for (PackResources p : base.packs) {
            for (String ns : p.getNamespaces(PackType.SERVER_DATA)) {
                p.listResources(PackType.SERVER_DATA, ns, dir, (id, s) -> {
                    if (id.getPath().endsWith(".json")) {
                        try (var in = s.get()) {
                            JsonElement e = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in,
                                    java.nio.charset.StandardCharsets.UTF_8));
                            files.add(Map.entry(id.toString(), ResourceAllocation.CODEC.parse(ops, e).getOrThrow()));
                        } catch (java.io.IOException x) {
                            throw new java.io.UncheckedIOException(x);
                        }
                    }
                });
            }
        }
        if (!cfg.resources.isEmpty()) {
            JsonElement mine = com.google.gson.JsonParser.parseString(new String(pack.files.get("data/" +
                    cfg.namespace + "/wflib/resource_allocation/main.json"), java.nio.charset.StandardCharsets.UTF_8));
            files.add(Map.entry(cfg.namespace + ":main", ResourceAllocation.CODEC.parse(ops, mine).getOrThrow(
                    m -> new IllegalStateException("resource_allocation: " + m))));
        }
        if (files.isEmpty()) {
            return null;
        }
        AllocationIndex index = AllocationIndex.build(cfg.worldSeed, t.randomState(), t.registries(), base.dimension(),
                files, false);
        return index.isEmpty() ? null : index;
    }

    // ---------- grids (Go terrain.Grid) ----------

    /** numpy-linspace axis over [-extent, extent], last forced. */
    public static double[] square(double extent, int n) {
        double[] axis = new double[n];
        double step = 2 * extent / (n - 1);
        for (int i = 0; i < n; i++) {
            axis[i] = i * step - extent;
        }
        axis[n - 1] = extent;
        return axis;
    }

    static double[][] points(double[] xs, double[] zs) {
        int n = xs.length;
        double[] x = new double[n * n], z = new double[n * n];
        for (int r = 0; r < n; r++) {
            for (int c = 0; c < n; c++) {
                x[r * n + c] = xs[c];
                z[r * n + c] = zs[r];
            }
        }
        return new double[][] { x, z };
    }

    /** Go terrain.EvalIDs. */
    public List<String> evalIds() {
        return List.of(cfg.namespace + ":landmask", "router/continents", "lithosphere:topography_final",
                "router/temperature", "router/vegetation", "lithosphere:river_mask");
    }

    /** Go terrain.Eval over an n^2 grid (x == z axes); fields evaluated exactly via the engine. */
    public final class Eval {
        public final int n;
        public final double[] xs, zs;
        public final double[] landmask, continents, topo, temperature, moisture, rivers, height;
        public final boolean[] land;
        public final long millis;

        /** full=false: continents + topography only (routing). */
        Eval(double[] xs, double[] zs, boolean full) {
            long started = System.nanoTime();
            this.n = xs.length;
            this.xs = xs;
            this.zs = zs;
            double[][] p = points(xs, zs);
            List<String> ids = evalIds();
            double[][] f = full ? engine.points(ids, p[0], p[1], SAMPLE_Y)
                    : engine.points(ids.subList(1, 3), p[0], p[1], SAMPLE_Y);
            int at = full ? 0 : -1;
            double[] none = new double[n * n];
            landmask = full ? f[0] : none;
            continents = f[at + 1];
            topo = f[at + 2];
            temperature = full ? f[3] : none;
            moisture = full ? f[4] : none;
            rivers = full ? f[5] : none;
            height = new double[topo.length];
            land = new boolean[topo.length];
            double lift = cfg.lift();
            PlanetShape planet = cfg.isPlanet() ? cfg.planet() : null;
            for (int i = 0; i < topo.length; i++) {
                height[i] = Relief.surfaceY(topo[i]) + lift;
                land[i] = continents[i] >= -0.11 && (cfg.planetFace == null
                        || planet.onFace((int) Math.floor(p[0][i]), (int) Math.floor(p[1][i])));
            }
            millis = (System.nanoTime() - started) / 1_000_000L;
        }

        /** Go terrain.Classify. */
        public byte[] classify() {
            byte[] out = new byte[continents.length];
            for (int i = 0; i < out.length; i++) {
                double c = continents[i];
                if (c < -0.35) {
                    out[i] = 0;
                } else if (c < -0.19) {
                    out[i] = 1;
                } else if (c < -0.11) {
                    out[i] = 2;
                } else {
                    out[i] = (byte) (int) BIOME_INDEX.get(MIDDLE[digitize(temperature[i], TEMP_EDGES)]
                            [digitize(moisture[i], HUMID_EDGES)]);
                    if (rivers[i] <= cfg.riverWidth) {
                        out[i] = (byte) (temperature[i] <= cfg.riverFreezeTemp ? 4 : 3);
                    }
                }
            }
            return out;
        }

        /** Go terrain.HeightStats: {count, median, p95, max, grade, grade95}. */
        public double[] heightStats() {
            double sp = Math.max(Math.abs(xs[1] - xs[0]), 1e-9);
            List<Double> hs = new ArrayList<>(), gs = new ArrayList<>();
            for (int r = 0; r < n; r++) {
                for (int c = 0; c < n; c++) {
                    if (!land[r * n + c]) {
                        continue;
                    }
                    hs.add(height[r * n + c]);
                    final int rr = r, cc = c;
                    double gz = d(r, k -> height[k * n + cc], sp);
                    double gx = d(c, k -> height[rr * n + k], sp);
                    gs.add(Math.hypot(gx, gz));
                }
            }
            if (hs.isEmpty()) {
                return new double[6];
            }
            double[] h = hs.stream().mapToDouble(Double::doubleValue).sorted().toArray();
            double[] g = gs.stream().mapToDouble(Double::doubleValue).sorted().toArray();
            return new double[] { h.length, percentile(h, 50), percentile(h, 95), h[h.length - 1], percentile(g, 50),
                    percentile(g, 95) };
        }

        private double d(int i, java.util.function.IntToDoubleFunction get, double sp) {
            if (i == 0) {
                return (get.applyAsDouble(1) - get.applyAsDouble(0)) / sp;
            }
            if (i == n - 1) {
                return (get.applyAsDouble(n - 1) - get.applyAsDouble(n - 2)) / sp;
            }
            return (get.applyAsDouble(i + 1) - get.applyAsDouble(i - 1)) / (2 * sp);
        }
    }

    public Eval overview(int n) {
        if (cfg.isPlanet()) {
            double[] m = planetView(cfg);
            return window(m[0] - m[2], m[1] - m[2], 2 * m[2] / (n - 1), n);
        }
        double[] a = square(cfg.zoneRadius() * EXTENT, n);
        return new Eval(a, a, true);
    }

    /** {centre x, centre z, half-width} of a square round all six faces. */
    public static double[] planetView(WfConfig cfg) {
        int[] b = cfg.planet().bounds();
        return new double[] { (b[0] + b[2]) / 2.0, (b[1] + b[3]) / 2.0,
                Math.max(b[2] - b[0], b[3] - b[1]) / 2.0 * 1.03 };
    }

    /** n^2 points step apart from (x0, z0) (Go terrain.Window). */
    public Eval window(double x0, double z0, double step, int n) {
        double[] xs = new double[n], zs = new double[n];
        for (int i = 0; i < n; i++) {
            xs[i] = x0 + i * step;
            zs[i] = z0 + i * step;
        }
        return new Eval(xs, zs, true);
    }

    static double percentile(double[] s, double q) {
        double pos = q / 100 * (s.length - 1);
        int lo = (int) Math.floor(pos);
        int hi = Math.min(lo + 1, s.length - 1);
        return s[lo] + (s[hi] - s[lo]) * (pos - lo);
    }

    /** Biome classes, index = class id: name, colour (Go terrain.Biomes). */
    public static final String[][] BIOMES = { { "deep ocean", "#0d2b45" }, { "ocean", "#1c4966" },
            { "beach", "#f2e9c0" }, { "river", "#3da1e0" }, { "frozen river", "#a9d6e5" },
            { "snowy plains", "#ffffff" }, { "snowy taiga", "#cfe0dd" }, { "taiga", "#2e5c54" },
            { "old growth taiga", "#24493f" }, { "plains", "#8db360" }, { "flower forest", "#a8c66c" },
            { "forest", "#4d8c2e" }, { "birch forest", "#7fb069" }, { "dark forest", "#2f5233" },
            { "savanna", "#c2b280" }, { "jungle", "#1a4314" }, { "desert", "#e6c875" } };
    private static final Map<String, Integer> BIOME_INDEX = new HashMap<>();

    static {
        for (int i = 0; i < BIOMES.length; i++) {
            BIOME_INDEX.put(BIOMES[i][0], i);
        }
    }

    private static final String[][] MIDDLE = {
            { "snowy plains", "snowy plains", "snowy plains", "snowy taiga", "taiga" },
            { "plains", "plains", "forest", "taiga", "old growth taiga" },
            { "flower forest", "plains", "forest", "birch forest", "dark forest" },
            { "savanna", "savanna", "forest", "jungle", "jungle" },
            { "desert", "desert", "desert", "desert", "desert" } };
    public static final double[] TEMP_EDGES = { -0.45, -0.15, 0.20, 0.55 };
    private static final double[] HUMID_EDGES = { -0.35, -0.10, 0.10, 0.30 };

    private static int digitize(double v, double[] edges) {
        int i = 0;
        while (i < edges.length && v >= edges[i]) {
            i++;
        }
        return i;
    }

    /** Go roadKey: everything but climate, rivers and resources. */
    public static String roadKey(WfConfig c) {
        JsonObject o = c.toJsonTree();
        for (String k : List.of("bands", "temperature", "moisture", "temp_dither", "moist_dither", "dither_wavelength",
                "orographic", "river_width", "river_freeze_temp", "ridges_floor", "river_erosion", "river_injectors",
                "resources", "anomalies", "spawns")) {
            o.remove(k);
        }
        return o.toString();
    }

    /** Network over the export's routing grid (Go World.Network at RoadResolution). */
    public RoadRouter.Network roads() {
        if (cfg.roads && cfg.isPlanet()) {
            return planetRoads();
        }
        if (!cfg.roads) {
            return RoadRouter.build(cfg, new double[0], new double[0], new boolean[0]);
        }
        double[] a = square(cfg.zoneRadius() * EXTENT, ROAD_RESOLUTION);
        Eval e = new Eval(a, a, false);
        return RoadRouter.build(cfg, e.xs, e.height, e.land);
    }

    private RoadRouter.Network planetRoads() {
        PlanetRoads.Lattice g = new PlanetRoads.Lattice(cfg.planet());
        double[][] f = engine.points(evalIds().subList(1, 3), g.x, g.z, SAMPLE_Y);
        double[] height = new double[g.x.length];
        boolean[] land = new boolean[height.length];
        for (int i = 0; i < height.length; i++) {
            height[i] = Relief.surfaceY(f[1][i]) + cfg.lift();
            land[i] = f[0][i] >= -0.11;
        }
        return PlanetRoads.build(cfg, g, height, land);
    }

    /** The finished pack: roads routed, README, layout.json, config copy. */
    public WfPack export(RoadRouter.Network net) {
        WfPack p = WfPack.build(cfg, pack.layout(), base::firstOctave, base.ref);
        p.assemble(net);
        return p;
    }

    /** Zones of a trial resources section over this terrain (Go page paintAllocThumb); absent zone => null. */
    public float[][] trialZones(WfConfig trial, Eval e, List<String> names) {
        WfConfig c = trial.copy();
        // Zones only (Go thumbnail).
        c.resources.rules = List.of();
        JsonElement json = com.google.gson.JsonParser.parseString(WfConfig.GSON.toJson(ResourcesGenAccess.json(c,
                pack.layout())));
        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, terrain.registries());
        ResourceAllocation alloc = ResourceAllocation.CODEC.parse(ops, json).getOrThrow(
                m -> new IllegalStateException("resource_allocation: " + m));
        AllocationIndex index = AllocationIndex.build(c.worldSeed, terrain.randomState(), terrain.registries(),
                base.dimension(), List.of(Map.entry("trial", alloc)), false);
        float[][] out = new float[names.size()][];
        for (int k = 0; k < names.size(); k++) {
            if (!index.zoneNames().contains(names.get(k))) {
                continue;
            }
            float[] f = new float[e.n * e.n];
            for (int r = 0; r < e.n; r++) {
                for (int col = 0; col < e.n; col++) {
                    f[r * e.n + col] = (float) index.zone(names.get(k), e.xs[col], e.zs[r]);
                }
            }
            out[k] = f;
        }
        return out;
    }

    // ---------- allocation views (Go app.Rules / Zone / Assign / ChunkInfo) ----------

    public record RuleView(int index, String label, boolean assign, float[] m, float[] rich,
            Map<String, float[]> layers, double mean, double zero, double above, double max, double richMax) {}

    /** Per rule over the overview grid: density, richness, layer zones; land stats. */
    public List<RuleView> rules(Eval e, List<Integer> idxs) {
        List<RuleView> out = new ArrayList<>();
        if (allocation == null) {
            return out;
        }
        int n = e.n;
        List<JsonObject> src = cfg.resources.rules == null ? List.of() : cfg.resources.rules;
        int offset = allocation.ruleCount() - src.size();
        for (int idx : idxs) {
            int at = offset + idx;
            if (idx < 0 || at >= allocation.ruleCount()) {
                continue;
            }
            float[] m = new float[n * n], rich = new float[n * n];
            Map<String, float[]> layers = new LinkedHashMap<>();
            for (JsonElement l : ResourcesGenAccess.layers(src.get(idx))) {
                String zone = ResourcesGenAccess.sprint(l.getAsJsonObject().get("zone"));
                if (allocation.zoneNames().contains(zone)) {
                    layers.put(zone, new float[n * n]);
                }
            }
            double[] dv = new double[n * n], rv = new double[n * n];
            // Fields pure + thread-safe (worldgen threads share them) => rows in parallel; stats below in Go order.
            PreviewEngine.POOL.submit(() -> java.util.stream.IntStream.range(0, n).parallel().forEach(r -> {
                for (int c = 0; c < n; c++) {
                    int i = r * n + c;
                    double[] v = allocation.rule(at, e.xs[c], e.zs[r]);
                    dv[i] = v[0];
                    rv[i] = v[1];
                    m[i] = (float) v[0];
                    rich[i] = (float) v[1];
                    for (var en : layers.entrySet()) {
                        en.getValue()[i] = (float) allocation.zone(en.getKey(), e.xs[c], e.zs[r]);
                    }
                }
            })).join();
            double cnt = 0, mean = 0, zero = 0, above = 0, mx = 0, rmax = 0;
            for (int i = 0; i < n * n; i++) {
                mx = Math.max(mx, dv[i]);
                rmax = Math.max(rmax, rv[i]);
                if (!e.land[i]) {
                    continue;
                }
                cnt++;
                mean += dv[i];
                if (dv[i] <= 0) {
                    zero++;
                }
                if (dv[i] > 1 + 1e-9) {
                    above++;
                }
            }
            if (cnt > 0) {
                mean /= cnt;
                zero /= cnt;
                above /= cnt;
            }
            out.add(new RuleView(idx, ResourcesGen.ruleLabel(src.get(idx)), allocation.ruleSpec(at).assign(), m, rich,
                    layers, mean, zero, above, mx, rmax));
        }
        return out;
    }

    /** One zone over a grid. */
    @Nullable
    public float[] zone(Eval e, String name) {
        if (allocation == null || !allocation.zoneNames().contains(name)) {
            return null;
        }
        int n = e.n;
        float[] out = new float[n * n];
        for (int r = 0; r < n; r++) {
            for (int c = 0; c < n; c++) {
                out[r * n + c] = (float) allocation.zone(name, e.xs[c], e.zs[r]);
            }
        }
        return out;
    }

    /** Chunk window: code -1 stock, -2 forced empty, else target index; first pick's richness; painted. */
    public record Assign(int n, int cx0, int cz0, List<String> targets, int[] code, int[] count, float[] rich,
            boolean[] painted, int cell) {}

    public Assign assign(String system, int cx0, int cz0, int n) {
        AllocationSystem sys = Objects.requireNonNull(AllocationSystems.byId(ResourcesGen.systemId(system)), system);
        List<String> targets = new ArrayList<>();
        Map<String, Integer> index = new HashMap<>();
        int[] code = new int[n * n], count = new int[n * n];
        float[] rich = new float[n * n];
        boolean[] painted = new boolean[n * n];
        for (int r = 0; r < n; r++) {
            for (int c = 0; c < n; c++) {
                int k = r * n + c;
                code[k] = -1;
                rich[k] = 1;
                var picks = allocation == null ? null : allocation.picks(sys, cx0 + c, cz0 + r);
                if (picks == null || picks.isEmpty()) {
                    continue;
                }
                var p = picks.getFirst();
                count[k] = picks.size();
                rich[k] = (float) p.richness();
                painted[k] = p.painted();
                if (p.target().isEmpty()) {
                    code[k] = -2;
                    continue;
                }
                code[k] = index.computeIfAbsent(p.target(), t -> {
                    targets.add(t);
                    return targets.size() - 1;
                });
            }
        }
        int cell = cfg.resourceGrids().getOrDefault(sys.id(), 1);
        return new Assign(n, cx0, cz0, targets, code, count, rich, painted, cell);
    }

    /** Go ChunkInfo as text lines. */
    public List<String> chunkInfo(int x, int z) {
        List<String> lines = new ArrayList<>();
        double topo = engine.points(List.of("lithosphere:topography_final"), new double[] { x * 16 + 8 },
                new double[] { z * 16 + 8 }, SAMPLE_Y)[0][0];
        lines.add(String.format("chunk %d, %d  blocks %d..%d, %d..%d", x, z, x * 16, x * 16 + 15, z * 16,
                z * 16 + 15));
        lines.add(String.format("surface y%.0f", Relief.surfaceY(topo) + cfg.lift()));
        lines.add("");
        if (allocation == null) {
            lines.add(allocationError != null ? "allocation: " + allocationError : "no resource allocation");
            return lines;
        }
        TreeMap<String, AllocationSystem> systems = new TreeMap<>();
        List<JsonObject> rules = cfg.resources.rules == null ? List.of() : cfg.resources.rules;
        Stream.concat(rules.stream(), cfg.resources.paint == null ? Stream.empty() : cfg.resources.paint.stream())
                .forEach(r -> {
                    AllocationSystem s = AllocationSystems.byId(ResourcesGen.systemId(ResourcesGenAccess.sprint(
                            r.get("system"))));
                    if (s != null) {
                        systems.put(s.id(), s);
                    }
                });
        for (AllocationSystem s : systems.values()) {
            var cell = allocation.cell(s, x, z);
            lines.add(String.format("%s  cell %d,%d @ %.0f,%.0f", s.id(), cell.x(), cell.z(), cell.sampleX(),
                    cell.sampleZ()));
            var picks = allocation.picks(s, x, z);
            if (picks == null || picks.isEmpty()) {
                lines.add("  stock roll");
            } else {
                for (var p : picks) {
                    lines.add(String.format("  %s: %s  richness %.2f", p.painted() ? "painted" : "assigned (layer "
                            + (p.rule() + 1) + ")", p.target().isEmpty() ? "(empty)" : p.target(), p.richness()));
                }
            }
        }
        lines.add("");
        int offset = allocation.ruleCount() - rules.size();
        for (int k = 0; k < rules.size(); k++) {
            var spec = allocation.ruleSpec(offset + k);
            var cell = allocation.cell(spec.system(), x, z);
            double[] v = allocation.rule(offset + k, cell.sampleX(), cell.sampleZ());
            lines.add(String.format("#%d %s %s", k + 1, spec.assign() ? "assign" : "weight",
                    ResourcesGen.ruleLabel(rules.get(k))));
            lines.add(String.format("  %s %.3f  richness %.3f", spec.assign() ? "prob." : "density", v[0], v[1]));
        }
        return lines;
    }

    /** Problems: config + resources (catalog-checked) + allocation compile error. */
    private double dryShare(WfConfig.SpawnArea a) {
        int n = 17, in = 0, dry = 0;
        double[] xs = new double[n], zs = new double[n];
        for (int i = 0; i < n; i++) {
            double t = (2.0 * i / (n - 1) - 1) * a.radius;
            xs[i] = a.x + t;
            zs[i] = a.z + t;
        }
        Eval e = new Eval(xs, zs, false);
        for (int i = 0; i < n * n; i++) {
            if (Math.hypot(xs[i % n] - a.x, zs[i / n] - a.z) <= a.radius) {
                in++;
                dry += e.land[i] && e.height[i] >= cfg.seaLevel ? 1 : 0;
            }
        }
        return (double) dry / in;
    }

    public List<String> problems() {
        List<String> p = new ArrayList<>(Validate.config(cfg));
        p.addAll(ResourcesGen.validate(cfg, base.catalogIds));
        if (allocationError != null) {
            p.add("resource allocation: " + allocationError);
        }
        for (int i = 0; i < cfg.spawns().size(); i++) {
            double land = dryShare(cfg.spawns.get(i));
            if (land < 0.1) {
                p.add(String.format(Locale.ROOT, "spawn area %d is %.0f%% dry land", i, 100 * land));
            }
        }
        return p;
    }

    public List<String> continents() {
        List<String> out = new ArrayList<>();
        for (Layout.Continent c : pack.layout().continents) {
            out.add(c.summary(cfg.zoneRadius()));
        }
        return out;
    }

    /** {temp[401], moist[401]} over latitudes i/400. */
    public double[][] climateProfile() {
        double[] lats = new double[401];
        for (int i = 0; i < lats.length; i++) {
            lats[i] = i / 400.0;
        }
        return new double[][] { Climate.sampleProfile(cfg.temperatureKnots(), lats),
                Climate.sampleProfile(cfg.moistureKnots(), lats) };
    }

    static double[] floats(float[] f) {
        double[] out = new double[f.length];
        Arrays.setAll(out, i -> f[i]);
        return out;
    }

    /** Package bridge to {@link ResourcesGen} helpers. */
    static final class ResourcesGenAccess {
        static List<JsonElement> layers(JsonObject rule) {
            List<JsonElement> out = new ArrayList<>();
            if (rule.get("layers") instanceof com.google.gson.JsonArray a) {
                a.forEach(out::add);
            }
            return out;
        }

        static JsonObject json(WfConfig c, Layout layout) {
            return ResourcesGen.allocationJson(c, layout);
        }

        static String sprint(@Nullable JsonElement v) {
            return v == null || v.isJsonNull() ? "<nil>" : v.isJsonPrimitive() ? v.getAsString() : v.toString();
        }
    }
}
