package com.wf.wflib.world.gen;

import com.wf.wflib.world.api.PlanetShapes;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;
import com.wf.wflib.world.api.Dj;
import com.wf.wflib.world.api.GoFmt;

/**
 * Go anomalies.go: the {@code anomalies} section is the source; its rules and zones are rebuilt every parse, so hand
 * edits to them do not survive.
 */
public final class AnomalyRules {

    private AnomalyRules() {}

    public static final int TIERS = 4;
    public static final String RULE_PREFIX = "anomalies: ";
    public static final String ZONE_PREFIX = "anomalies_";
    static final String TARGET_START = "wflib:anomaly_site_tier_";

    static String target(int t) {
        return TARGET_START + t;
    }

    static double tierBase(WfConfig.Anomalies a, int t) {
        if (a.tiers != null && a.tiers.size() >= t) {
            return a.tiers.get(t - 1);
        }
        return new double[] { 1, 0.5, 0, 0 }[t - 1];
    }

    static int peakOr(int p) {
        return p < 1 || p > TIERS ? TIERS : p;
    }

    static double orDefault(double v, double def) {
        return v == 0 ? def : v;
    }

    static void materialize(WfConfig c) {
        WfConfig.Resources r = c.resources;
        if (r.rules != null) {
            List<JsonObject> kept = new ArrayList<>();
            for (JsonObject rule : r.rules) {
                if (!(rule.get("name") instanceof com.google.gson.JsonPrimitive n && n.isString() &&
                        n.getAsString().startsWith(RULE_PREFIX))) {
                    kept.add(rule);
                }
            }
            r.rules = kept.isEmpty() ? null : kept;
        }
        r.zones.keySet().removeIf(name -> name.startsWith(ZONE_PREFIX));
        r.anomalyCaves = null;
        WfConfig.Anomalies a = c.anomalies;
        if (a == null) {
            return;
        }
        if (a.caves != null) {
            WfConfig.AnomalyCaves ca = a.caves;
            String land = ZONE_PREFIX + "caves_land";
            r.zones.put(land, Dj.obj("type", "land", "falloff", 64.0));
            double half = c.size / 2.0;
            double[] b = { -half, -half, half, half };
            if (c.isPlanet() && PlanetShapes.available()) {
                b = java.util.Arrays.stream(c.planet().bounds()).asDoubleStream().toArray();
            }
            JsonObject spec = Dj.obj("min_x", b[0], "min_z", b[1], "max_x", b[2], "max_z", b[3], "count", ca.count,
                    "artefacts", ca.artefacts, "zone", land);
            if (ca.tiers != null && !ca.tiers.isEmpty()) {
                spec.add("tiers", doubles(ca.tiers));
            }
            if (ca.tierShare != null && !ca.tierShare.isEmpty()) {
                spec.add("tier_share", doubles(ca.tierShare));
            }
            if (ca.spacing > 0) {
                spec.addProperty("spacing", ca.spacing);
            }
            r.anomalyCaves = new ArrayList<>(List.of(spec));
        }
        List<List<JsonObject>> layers = new ArrayList<>();
        for (int t = 0; t < TIERS; t++) {
            layers.add(new ArrayList<>());
        }
        if (a.fields != null) {
            for (int i = 0; i < a.fields.size(); i++) {
                WfConfig.AnomalyField f = a.fields.get(i);
                int peak = peakOr(f.peak);
                double falloff = orDefault(f.falloff, f.radius / 10);
                addRings(r, layers, "field" + i, peak, orDefault(f.density, 4), t -> Dj.obj("type", "circle", "x", f.x,
                        "z", f.z, "radius", f.radius * (peak - t + 1) / peak, "falloff", falloff));
            }
        }
        if (a.auto != null) {
            WfConfig.AnomalyAuto au = a.auto;
            int peak = peakOr(au.peak);
            double depth = orDefault(au.depth, 2000);
            String seed = au.seed == null || au.seed.isEmpty() ? "anomalies" : au.seed;
            String cells = ZONE_PREFIX + "auto_cells";
            // Cell value 0 at its edge rising to 1 at `depth` in: the depth-ramp the tiers threshold.
            r.zones.put(cells, Dj.obj("type", "cells", "size", orDefault(au.cellSize, 6000), "jitter", 1.0, "seed", seed,
                    "min", 0.0, "max", orDefault(au.share, 0.12), "falloff", depth));
            String field = cells;
            double warp = orDefault(au.warp, 300);
            if (warp > 0) {
                field = ZONE_PREFIX + "auto_warped";
                JsonArray amps = new JsonArray();
                amps.add(1.0);
                amps.add(1.0);
                r.zones.put(field, Dj.obj("type", "warp", "zone", cells, "seed", seed + "/warp", "amplitude", warp,
                        "noise", Dj.obj("first_octave", -9, "amplitudes", amps)));
            }
            String land = ZONE_PREFIX + "auto_land";
            r.zones.put(land, Dj.obj("type", "land", "falloff", 64.0));
            String onLand = ZONE_PREFIX + "auto";
            JsonArray both = new JsonArray();
            both.add(field);
            both.add(land);
            r.zones.put(onLand, Dj.obj("type", "intersect", "zones", both));
            double step = 1.0 / peak;
            addRings(r, layers, "auto", peak, orDefault(au.density, 4), t -> {
                double lo = step * (t - 1);
                return Dj.obj("type", "remap", "zone", onLand, "low", lo, "high", lo + step * 0.25 + 1e-3);
            });
        }
        for (int t = 1; t <= TIERS; t++) {
            JsonArray targets = new JsonArray();
            targets.add(target(t));
            JsonArray l = new JsonArray();
            layers.get(t - 1).forEach(l::add);
            r.rules().add(Dj.obj("name", RULE_PREFIX + "tier " + t, "system", "anomaly", "targets", targets, "base",
                    tierBase(a, t), "layers", l));
        }
    }

    private static void addRings(WfConfig.Resources r, List<List<JsonObject>> layers, String key, int peak,
            double density, IntFunction<JsonObject> core) {
        for (int t = 1; t <= peak; t++) {
            String ring = ZONE_PREFIX + key + "_t" + t;
            String inner = ZONE_PREFIX + key + "_core" + (t + 1);
            String outer = ZONE_PREFIX + key + "_core" + t;
            r.zones.put(outer, core.apply(t));
            if (t == peak) {
                ring = outer;
            } else {
                JsonArray sub = new JsonArray();
                sub.add(inner);
                r.zones.put(ring, Dj.obj("type", "subtract", "zone", outer, "subtract", sub));
            }
            layers.get(t - 1).add(Dj.obj("zone", ring, "weight", density));
        }
    }

    private static JsonArray doubles(List<Double> v) {
        JsonArray a = new JsonArray();
        v.forEach(a::add);
        return a;
    }

    /** Problems in the section itself (generated rules go through resource validation). */
    static List<String> validate(WfConfig.Anomalies a) {
        List<String> p = new ArrayList<>();
        java.util.function.Consumer<String> add = s -> p.add("anomalies: " + s);
        if (a.tiers != null && a.tiers.size() > TIERS) {
            add.accept(String.format("%d tiers given, there are %d", a.tiers.size(), TIERS));
        }
        if (a.tiers != null) {
            for (int i = 0; i < a.tiers.size(); i++) {
                if (a.tiers.get(i) < 0) {
                    add.accept(String.format("tier %d multiplier %s must be >= 0", i + 1, GoFmt.g(a.tiers.get(i))));
                }
            }
        }
        if (a.fields != null) {
            for (int i = 0; i < a.fields.size(); i++) {
                WfConfig.AnomalyField f = a.fields.get(i);
                if (f.radius <= 0) {
                    add.accept(String.format("field %d radius must be > 0", i));
                }
                if (f.peak != 0 && (f.peak < 1 || f.peak > TIERS)) {
                    add.accept(String.format("field %d peak %d must be 1-%d", i, f.peak, TIERS));
                }
                if (f.density < 0 || f.falloff < 0) {
                    add.accept(String.format("field %d density and falloff must be >= 0", i));
                }
            }
        }
        if (a.caves != null) {
            WfConfig.AnomalyCaves ca = a.caves;
            if (ca.count < 1 || ca.artefacts < 0 || ca.spacing < 0) {
                add.accept("caves count must be >= 1, artefacts and spacing >= 0");
            }
            // Go iterates this map in random order; sorted here.
            for (var e : new java.util.TreeMap<>(java.util.Map.of("tiers", nullToEmpty(ca.tiers), "tier_share",
                    nullToEmpty(ca.tierShare))).entrySet()) {
                double sum = 0.0;
                for (double v : e.getValue()) {
                    if (v < 0) {
                        add.accept("caves " + e.getKey() + " must be >= 0");
                    }
                    sum += v;
                }
                if (!e.getValue().isEmpty() && (e.getValue().size() != TIERS || sum <= 0)) {
                    add.accept(String.format("caves %s needs %d weights with a positive sum", e.getKey(), TIERS));
                }
            }
        }
        if (a.auto != null) {
            WfConfig.AnomalyAuto au = a.auto;
            if (au.cellSize < 0 || au.depth < 0 || au.density < 0 || au.warp < 0) {
                add.accept("auto cell_size, depth, density and warp must be >= 0");
            }
            if (au.share < 0 || au.share > 1) {
                add.accept(String.format("auto share %s must be in [0, 1]", GoFmt.g(au.share)));
            }
            if (au.peak != 0 && (au.peak < 1 || au.peak > TIERS)) {
                add.accept(String.format("auto peak %d must be 1-%d", au.peak, TIERS));
            }
            double size = orDefault(au.cellSize, 6000);
            if (orDefault(au.depth, 2000) > size / 2) {
                add.accept(String.format("auto depth %s is past half a cell (%s): the peak tier would never be reached",
                        GoFmt.g(orDefault(au.depth, 2000)), GoFmt.g(size / 2)));
            }
        }
        return p;
    }

    private static List<Double> nullToEmpty(List<Double> v) {
        return v == null ? List.of() : v;
    }
}
