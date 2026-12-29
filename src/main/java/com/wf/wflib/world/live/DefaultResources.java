package com.wf.wflib.world.live;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.wf.wflib.world.WorldSystem;
import com.wf.wflib.world.api.ResourceGenerator;
import com.wf.wflib.world.gen.ResourcesGen;
import com.wf.wflib.world.gen.WfConfig;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Resource rules of a new world's starting config, from the first {@link ResourceGenerator} supplying any. */
public final class DefaultResources {

    private DefaultResources() {}

    /** Valid against the catalog; null => none supplied, or the generator failed (logged). */
    @Nullable
    public static JsonObject of(Iterable<ResourceGenerator> generators, JsonObject catalog,
            Map<String, Set<String>> catalogIds) {
        for (ResourceGenerator g : generators) {
            try {
                JsonObject raw = g.defaultResources(catalog.deepCopy());
                if (raw == null) {
                    continue;
                }
                JsonObject out = prune(raw, catalogIds);
                WfConfig trial = WfConfig.defaults();
                apply(trial, out);
                List<String> problems = ResourcesGen.validate(trial, catalogIds);
                if (!problems.isEmpty()) {
                    throw new IllegalStateException(String.join("; ", problems));
                }
                return out;
            } catch (RuntimeException e) {
                WorldSystem.LOGGER.error("{}: default resources failed, new worlds get no resource rules",
                        g.getClass().getName(), e);
                return null;
            }
        }
        return null;
    }

    public static void apply(WfConfig c, JsonObject resources) {
        c.resources = WfConfig.GSON.fromJson(resources, WfConfig.Resources.class);
    }

    /**
     * Drops targets the catalog lacks (no catalog => all of the system's), then rules left without any. A system left
     * without a target-assigning rule it had also loses its suppression (empty assign; base 0 weight, no layers).
     */
    public static JsonObject prune(JsonObject resources, Map<String, Set<String>> catalogIds) {
        JsonObject out = resources.deepCopy();
        Set<String> dropped = new TreeSet<>();
        Set<String> lost = new HashSet<>(), assigned = new HashSet<>();
        List<JsonObject> kept = new ArrayList<>();
        for (JsonElement r : out.getAsJsonArray("rules")) {
            JsonObject rule = r.getAsJsonObject();
            String system = ResourcesGen.systemId(rule.get("system").getAsString());
            boolean mix = rule.get("mix") instanceof JsonArray;
            boolean assign = rule.has("mode") && rule.get("mode").getAsString().equals("assign");
            Set<String> ids = catalogIds.getOrDefault(system, Set.of());
            JsonArray entries = new JsonArray();
            boolean named = false, missing = false;
            for (JsonElement e : rule.getAsJsonArray(mix ? "mix" : "targets")) {
                String t = (mix ? e.getAsJsonObject().get("target") : e).getAsString();
                if (t.isEmpty() || t.equals("*") || ids.contains(t)) {
                    entries.add(e);
                    named |= !t.isEmpty();
                } else {
                    dropped.add(system + " " + t);
                    missing = true;
                }
            }
            if (entries.isEmpty() || missing && !named) {
                if (assign) {
                    lost.add(system);
                }
                continue;
            }
            rule.add(mix ? "mix" : "targets", entries);
            if (assign) {
                if (named) {
                    assigned.add(system);
                }
            }
            kept.add(rule);
        }
        lost.removeAll(assigned);
        JsonArray rules = new JsonArray();
        for (JsonObject rule : kept) {
            boolean suppression = rule.has("mode") ? emptyOnly(rule)
                    : rule.has("base") && rule.get("base").getAsDouble() == 0 && !rule.has("layers");
            if (!suppression || !lost.contains(ResourcesGen.systemId(rule.get("system").getAsString()))) {
                rules.add(rule);
            }
        }
        out.add("rules", rules);
        if (!dropped.isEmpty()) {
            WorldSystem.LOGGER.warn("default resources: targets absent from this instance: {}", dropped);
        }
        return out;
    }

    private static boolean emptyOnly(JsonObject rule) {
        return rule.get("targets") instanceof JsonArray t && t.size() == 1 && t.get(0).getAsString().isEmpty();
    }
}
