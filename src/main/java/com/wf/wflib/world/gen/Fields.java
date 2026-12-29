package com.wf.wflib.world.gen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.ToIntFunction;
import com.wf.wflib.world.api.Dj;

/** Go fields.go: every density function the pack emits, keyed by path. */
public final class Fields {

    static final String LITHO_CONTINENTS = "lithosphere:continents";
    /** lithosphere continents space: continents_coasts ramp 0.126..0.177; COAST_MID is beach, i.e. land. */
    static final double COAST_LOW = 0.126, COAST_HIGH = 0.177;
    static final double COAST_MID = new BigDecimal("0.1515").doubleValue();
    static final double DEEP_OCEAN = -0.75;
    static final double MUSHROOM_FLOOR = -1.04;
    static final double SHELF_EDGE = -0.20;
    static final double DEEP_INLAND = 1.0;
    /** 0.092 -> final continentalness -0.11; 0.142 -> 0.00 (sea level). */
    static final double LAND_THRESHOLD = 0.092;
    public static final double SEA_LEVEL = 0.142;
    /** u = 1 + signed_distance / (SKELETON_SCALE * radius). */
    static final double SKELETON_SCALE = 0.5;
    /** -d(continents)/du at the coast knot. */
    static final double COAST_SLOPE = 1.40;

    record NoiseDef(int firstOctave, double[] amplitudes) {

        /** std of ImprovedNoise on a y plane, 40 seeds x 2e5 points. */
        private static final double IMPROVED_NOISE_STD = 0.2665;

        /** Std of NormalNoise output at y_scale 0; scales warp amplitudes into blocks. */
        double std() {
            int k = amplitudes.length;
            int first = -1, last = -1;
            for (int i = 0; i < k; i++) {
                if (amplitudes[i] != 0) {
                    if (first < 0) {
                        first = i;
                    }
                    last = i;
                }
            }
            if (first < 0) {
                return 0;
            }
            double lfvf = Math.scalb(1.0, k - 1) / (Math.scalb(1.0, k) - 1);
            double vf = (1.0 / 6.0) / (0.1 * (1.0 + 1.0 / (last - first + 1)));
            double stack = 0.0;
            for (int i = 0; i < k; i++) {
                double w = amplitudes[i] * lfvf * Math.scalb(1.0, -i);
                stack += w * w;
            }
            return vf * Math.sqrt(2.0 * stack) * IMPROVED_NOISE_STD;
        }
    }

    /** Amplitude g^i => net weight (g/2)^i. Coast g=1.7 rugged; fine warp g=1.5 breaks disc arcs. */
    static Map<String, NoiseDef> packNoises() {
        double[] broad = { 1, 1 };
        double[] fine = { 1, 1.5, 2.25, 3.375, 5.0625 };
        double[] coast = { 1, 1.7, 2.89, 4.913, 8.3521, 14.1986 };
        Map<String, NoiseDef> m = new TreeMap<>();
        m.put("warp_x", new NoiseDef(-12, broad));
        m.put("warp_z", new NoiseDef(-12, broad));
        m.put("warp_fine_x", new NoiseDef(-12, fine));
        m.put("warp_fine_z", new NoiseDef(-12, fine));
        m.put("coast", new NoiseDef(-12, coast));
        m.put("ranges", new NoiseDef(-12, new double[] { 1, 0.7, 0.5, 0.35 }));
        m.put("spurs", new NoiseDef(-10, new double[] { 1, 1.2, 1.3, 1.3, 1.2, 1 }));
        return m;
    }

    /** Plus the third axis a planet's warp has. */
    static Map<String, NoiseDef> planetNoises(Map<String, NoiseDef> flat) {
        Map<String, NoiseDef> m = new TreeMap<>(flat);
        m.put("warp_y", flat.get("warp_x"));
        m.put("warp_fine_y", flat.get("warp_fine_x"));
        return m;
    }

    /** First-octave wavelength on the ground = 1 / (2^first_octave * xz_scale). */
    static double scaleForWavelength(int firstOctave, double wavelength) {
        return 1.0 / (Math.max(1.0, wavelength) * Math.scalb(1.0, firstOctave));
    }

    final WfConfig cfg;
    public final Layout layout;
    final Map<String, JsonElement> functions = new LinkedHashMap<>();
    /** wrapper_function for lithosphere:continents. */
    JsonElement continents;

    private Fields(WfConfig cfg, Layout layout) {
        this.cfg = cfg;
        this.layout = layout;
    }

    private void set(String path, JsonElement n) {
        functions.put(path, n);
    }

    String ref(String path) {
        return cfg.namespace + ":" + path;
    }

    private static JsonObject disc(Layout.Disc d) {
        return Dj.obj("x", d.x(), "z", d.z(), "r", d.r());
    }

    private static JsonArray discs(List<Layout.Disc> ds) {
        JsonArray a = new JsonArray();
        ds.forEach(d -> a.add(disc(d)));
        return a;
    }

    private static double far(WfConfig c) {
        return Math.max(4.0, 1.5 + 8.0 * Math.max(0.02, c.shelfWidth) / SKELETON_SCALE);
    }

    /** u < 1 land, 1 nominal coast; past `far` flat deep ocean (bounding-circle cull). */
    private static JsonObject skeletonContinent(Layout.Continent ct, WfConfig c) {
        List<Layout.Disc> solids = ct.solids();
        if (solids.isEmpty()) {
            solids = List.of(new Layout.Disc(ct.x(), ct.z(), ct.radius()));
        }
        double unit = SKELETON_SCALE * ct.radius();
        double br = 0.0;
        for (Layout.Disc d : solids) {
            br = Math.max(br, (c.isPlanet() ? c.planet().distance(d.x(), d.z(), ct.x(), ct.z())
                    : GoMath.hypot(d.x() - ct.x(), d.z() - ct.z())) + d.r());
        }
        double fr = far(c);
        JsonObject o = Dj.obj("solids", discs(solids), "scale", 1.0 / unit, "bound",
                disc(new Layout.Disc(ct.x(), ct.z(), br)), "cull", (fr - 1.0) * unit, "far", fr);
        if (!ct.bites().isEmpty()) {
            o.add("bites", discs(ct.bites()));
        }
        return o;
    }

    private static JsonObject skeleton(WfConfig c, List<Layout.Continent> cts) {
        JsonArray l = new JsonArray();
        cts.forEach(ct -> l.add(skeletonContinent(ct, c)));
        return c.isPlanet() ? Dj.obj("type", "wflib:planet_skeleton", "continents", l, "warp_x", 0.0, "warp_y", 0.0,
                "warp_z", 0.0) : Dj.obj("type", "wflib:continent_skeleton", "continents", l);
    }

    /** lithostitched:sqrt FORBIDDEN: no equals => NoiseChunk memo never shares, every inlined copy retained (OOM). */
    static JsonObject distance(double scale, boolean square) {
        JsonObject o = Dj.obj("type", "wflib:distance", "scale", scale);
        if (square) {
            o.addProperty("square", true);
        }
        return o;
    }

    private static List<double[]> dedupe(List<double[]> pts) {
        List<double[]> out = new ArrayList<>();
        for (double[] p : pts) {
            if (out.isEmpty() || p[0] > out.getLast()[0] + 1e-6) {
                out.add(p);
            }
        }
        return out;
    }

    /** u -> lithosphere continents space; u = 1 lands on COAST_MID. */
    private static JsonObject shoreSpline(Object coord, WfConfig c) {
        double shelf = Math.max(0.02, c.shelfWidth) / SKELETON_SCALE;
        return Dj.spline(coord, dedupe(List.of(
                new double[] { 0.00, DEEP_INLAND, 0.0 },
                new double[] { 0.50, 0.75, -0.55 },
                new double[] { 0.80, 0.45, -1.10 },
                new double[] { 1.00, COAST_MID, -COAST_SLOPE },
                new double[] { 1.00 + shelf, SHELF_EDGE, -COAST_SLOPE },
                new double[] { 1.00 + 3.0 * shelf, -0.55, -0.45 },
                new double[] { 1.00 + 8.0 * shelf, DEEP_OCEAN, 0.0 },
                new double[] { far(c), DEEP_OCEAN, 0.0 })));
    }

    /** Unwarped, re-applied after coast detail; radius R must be below LAND_THRESHOLD. */
    private static JsonObject zoneFalloff(WfConfig c) {
        JsonObject d = distance(1.0 / c.zoneRadius(), c.square());
        double inner = Math.max(0.0, 1.0 - c.edgeMargin * 0.5);
        return Dj.flatCache(Dj.cache2d(Dj.spline(d, dedupe(List.of(
                new double[] { 0.00, 1.2, 0.0 },
                new double[] { inner, 1.2, 0.0 },
                new double[] { Math.min(inner + 0.005, 0.985), COAST_MID, 0.0 },
                new double[] { 1.00, -0.30, 0.0 },
                new double[] { 1.04, DEEP_OCEAN, 0.0 },
                new double[] { 6.00, DEEP_OCEAN, 0.0 })))));
    }

    static String contPath(int i) {
        return "continent/" + i;
    }

    /** Assembles the pack's density functions; firstOctave resolves noise ids the pack samples. */
    static Fields build(WfConfig c, Layout layout, ToIntFunction<String> firstOctave) {
        Fields f = new Fields(c, layout);
        String ns = c.namespace;
        Map<String, NoiseDef> defs = packNoises();
        if (c.isPlanet()) {
            defs = planetNoises(defs);
        }
        Map<String, NoiseDef> known = defs;
        ToIntFunction<String> octave = id -> {
            if (id.startsWith(ns + ":")) {
                NoiseDef d = known.get(id.substring(ns.length() + 1));
                if (d != null) {
                    return d.firstOctave;
                }
            }
            return firstOctave.applyAsInt(id);
        };
        // Nothing inside `shift` may carry flat_cache/cache_2d (NoiseChunk would return the unwarped column).
        for (Layout.Continent ct : layout.continents) {
            f.set(contPath(ct.index()), shoreSpline(skeleton(c, List.of(ct)), c));
        }
        f.set("skeleton", skeleton(c, layout.continents));

        JsonElement[] w = warp(c, defs, octave);
        JsonElement u;
        if (c.isPlanet()) {
            JsonObject warped = skeleton(c, layout.continents);
            warped.add("warp_x", w[0]);
            warped.add("warp_y", w[2]);
            warped.add("warp_z", w[1]);
            u = warped;
        } else {
            u = Dj.shift(f.ref("skeleton"), w[0], w[1]);
        }
        if (c.naturalRelief > 0) {
            f.set(Relief.INLAND, Dj.flatCache(Dj.cache2d(u)));
            u = new JsonPrimitive(f.ref(Relief.INLAND));
        }
        if (c.coastRoughness > 0) {
            double sc = scaleForWavelength(octave.applyAsInt(ns + ":coast"), c.coastRoughnessWavelength);
            double k = c.coastRoughness / (SKELETON_SCALE * c.continentRadius() * defs.get("coast").std());
            u = Dj.add(u, Dj.mul(Dj.noise(ns + ":coast", sc), k));
        }
        JsonObject warped = shoreSpline(u, c);
        if (c.isPlanet()) {
            f.set("landmask", Dj.flatCache(Dj.cache2d(warped)));
            f.set("latitude", Dj.flatCache(Dj.cache2d(Dj.obj("type", "wflib:planet_latitude"))));
        } else {
            JsonObject zone = zoneFalloff(c);
            f.set("landmask", Dj.flatCache(Dj.cache2d(Dj.min(warped, zone))));
            f.set("zone_falloff", zone);

            f.set("latitude", Climate.latitude(c.zoneRadius()));
            f.set("zone_distance", Dj.flatCache(Dj.cache2d(Dj.clamp(distance(1.0 / c.zoneRadius(), c.square()), 0.0,
                    8.0))));
        }
        if (c.relative()) {
            f.set(RockGen.SURFACE_PATH, RockGen.surfaceField(c));
        }
        String elevation = c.orographic > 0 ? "lithosphere:topography_final" : null;
        f.set("temperature", Climate.temperatureField(c, f.ref("latitude"), octave));
        f.set("moisture", Climate.moistureField(c, f.ref("latitude"), elevation, octave));

        // clamp(min(landmask + coast_detail * <original>, zone), floor, ceil): lithosphere's own continent noise only
        // matters near the coast (bays, islets).
        JsonObject original = Dj.clamp(Dj.marker(), DEEP_OCEAN, DEEP_INLAND);
        JsonObject mixed = Dj.add(f.ref("landmask"), Dj.mul(original, c.coastDetail));
        f.continents = Dj.clamp(c.isPlanet() ? mixed : Dj.min(mixed, f.ref("zone_falloff")), DEEP_OCEAN, 1.2);
        return f;
    }

    /** {x, z, y}; y on a planet only. Different noises so the warp does not smear along a diagonal. */
    private static JsonElement[] warp(WfConfig c, Map<String, NoiseDef> defs, ToIntFunction<String> octave) {
        String ns = c.namespace;
        double sx = scaleForWavelength(octave.applyAsInt(ns + ":warp_x"), c.warpWavelength);
        double k = c.warpAmplitude / defs.get("warp_x").std();
        JsonElement wx = Dj.mul(Dj.noise(ns + ":warp_x", sx), k), wz = Dj.mul(Dj.noise(ns + ":warp_z", sx), k);
        if (c.warp2Amplitude > 0) {
            sx = scaleForWavelength(octave.applyAsInt(ns + ":warp_fine_x"), c.warp2Wavelength);
            k = c.warp2Amplitude / defs.get("warp_fine_x").std();
            wx = Dj.add(wx, Dj.mul(Dj.noise(ns + ":warp_fine_x", sx), k));
            wz = Dj.add(wz, Dj.mul(Dj.noise(ns + ":warp_fine_z", sx), k));
        }
        if (!c.isPlanet()) {
            return new JsonElement[] { wx, wz };
        }
        JsonElement wy = Dj.mul(Dj.noise(ns + ":warp_y", scaleForWavelength(octave.applyAsInt(ns + ":warp_y"),
                c.warpWavelength)), c.warpAmplitude / defs.get("warp_x").std());
        if (c.warp2Amplitude > 0) {
            wy = Dj.add(wy, Dj.mul(Dj.noise(ns + ":warp_fine_y", sx), k));
        }
        return new JsonElement[] { wx, wz, wy };
    }
}
