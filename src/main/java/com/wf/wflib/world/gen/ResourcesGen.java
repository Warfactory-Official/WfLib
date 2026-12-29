package com.wf.wflib.world.gen;

import static com.wf.wflib.world.api.GoFmt.sprint;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;

import com.wf.wflib.world.api.AllocationExtension;
import com.wf.wflib.world.api.AllocationExtensions;
import com.wf.wflib.world.api.AllocationSystem;
import com.wf.wflib.world.api.AllocationSystems;
import com.wf.wflib.world.api.Dj;
import com.wf.wflib.world.api.GoFmt;

/** Go resources.go: authoring zones/rules/paint -> resource_allocation JSON, and their validation. */
public final class ResourcesGen {

    private ResourcesGen() {}

    /** Alias -> canonical id, every registered {@link AllocationSystem}. */
    public static Map<String, String> systems() {
        Map<String, String> out = new TreeMap<>();
        AllocationSystems.all().forEach(sys -> out.put(sys.alias(), sys.id()));
        return out;
    }

    /** Canonical id -> cell size in chunks, systems rolling on cells > 1 chunk. */
    public static Map<String, Integer> defaultGrids() {
        Map<String, Integer> out = new TreeMap<>();
        AllocationSystems.all().stream().filter(sys -> sys.grid() > 1).forEach(sys -> out.put(sys.id(), sys.grid()));
        return out;
    }

    /** Systems whose cell holds one target. */
    public static boolean exclusive(String system) {
        AllocationSystem sys = AllocationSystems.byId(system);
        return sys == null || sys.exclusive();
    }

    /** Everything but the sugar (continent..ocean) is wflib-native; sugar compiles to density. */
    public static final Map<String, List<String>> ZONE_KEYS = new TreeMap<>();
    public static final Map<String, List<String>> ZONE_REQUIRED = new HashMap<>();
    static final List<String> NATIVE_ZONES = List.of("circle", "rect", "density", "noise", "cells", "intersect",
            "union", "multiply", "add", "blend", "subtract", "invert", "remap", "warp");

    static {
        ZONE_KEYS.put("circle", List.of("x", "z", "radius", "falloff"));
        ZONE_KEYS.put("rect", List.of("min_x", "min_z", "max_x", "max_z", "falloff"));
        ZONE_KEYS.put("density", List.of("function", "min", "max", "falloff", "y"));
        ZONE_KEYS.put("noise", List.of("noise", "xz_scale", "seed", "min", "max", "falloff"));
        ZONE_KEYS.put("cells", List.of("size", "jitter", "seed", "min", "max", "falloff"));
        ZONE_KEYS.put("intersect", List.of("zones"));
        ZONE_KEYS.put("union", List.of("zones"));
        ZONE_KEYS.put("multiply", List.of("zones"));
        ZONE_KEYS.put("add", List.of("zones"));
        ZONE_KEYS.put("blend", List.of("zones", "weights"));
        ZONE_KEYS.put("subtract", List.of("zone", "subtract"));
        ZONE_KEYS.put("invert", List.of("zone"));
        ZONE_KEYS.put("remap", List.of("zone", "low", "high"));
        ZONE_KEYS.put("warp", List.of("zone", "noise", "xz_scale", "amplitude", "seed"));
        ZONE_KEYS.put("continent", List.of("index", "falloff"));
        ZONE_KEYS.put("band", List.of("band", "falloff"));
        ZONE_KEYS.put("latitude", List.of("min", "max", "falloff"));
        ZONE_KEYS.put("land", List.of("falloff"));
        ZONE_KEYS.put("ocean", List.of("falloff"));
        ZONE_REQUIRED.put("circle", List.of("x", "z", "radius"));
        ZONE_REQUIRED.put("rect", List.of("min_x", "min_z", "max_x", "max_z"));
        ZONE_REQUIRED.put("density", List.of("function"));
        ZONE_REQUIRED.put("noise", List.of("noise"));
        ZONE_REQUIRED.put("cells", List.of("size"));
        ZONE_REQUIRED.put("intersect", List.of("zones"));
        ZONE_REQUIRED.put("union", List.of("zones"));
        ZONE_REQUIRED.put("multiply", List.of("zones"));
        ZONE_REQUIRED.put("add", List.of("zones"));
        ZONE_REQUIRED.put("blend", List.of("zones"));
        ZONE_REQUIRED.put("subtract", List.of("zone", "subtract"));
        ZONE_REQUIRED.put("invert", List.of("zone"));
        ZONE_REQUIRED.put("remap", List.of("zone", "low", "high"));
        ZONE_REQUIRED.put("warp", List.of("zone", "noise", "amplitude"));
        ZONE_REQUIRED.put("continent", List.of("index"));
        ZONE_REQUIRED.put("band", List.of("band"));
    }

    static boolean canonical(String id) {
        return AllocationSystems.byId(id) != null;
    }

    public static String systemId(String name) {
        return AllocationSystems.canonical(name);
    }

    public static String ruleLabel(JsonObject rule) {
        if (rule.get("name") instanceof JsonPrimitive n && n.isString() && !n.getAsString().isEmpty()) {
            return n.getAsString();
        }
        List<String> ts = new ArrayList<>();
        for (JsonElement t : list(rule.get("targets"))) {
            ts.add(sprint(t));
        }
        for (JsonElement e : list(rule.get("mix"))) {
            ts.add(sprint(e.getAsJsonObject().get("target")));
        }
        return systemId(sprint(rule.get("system"))) + " " + String.join(",", ts);
    }

    /** Go List(v): nil unless a JSON array. */
    static List<JsonElement> list(@Nullable JsonElement v) {
        List<JsonElement> out = new ArrayList<>();
        if (v instanceof JsonArray a) {
            a.forEach(out::add);
        }
        return out;
    }

    static boolean isList(@Nullable JsonElement v) {
        return v instanceof JsonArray;
    }

    static double num(@Nullable JsonElement v, double def) {
        return v instanceof JsonPrimitive p && p.isNumber() ? p.getAsDouble() : def;
    }

    private static double[] bandSpan(WfConfig c, String name) {
        double[] edges = Climate.bandEdges(c.bands);
        for (int i = 0; i < c.bands.size(); i++) {
            if (c.bands.get(i).name.equals(name)) {
                return new double[] { edges[i], edges[i + 1] };
            }
        }
        return null;
    }

    /** Continents-space slope at the coast, exact at the coastline only. */
    private static double coastUnitsPerBlock(double radius) {
        return Fields.COAST_SLOPE / (Fields.SKELETON_SCALE * radius);
    }

    /** Authoring zone -> wflib zone JSON; sugar falloffs are in blocks. */
    static JsonObject compileZone(WfConfig c, Layout layout, JsonObject zone) {
        String ns = c.namespace;
        String kind = zone.get("type") instanceof JsonPrimitive p && p.isString() ? p.getAsString() : "";
        double falloff = num(zone.get("falloff"), 0);
        if (NATIVE_ZONES.contains(kind)) {
            return zone.deepCopy();
        }
        switch (kind) {
            case "continent" -> {
                int idx = (int) num(zone.get("index"), -1);
                for (Layout.Continent ct : layout.continents) {
                    if (ct.index() == idx) {
                        return Dj.obj("type", "density", "function", ns + ":continent/" + idx, "min",
                                Fields.SEA_LEVEL, "falloff", falloff * coastUnitsPerBlock(ct.radius()));
                    }
                }
                throw new IllegalArgumentException("no continent " + idx);
            }
            case "band", "latitude" -> {
                double lo, hi;
                if (kind.equals("band")) {
                    List<JsonElement> names = isList(zone.get("band")) ? list(zone.get("band")) :
                            List.of(zone.get("band") == null ? JsonNull.INSTANCE : zone.get("band"));
                    lo = Double.POSITIVE_INFINITY;
                    hi = Double.NEGATIVE_INFINITY;
                    for (JsonElement n : names) {
                        double[] s = bandSpan(c, sprint(n));
                        if (s == null) {
                            List<String> have = c.bands.stream().map(b -> b.name).toList();
                            throw new IllegalArgumentException("no climate band \"" + sprint(n) + "\"; have " +
                                    GoFmt.list(have));
                        }
                        lo = Math.min(lo, s[0]);
                        hi = Math.max(hi, s[1]);
                    }
                } else {
                    lo = num(zone.get("min"), 0);
                    hi = num(zone.get("max"), 1);
                }
                JsonObject out = Dj.obj("type", "density", "function", ns + ":latitude", "falloff",
                        falloff / c.zoneRadius());
                if (lo > 0) {
                    out.addProperty("min", lo);
                }
                if (hi < 1) {
                    out.addProperty("max", hi);
                }
                return out;
            }
            case "land", "ocean" -> {
                JsonObject out = Dj.obj("type", "density", "function", ns + ":landmask", "falloff",
                        falloff * coastUnitsPerBlock(c.continentRadius()));
                out.addProperty(kind.equals("land") ? "min" : "max", Fields.SEA_LEVEL);
                return out;
            }
            default -> throw new IllegalArgumentException("unknown zone type \"" + kind + "\"");
        }
    }

    public static Map<String, JsonObject> compileZones(WfConfig c, Layout layout) {
        Map<String, JsonObject> out = new TreeMap<>();
        for (var e : c.resources.zones.entrySet()) {
            try {
                out.put(e.getKey(), compileZone(c, layout, e.getValue()));
            } catch (IllegalArgumentException x) {
                throw new IllegalArgumentException("zone \"" + e.getKey() + "\": " + x.getMessage(), x);
            }
        }
        return out;
    }

    public static JsonObject allocationJson(WfConfig c, Layout layout) {
        return json(c, layout);
    }

    static JsonObject json(WfConfig c, Layout layout) {
        WfConfig.Resources r = c.resources;
        JsonObject zones = new JsonObject();
        compileZones(c, layout).forEach(zones::add);
        JsonArray rules = new JsonArray();
        for (JsonObject rule : r.rules == null ? List.<JsonObject>of() : r.rules) {
            JsonArray layers = new JsonArray();
            for (JsonElement l : list(rule.get("layers"))) {
                JsonObject lm = l.getAsJsonObject();
                JsonObject out = new JsonObject();
                out.add("zone", lm.get("zone") == null ? JsonNull.INSTANCE : lm.get("zone"));
                out.addProperty("weight", num(lm.get("weight"), 0));
                if (lm.has("richness")) {
                    out.addProperty("richness", num(lm.get("richness"), 1));
                }
                layers.add(out);
            }
            JsonObject out = new JsonObject();
            out.addProperty("system", systemId(sprint(rule.get("system"))));
            out.add("targets", isList(rule.get("targets")) ? rule.get("targets").deepCopy() : JsonNull.INSTANCE);
            out.addProperty("base", num(rule.get("base"), 1));
            out.add("layers", layers);
            if (rule.has("richness")) {
                out.addProperty("richness", num(rule.get("richness"), 1));
            }
            if (rule.get("mode") instanceof JsonPrimitive m && m.isString() && m.getAsString().equals("assign")) {
                out.addProperty("mode", "assign");
                if (isList(rule.get("mix"))) {
                    JsonArray targets = new JsonArray(), shares = new JsonArray();
                    for (JsonElement e : list(rule.get("mix"))) {
                        JsonObject em = e.getAsJsonObject();
                        targets.add(em.get("target") == null ? JsonNull.INSTANCE : em.get("target"));
                        shares.add(num(em.get("share"), 1));
                    }
                    out.add("targets", targets);
                    out.add("shares", shares);
                }
                if (rule.has("select")) {
                    out.add("select", rule.get("select"));
                }
                if (rule.has("known")) {
                    out.addProperty("known", num(rule.get("known"), 0));
                }
                for (String key : List.of("count", "spacing")) {
                    if (rule.has(key)) {
                        out.addProperty(key, num(rule.get(key), 0));
                    }
                }
            }
            rules.add(out);
        }
        JsonObject out = new JsonObject();
        out.addProperty("dimension", r.dimension);
        out.add("zones", zones);
        out.add("rules", rules);
        JsonObject grids = new JsonObject();
        c.resourceGrids().forEach(grids::addProperty);
        out.add("grids", grids);
        if (layout.continents.size() > 1 && r.rules.stream().anyMatch(x -> x.has("count"))) {
            JsonArray continents = new JsonArray();
            layout.continents.forEach(x -> continents.add(c.namespace + ":continent/" + x.index()));
            out.add("continents", continents);
        }
        r.extensions.forEach((key, entries) -> {
            if (!entries.isEmpty()) {
                out.add(key, WfConfig.array(entries));
            }
        });
        if (!WfConfig.empty(r.anomalyCaves)) {
            out.add("anomaly_caves", WfConfig.array(r.anomalyCaves));
        }
        if (!WfConfig.empty(r.paint)) {
            JsonArray paint = new JsonArray();
            for (JsonObject p : r.paint) {
                JsonObject e = new JsonObject();
                e.addProperty("system", systemId(sprint(p.get("system"))));
                JsonElement t = p.get("target");
                e.add("target", t == null || t.isJsonNull() ? new JsonPrimitive("") : t);
                e.addProperty("richness", num(p.get("richness"), 1));
                e.add("chunks", p.get("chunks") == null ? JsonNull.INSTANCE : p.get("chunks"));
                if (p.has("known")) {
                    e.add("known", p.get("known"));
                }
                paint.add(e);
            }
            out.add("paint", paint);
        }
        return out;
    }

    static List<String> zoneRefs(JsonObject z) {
        List<String> out = new ArrayList<>();
        for (JsonElement e : list(z.get("zones"))) {
            out.add(sprint(e));
        }
        for (JsonElement e : list(z.get("subtract"))) {
            out.add(sprint(e));
        }
        if (z.has("zone") && !z.get("zone").isJsonNull()) {
            out.add(sprint(z.get("zone")));
        }
        return out;
    }

    /** Zone (authoring names) reads a density function somewhere below. */
    private static boolean underWarpDensity(WfConfig c, String name, Set<String> seen) {
        JsonObject z = c.resources.zones.get(name);
        if (z == null || !seen.add(name)) {
            return false;
        }
        String kind = z.get("type") instanceof JsonPrimitive p && p.isString() ? p.getAsString() : "";
        if (!NATIVE_ZONES.contains(kind) || kind.equals("density")) {
            return true;
        }
        for (String ref : zoneRefs(z)) {
            if (underWarpDensity(c, ref, seen)) {
                return true;
            }
        }
        return false;
    }

    /** Catalog: system -> target ids; null => targets unchecked; empty list for a system => that mod absent. */
    public static List<String> validate(WfConfig c, @Nullable Map<String, ? extends Set<String>> catalog) {
        WfConfig.Resources r = c.resources;
        List<String> p = new ArrayList<>();
        Consumer<String> add = p::add;
        for (String name : r.zones.keySet()) {
            JsonObject zone = r.zones.get(name);
            String kind = zone.get("type") instanceof JsonPrimitive tp && tp.isString() ? tp.getAsString() : "";
            List<String> allowed = ZONE_KEYS.get(kind);
            if (allowed == null) {
                add.accept(String.format("zone %s: unknown type %s; expected one of %s", GoFmt.q(name), GoFmt.q(kind),
                        GoFmt.list(new ArrayList<>(ZONE_KEYS.keySet()))));
                continue;
            }
            List<String> unknown = new ArrayList<>(), missing = new ArrayList<>();
            for (String k : new TreeMap<>(zone.asMap()).keySet()) {
                if (!k.equals("type") && !allowed.contains(k)) {
                    unknown.add(k);
                }
            }
            if (!unknown.isEmpty()) {
                add.accept(String.format("zone %s: unknown keys %s", GoFmt.q(name), GoFmt.list(unknown)));
            }
            for (String k : ZONE_REQUIRED.getOrDefault(kind, List.of())) {
                if (!zone.has(k)) {
                    missing.add(k);
                }
            }
            if (!missing.isEmpty()) {
                add.accept(String.format("zone %s: missing %s", GoFmt.q(name), GoFmt.list(missing)));
                continue;
            }
            for (String ref : zoneRefs(zone)) {
                if (!r.zones.containsKey(ref)) {
                    add.accept(String.format("zone %s: references unknown zone %s", GoFmt.q(name), GoFmt.q(ref)));
                }
            }
            if (isList(zone.get("weights")) && list(zone.get("weights")).size() != list(zone.get("zones")).size()) {
                add.accept(String.format("zone %s: %d weights for %d zones", GoFmt.q(name),
                        list(zone.get("weights")).size(), list(zone.get("zones")).size()));
            }
            if (zone.has("noise")) {
                JsonElement n = zone.get("noise");
                if (n instanceof JsonObject m) {
                    if (list(m.get("amplitudes")).isEmpty()) {
                        add.accept(String.format("zone %s: inline noise needs amplitudes", GoFmt.q(name)));
                    }
                    if (!m.has("first_octave")) {
                        add.accept(String.format("zone %s: inline noise needs first_octave", GoFmt.q(name)));
                    }
                } else if (!(n instanceof JsonPrimitive s && s.isString())) {
                    add.accept(String.format("zone %s: noise must be a noise id or {first_octave, amplitudes}",
                            GoFmt.q(name)));
                }
            }
            if (kind.equals("cells") && num(zone.get("size"), 0) <= 0) {
                add.accept(String.format("zone %s: cells size must be > 0", GoFmt.q(name)));
            }
            if (kind.equals("remap") && num(zone.get("low"), 0) == num(zone.get("high"), 1)) {
                add.accept(String.format("zone %s: remap low == high", GoFmt.q(name)));
            }
            if (kind.equals("warp") && underWarpDensity(c, sprint(zone.get("zone")), new HashSet<>())) {
                add.accept(String.format("zone %s: warped zones cannot read density (continent, band, latitude, land, " +
                        "ocean, density)", GoFmt.q(name)));
            }
            if (kind.equals("continent")) {
                int i = (int) num(zone.get("index"), -1);
                if (i < 0 || i >= c.continents) {
                    add.accept(String.format("zone %s: continent %d out of range 0..%d", GoFmt.q(name), i,
                            c.continents - 1));
                }
            }
            if (kind.equals("band")) {
                List<JsonElement> names = isList(zone.get("band")) ? list(zone.get("band")) :
                        List.of(zone.get("band"));
                for (JsonElement n : names) {
                    if (bandSpan(c, sprint(n)) == null) {
                        add.accept(String.format("zone %s: no climate band %s", GoFmt.q(name), GoFmt.q(sprint(n))));
                    }
                }
            }
            if (num(zone.get("falloff"), 0) < 0) {
                add.accept(String.format("zone %s: falloff must be >= 0", GoFmt.q(name)));
            }
            if (kind.equals("circle") && num(zone.get("radius"), 0) < 0) {
                add.accept(String.format("zone %s: radius must be >= 0", GoFmt.q(name)));
            }
        }
        TargetCheck check = (label, system, targets) -> {
            Set<String> ids = catalog == null ? null : catalog.get(system);
            if (ids != null && !ids.isEmpty()) {
                for (String t : targets) {
                    if (!t.equals("*") && !ids.contains(t)) {
                        add.accept(String.format("%s: %s is not a known %s target", label, GoFmt.q(t), system));
                    }
                }
            }
        };
        List<JsonObject> rules = r.rules == null ? List.of() : r.rules;
        for (int i = 0; i < rules.size(); i++) {
            JsonObject rule = rules.get(i);
            String label = rule.get("name") instanceof JsonPrimitive n && n.isString() ? n.getAsString() : "rule " + i;
            boolean assign = rule.get("mode") instanceof JsonPrimitive m && m.isString() && m.getAsString()
                    .equals("assign");
            List<String> missing = new ArrayList<>();
            for (String k : List.of("system", "targets")) {
                if (!rule.has(k) && !(k.equals("targets") && assign && rule.has("mix") && !rule.get("mix")
                        .isJsonNull())) {
                    missing.add(k);
                }
            }
            if (!missing.isEmpty()) {
                add.accept(String.format("%s: missing %s", label, GoFmt.list(missing)));
                continue;
            }
            List<String> extra = new ArrayList<>();
            for (String k : new TreeMap<>(rule.asMap()).keySet()) {
                if (!List.of("system", "targets", "base", "layers", "name", "mode", "richness", "mix", "select",
                        "known", "count", "spacing").contains(k)) {
                    extra.add(k);
                }
            }
            if (!extra.isEmpty()) {
                add.accept(String.format("%s: unknown keys %s", label, GoFmt.list(extra)));
            }
            String system = systemId(sprint(rule.get("system")));
            if (!canonical(system)) {
                add.accept(String.format("%s: unknown system %s; expected one of %s or canonical ids", label,
                        GoFmt.q(sprint(rule.get("system"))), GoFmt.list(new ArrayList<>(systems().keySet()))));
                continue;
            }
            List<String> targets = new ArrayList<>();
            for (JsonElement t : list(rule.get("targets"))) {
                targets.add(sprint(t));
            }
            if (rule.has("mode")) {
                String mode = sprint(rule.get("mode"));
                if (!mode.equals("weight") && !mode.equals("assign")) {
                    add.accept(String.format("%s: mode %s; expected weight or assign", label, mode));
                }
            }
            if (!assign) {
                for (String k : List.of("mix", "select", "known", "count", "spacing")) {
                    if (rule.has(k)) {
                        add.accept(String.format("%s: %s needs mode assign", label, k));
                    }
                }
            }
            if (isList(rule.get("mix"))) {
                if (rule.has("targets") && !rule.get("targets").isJsonNull()) {
                    add.accept(String.format("%s: targets and mix both set", label));
                }
                targets = new ArrayList<>();
                for (JsonElement e : list(rule.get("mix"))) {
                    JsonObject em = e instanceof JsonObject o ? o : new JsonObject();
                    targets.add(sprint(em.get("target")));
                    if (num(em.get("share"), 1) <= 0) {
                        add.accept(String.format("%s: mix share must be > 0", label));
                    }
                }
            }
            if (targets.isEmpty()) {
                add.accept(String.format("%s: no targets", label));
            }
            if (assign && targets.contains("*")) {
                add.accept(String.format("%s: assign rules cannot target \"*\"", label));
            }
            if (targets.contains("")) {
                if (!assign || !exclusive(system)) {
                    add.accept(String.format("%s: empty target needs mode assign on a one-per-cell system", label));
                }
                targets.removeIf(String::isEmpty);
            }
            if (rule.has("select") && !r.zones.containsKey(sprint(rule.get("select")))) {
                add.accept(String.format("%s: unknown select zone %s", label, GoFmt.q(sprint(rule.get("select")))));
            }
            if (rule.has("known") && !(num(rule.get("known"), -1) >= 0 && num(rule.get("known"), -1) <= 1)) {
                add.accept(String.format("%s: known must be a number in [0, 1]", label));
            }
            if (rule.has("count")) {
                double n = num(rule.get("count"), -1);
                if (!(n >= 1 && n <= 10000 && n == Math.rint(n))) {
                    add.accept(String.format("%s: count must be an integer in [1, 10000]", label));
                }
                if (!exclusive(system)) {
                    add.accept(String.format("%s: count needs an exclusive system", label));
                }
            }
            if (rule.has("spacing")) {
                if (!(num(rule.get("spacing"), -1) >= 0)) {
                    add.accept(String.format("%s: spacing must be >= 0", label));
                }
                if (!rule.has("count")) {
                    add.accept(String.format("%s: spacing needs count", label));
                }
            }
            if (num(rule.get("base"), 1) < 0) {
                add.accept(String.format("%s: base must be >= 0", label));
            }
            if (num(rule.get("richness"), 1) < 0) {
                add.accept(String.format("%s: richness must be >= 0", label));
            }
            for (JsonElement l : list(rule.get("layers"))) {
                JsonObject lm = l instanceof JsonObject o ? o : new JsonObject();
                if (!r.zones.containsKey(sprint(lm.get("zone")))) {
                    add.accept(String.format("%s: unknown zone %s", label, GoFmt.q(sprint(lm.get("zone")))));
                }
                if (num(lm.get("weight"), -1) < 0) {
                    add.accept(String.format("%s: layer weight must be >= 0", label));
                }
                if (num(lm.get("richness"), 1) < 0) {
                    add.accept(String.format("%s: layer richness must be >= 0", label));
                }
                for (String k : new TreeMap<>(lm.asMap()).keySet()) {
                    if (!List.of("zone", "weight", "richness").contains(k)) {
                        add.accept(String.format("%s: layer key %s unknown", label, GoFmt.q(k)));
                    }
                }
            }
            check.check(label, system, targets);
        }
        List<JsonObject> paint = r.paint == null ? List.of() : r.paint;
        for (int i = 0; i < paint.size(); i++) {
            JsonObject pt = paint.get(i);
            String label = "paint " + i;
            String system = systemId(sprint(pt.get("system")));
            if (!canonical(system)) {
                add.accept(String.format("%s: unknown system %s", label, GoFmt.q(sprint(pt.get("system")))));
                continue;
            }
            for (String k : new TreeMap<>(pt.asMap()).keySet()) {
                if (!List.of("system", "target", "richness", "chunks", "known").contains(k)) {
                    add.accept(String.format("%s: unknown key %s", label, GoFmt.q(k)));
                }
            }
            if (pt.get("target") instanceof JsonPrimitive t && t.isString() && !t.getAsString().isEmpty()) {
                check.check(label, system, List.of(t.getAsString()));
            }
            if (pt.has("known") && !(pt.get("known") instanceof JsonPrimitive b && b.isBoolean())) {
                add.accept(String.format("%s: known must be true or false", label));
            }
            if (num(pt.get("richness"), 1) < 0) {
                add.accept(String.format("%s: richness must be >= 0", label));
            }
            for (JsonElement ch : list(pt.get("chunks"))) {
                if (list(ch).size() != 2) {
                    add.accept(String.format("%s: chunk %s is not [x, z]", label, GoFmt.v(ch)));
                    break;
                }
            }
        }
        if (r.grids != null) {
            for (var e : r.grids.entrySet()) {
                if (!defaultGrids().containsKey(systemId(e.getKey())) || e.getValue() <= 0) {
                    add.accept(String.format("grids: %s = %d; systems %s, cells > 0", GoFmt.q(e.getKey()), e.getValue(),
                            GoFmt.list(new ArrayList<>(defaultGrids().keySet()))));
                }
            }
        }
        for (AllocationExtension<?> ext : AllocationExtensions.all()) {
            List<JsonObject> entries = r.extensions.get(ext.key());
            if (entries != null) {
                ext.validate(entries, catalog, add);
            }
        }
        return p;
    }

    private interface TargetCheck {
        void check(String label, String system, List<String> targets);
    }

    /** zone type -> [allowed, required], for editors. */
    public static Map<String, List<List<String>>> zoneKeys() {
        Map<String, List<List<String>>> out = new LinkedHashMap<>();
        ZONE_KEYS.forEach((k, v) -> out.put(k, List.of(v, ZONE_REQUIRED.getOrDefault(k, List.of()))));
        return out;
    }
}
