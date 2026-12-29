package com.wf.wflib.world.gen;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.annotations.SerializedName;

import com.wf.wflib.world.api.AllocationExtension;
import com.wf.wflib.world.api.AllocationExtensions;

import net.minecraft.world.level.levelgen.RandomSupport;

import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import com.wf.wflib.world.api.GoFmt;
import com.wf.wflib.world.api.PlanetShape;
import com.wf.wflib.world.api.PlanetShapes;

/** wfworld {@code world.json}: Go {@code world.Config}, same keys, defaults, presets and strict parse. */
public final class WfConfig {

    public static final Gson GSON = new GsonBuilder().serializeNulls().setPrettyPrinting().disableHtmlEscaping()
            .create();

    public int size = 40_000;
    public int continents = 4;
    @SerializedName("layout_seed")
    public long layoutSeed = 1337;
    @SerializedName("world_seed")
    public long worldSeed;
    @SerializedName("land_fraction")
    public double landFraction = 0.38;
    @SerializedName("min_separation")
    public double minSeparation = 1.18;
    @SerializedName("radius_jitter")
    public double radiusJitter = 0.18;
    @SerializedName("edge_margin")
    public double edgeMargin = 0.04;
    @SerializedName("zone_shape")
    public String zoneShape = "square";
    @SerializedName("coast_detail")
    public double coastDetail = 0.16;
    @SerializedName("warp_amplitude")
    public double warpAmplitude = 1_800;
    @SerializedName("warp_wavelength")
    public double warpWavelength = 24_000;
    @SerializedName("warp2_amplitude")
    public double warp2Amplitude = 600;
    @SerializedName("warp2_wavelength")
    public double warp2Wavelength = 6_000;
    @SerializedName("shelf_width")
    public double shelfWidth = 0.14;
    @SerializedName("shape_lobes")
    public int shapeLobes = 64;
    @SerializedName("shape_elongation")
    public double shapeElongation = 0.6;
    @SerializedName("shape_gulfs")
    public double shapeGulfs = 1.0;
    @SerializedName("shape_islands")
    public double shapeIslands = 1.0;
    @SerializedName("coast_roughness")
    public double coastRoughness = 500;
    @SerializedName("coast_roughness_wavelength")
    public double coastRoughnessWavelength = 4_000;

    @SerializedName("mountain_amplitude")
    public double mountainAmplitude = 1;
    @SerializedName("mountain_coverage")
    public double mountainCoverage = 1;
    @SerializedName("natural_relief")
    public double naturalRelief = 1;
    @SerializedName("cliff_amplitude")
    public double cliffAmplitude = 1;
    @SerializedName("land_relief")
    public double landRelief = 1;
    @SerializedName("land_height")
    public double landHeight;
    @SerializedName("sea_level")
    public int seaLevel = 120;
    @SerializedName("ocean_depth")
    public double oceanDepth = 80;
    @SerializedName("deeprock_floor")
    @Nullable
    public Integer deeprockFloor = -32;
    @SerializedName("deeprock_depth")
    @Nullable
    public Integer deeprockDepth = 64;
    @SerializedName("deepslate_depth")
    public int deepslateDepth = 40;
    @SerializedName("vanilla_structures")
    public boolean vanillaStructures;

    public List<Band> bands = Climate.defaultBands();
    @Nullable
    public List<double[]> temperature;
    @Nullable
    public List<double[]> moisture;
    @SerializedName("temp_dither")
    public double tempDither = 0.16;
    @SerializedName("moist_dither")
    public double moistDither = 0.22;
    @SerializedName("dither_wavelength")
    public double ditherWavelength = 1_400;
    public double orographic = 0.35;

    public boolean roads = true;
    @SerializedName("road_spacing")
    public double roadSpacing = 5_000;
    @SerializedName("road_loops")
    public double roadLoops = 0.25;
    @SerializedName("road_grade_weight")
    public double roadGradeWeight = 45;
    @SerializedName("road_max_grade")
    public double roadMaxGrade = 0.10;
    @SerializedName("road_water_cost")
    public double roadWaterCost = 8;
    @SerializedName("road_crossings")
    public int roadCrossings = 2;
    @SerializedName("road_track_spacing")
    public double roadTrackSpacing = 2_200;
    @SerializedName("road_track_grade_weight")
    public double roadTrackGradeWeight = 15;
    @SerializedName("road_corner_radius")
    public double roadCornerRadius = 260;
    @SerializedName("road_curve_quality")
    public int roadCurveQuality = 6;
    @SerializedName("road_wander")
    public double roadWander = 0.35;
    @SerializedName("road_max_bridge")
    public double roadMaxBridge;
    @SerializedName("road_track_max_length")
    public double roadTrackMaxLength = 4_000;
    @SerializedName("road_seed")
    public long roadSeed = 4242;

    @SerializedName("river_width")
    public double riverWidth = 0.045;
    @SerializedName("river_freeze_temp")
    public double riverFreezeTemp = -0.45;
    @SerializedName("ridges_floor")
    public double ridgesFloor = 0.35;
    @SerializedName("river_erosion")
    @Nullable
    public Double riverErosion = 0.2;
    @SerializedName("river_injectors")
    public boolean riverInjectors;

    public Resources resources = new Resources();
    @SerializedName("resource_catalog")
    @Nullable
    public String resourceCatalog = "resource_catalog.json";
    @Nullable
    public Anomalies anomalies;
    /** wflib only, omitted when empty. */
    @Nullable
    public List<SpawnArea> spawns;

    /** wflib only, omitted when null: a round world of this many blocks per cube face; {@link #size} then unused. */
    @SerializedName("planet_face")
    @Nullable
    public Integer planetFace;

    public String namespace = "wfworld";
    @SerializedName("pack_description")
    public String packDescription = "Warfactory 2 worldgen - bounded continents, latitude climate";

    public static final class Band {
        public String name;
        public double width;
        public String temperature;
        public double moisture;

        public Band() {}

        public Band(String name, double width, String temperature, double moisture) {
            this.name = name;
            this.width = width;
            this.temperature = temperature;
            this.moisture = moisture;
        }
    }

    public static final class Resources {
        public TreeMap<String, JsonObject> zones = new TreeMap<>();
        @Nullable
        public List<JsonObject> rules;
        /** Generated from anomalies.caves; dropped and rebuilt every parse. Omitted when empty. */
        @SerializedName("anomaly_caves")
        @Nullable
        public List<JsonObject> anomalyCaves;
        @Nullable
        public List<JsonObject> paint;
        @Nullable
        public TreeMap<String, Integer> grids;
        public String dimension = "minecraft:overworld";
        /** {@link AllocationExtension} key -> entries; absent => {@code null} in JSON (Go nil slice). */
        public transient TreeMap<String, List<JsonObject>> extensions = new TreeMap<>();

        public boolean isEmpty() {
            return empty(rules) && empty(anomalyCaves) && empty(paint)
                    && extensions.values().stream().allMatch(WfConfig::empty);
        }

        public List<JsonObject> rules() {
            if (rules == null) {
                rules = new ArrayList<>();
            }
            return rules;
        }

        public List<JsonObject> paint() {
            if (paint == null) {
                paint = new ArrayList<>();
            }
            return paint;
        }
    }

    public static final class Anomalies {
        @Nullable
        public List<Double> tiers;
        @Nullable
        public List<AnomalyField> fields;
        @Nullable
        public AnomalyAuto auto;
        @Nullable
        public AnomalyCaves caves;

        public List<AnomalyField> fields() {
            if (fields == null) {
                fields = new ArrayList<>();
            }
            return fields;
        }
    }

    public static final class AnomalyField {
        public double x;
        public double z;
        public double radius;
        public int peak;
        public double density;
        public double falloff;
    }

    public static final class SpawnArea {
        public int x;
        public int z;
        public int radius;
    }

    public static final class AnomalyAuto {
        @SerializedName("cell_size")
        public double cellSize;
        public double share;
        public double depth;
        public int peak;
        public double density;
        public double warp;
        public String seed = "";
    }

    public static final class AnomalyCaves {
        public int count;
        public int artefacts;
        @Nullable
        public List<Double> tiers;
        @SerializedName("tier_share")
        @Nullable
        public List<Double> tierShare;
        public double spacing;
    }

    public List<SpawnArea> spawns() {
        if (spawns == null) {
            spawns = new ArrayList<>();
        }
        return spawns;
    }

    static boolean empty(@Nullable List<?> l) {
        return l == null || l.isEmpty();
    }

    // ---------- parse / emit ----------

    /** Defaults overridden by raw's keys; unknown keys rejected. */
    public static WfConfig parse(String raw) {
        JsonElement tree = JsonParser.parseString(raw);
        if (!tree.isJsonObject()) {
            throw new IllegalArgumentException("config: not a JSON object");
        }
        TreeMap<String, List<JsonObject>> extensions = takeExtensions(tree.getAsJsonObject());
        checkKeys(tree.getAsJsonObject(), WfConfig.class, "config");
        WfConfig c;
        try {
            c = GSON.fromJson(tree, WfConfig.class);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("config: " + e.getMessage(), e);
        }
        if (!c.zoneShape.equals("square") && !c.zoneShape.equals("circle")) {
            throw new IllegalArgumentException("config: zone_shape \"" + c.zoneShape + "\": want square or circle");
        }
        if (c.resources == null) {
            c.resources = new Resources();
        }
        if (c.resources.zones == null) {
            c.resources.zones = new TreeMap<>();
        }
        c.resources.extensions = extensions;
        if (c.resources.dimension == null || c.resources.dimension.isEmpty()) {
            c.resources.dimension = "minecraft:overworld";
        }
        if (c.bands == null) {
            c.bands = new ArrayList<>();
        }
        if (c.planetFace != null) {
            // Faces are whole chunks.
            c.planetFace = Math.max(MIN_PLANET_FACE, Math.round(c.planetFace / 16f) * 16);
        }
        AnomalyRules.materialize(c);
        return c;
    }

    public JsonObject toJsonTree() {
        JsonObject o = GSON.toJsonTree(this).getAsJsonObject();
        if (anomalies == null) {
            o.remove("anomalies");
        }
        if (empty(spawns)) {
            o.remove("spawns");
        }
        if (planetFace == null) {
            o.remove("planet_face");
        }
        JsonObject r = o.getAsJsonObject("resources");
        if (empty(resources.anomalyCaves)) {
            r.remove("anomaly_caves");
        }
        for (AllocationExtension<?> ext : AllocationExtensions.all()) {
            List<JsonObject> entries = resources.extensions.get(ext.key());
            r.add(ext.key(), entries == null ? JsonNull.INSTANCE : array(entries));
        }
        return o;
    }

    /** Removes registered extension keys from {@code resources}; non-array value => rejected. */
    private static TreeMap<String, List<JsonObject>> takeExtensions(JsonObject root) {
        TreeMap<String, List<JsonObject>> out = new TreeMap<>();
        if (!(root.get("resources") instanceof JsonObject r)) {
            return out;
        }
        for (AllocationExtension<?> ext : AllocationExtensions.all()) {
            JsonElement v = r.remove(ext.key());
            if (v == null || v.isJsonNull()) {
                continue;
            }
            if (!(v instanceof JsonArray a)) {
                throw new IllegalArgumentException("config: resources." + ext.key() + ": not a list");
            }
            List<JsonObject> entries = new ArrayList<>();
            a.forEach(e -> entries.add(e.getAsJsonObject()));
            out.put(ext.key(), entries);
        }
        return out;
    }

    /** Go {@code Config.JSON}: also the cache key of everything derived. */
    public String json() {
        return GSON.toJson(toJsonTree());
    }

    public WfConfig copy() {
        return parse(json());
    }

    /** Go {@code Config.Reseed}. */
    public WfConfig reseed(long seed) {
        worldSeed = seed;
        layoutSeed = Long.remainderUnsigned(RandomSupport.mixStafford13(seed), 1_000_000);
        roadSeed = Long.remainderUnsigned(RandomSupport.mixStafford13(seed ^ 1), 1_000_000);
        return this;
    }

    public static WfConfig defaults() {
        return new WfConfig();
    }

    public static final int PLANET_FACE = 40_000, MIN_PLANET_FACE = 8_000;

    /** Defaults of a round world: continents half again as wide as the flat map's. */
    public static WfConfig planetDefaults() {
        return defaults().onPlanet(PLANET_FACE);
    }

    /** These terrain settings on a planet: three times the continents, for its six faces have several times the land. */
    public WfConfig onPlanet(int face) {
        planetFace = face;
        continents = Math.min(12, continents * 3);
        return this;
    }

    /** Go {@code world.Presets}. */
    public static Map<String, WfConfig> presets() {
        Map<String, WfConfig> p = new LinkedHashMap<>();
        p.put("default", defaults());
        WfConfig twin = defaults();
        twin.continents = 2;
        twin.landFraction = 0.42;
        p.put("twin", twin);
        WfConfig arch = defaults();
        arch.continents = 6;
        arch.landFraction = 0.36;
        arch.coastDetail = 0.30;
        arch.warpAmplitude = 1_400;
        arch.warpWavelength = 10_000;
        arch.warp2Amplitude = 300;
        arch.warp2Wavelength = 3_000;
        p.put("archipelago", arch);
        WfConfig vis = defaults();
        vis.temperature = knots(Climate.MONOTONIC_TEMPERATURE);
        vis.moisture = knots(Climate.VISUALS_PY_MOISTURE);
        vis.tempDither = 0.10;
        vis.moistDither = 0.16;
        vis.orographic = 1.0;
        p.put("visuals_py", vis);
        WfConfig drv = defaults();
        drv.mountainAmplitude = 0.7;
        drv.mountainCoverage = 0.85;
        drv.cliffAmplitude = 0.2;
        drv.landRelief = 0.9;
        drv.shelfWidth = 0.22;
        p.put("drivable", drv);
        WfConfig alp = defaults();
        alp.mountainAmplitude = 1.8;
        alp.mountainCoverage = 1.5;
        alp.cliffAmplitude = 1.3;
        alp.landRelief = 1.25;
        alp.landHeight = 25;
        p.put("alpine", alp);
        return p;
    }

    private static List<double[]> knots(double[][] k) {
        List<double[]> out = new ArrayList<>();
        for (double[] v : k) {
            out.add(v.clone());
        }
        return out;
    }

    /** Go DisallowUnknownFields, recursively through typed structs; JsonObject-typed values unchecked. */
    private static void checkKeys(JsonObject o, Class<?> type, String where) {
        Map<String, Field> fields = new LinkedHashMap<>();
        for (Field f : type.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())) {
                continue;
            }
            SerializedName n = f.getAnnotation(SerializedName.class);
            fields.put(n != null ? n.value() : f.getName(), f);
        }
        for (var e : o.entrySet()) {
            Field f = fields.get(e.getKey());
            if (f == null) {
                throw new IllegalArgumentException(where + ": json: unknown field \"" + e.getKey() + "\"");
            }
            Class<?> ft = f.getType();
            JsonElement v = e.getValue();
            if (v.isJsonObject() && nested(ft)) {
                checkKeys(v.getAsJsonObject(), ft, where);
            } else if (v.isJsonArray() && List.class.isAssignableFrom(ft)) {
                Type arg = ((ParameterizedType) f.getGenericType()).getActualTypeArguments()[0];
                if (arg instanceof Class<?> c && nested(c)) {
                    for (JsonElement item : v.getAsJsonArray()) {
                        if (item.isJsonObject()) {
                            if (c == Band.class) {
                                checkBand(item.getAsJsonObject());
                            }
                            checkKeys(item.getAsJsonObject(), c, where);
                        }
                    }
                }
            }
        }
    }

    private static boolean nested(Class<?> c) {
        return c == Resources.class || c == Anomalies.class || c == AnomalyField.class || c == AnomalyAuto.class ||
                c == AnomalyCaves.class || c == Band.class || c == SpawnArea.class;
    }

    private static void checkBand(JsonObject o) {
        List<String> want = List.of("name", "width", "temperature", "moisture");
        List<String> bad = new ArrayList<>();
        for (String k : o.keySet()) {
            if (!want.contains(k)) {
                bad.add(k);
            }
        }
        bad.sort(null);
        if (!bad.isEmpty()) {
            throw new IllegalArgumentException("config: band: unknown keys " + GoFmt.list(bad));
        }
        List<String> missing = new ArrayList<>();
        for (String k : want) {
            if (!o.has(k)) {
                missing.add(k);
            }
        }
        if (!missing.isEmpty()) {
            throw new IllegalArgumentException("config: band: missing keys " + GoFmt.list(missing));
        }
    }

    // ---------- derived ----------

    public boolean isPlanet() {
        return planetFace != null;
    }

    /** @throws IllegalStateException for a flat world, or without Space Core */
    public PlanetShape planet() {
        if (planetFace == null) {
            throw new IllegalStateException("not a planet");
        }
        return PlanetShapes.forFace(planetFace);
    }

    /** Blocks from the equator to a pole on a planet; else half the zone. */
    public double zoneRadius() {
        if (planetFace != null) {
            return planetFace * Math.sqrt(6 / (4 * Math.PI)) * Math.PI / 2;
        }
        return size / 2.0;
    }

    public boolean square() {
        return zoneShape.equals("square");
    }

    public double zoneArea(double r) {
        return square() ? 4.0 * r * r : Math.PI * r * r;
    }

    public double zoneNorm(double x, double z) {
        return square() ? Math.max(Math.abs(x), Math.abs(z)) : GoMath.hypot(x, z);
    }

    /** Nominal, before jitter: n discs cover land_fraction of the usable zone. */
    public double continentRadius() {
        if (planetFace != null) {
            return planetFace * Math.sqrt(6 * landFraction / (Math.PI * Math.max(1, continents)));
        }
        double usable = zoneRadius() * (1.0 - edgeMargin);
        double f = landFraction;
        if (square()) {
            f *= GoMath.FOUR_OVER_PI;
        }
        return usable * Math.sqrt(f / Math.max(1, continents));
    }

    public List<double[]> temperatureKnots() {
        return temperature != null && !temperature.isEmpty() ? knots(temperature.toArray(double[][]::new))
                : Climate.bandsToTemperature(bands);
    }

    public List<double[]> moistureKnots() {
        return moisture != null && !moisture.isEmpty() ? knots(moisture.toArray(double[][]::new))
                : Climate.bandsToMoisture(bands);
    }

    /** Whole lithosphere world translated up; bedrock, vanilla ore heights stay. */
    public int lift() {
        return seaLevel - (int) Relief.STOCK_SEA_LEVEL_Y;
    }

    /** Deeprock + deepslate follow the surface; else deeprock fixed at deeprock_floor (or off). */
    public boolean relative() {
        return deeprockFloor != null && deeprockDepth != null;
    }

    public double deepFloorY() {
        return Overrides.STOCK_DEEP_FLOOR_Y + lift() - oceanDepth;
    }

    /** DefaultGrids overlaid with resources.grids. */
    public Map<String, Integer> resourceGrids() {
        Map<String, Integer> out = new TreeMap<>(ResourcesGen.defaultGrids());
        if (resources.grids != null) {
            resources.grids.forEach((k, v) -> out.put(ResourcesGen.systemId(k), v));
        }
        return out;
    }

    static Set<String> keysOf(JsonObject o) {
        return new HashSet<>(o.keySet());
    }

    public static JsonArray array(Iterable<? extends JsonElement> items) {
        JsonArray a = new JsonArray();
        items.forEach(a::add);
        return a;
    }
}
