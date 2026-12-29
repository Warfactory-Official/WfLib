package com.wf.wflib.world.gen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import com.wf.wflib.world.api.Dj;

/** Go sealevel.go + structures.go: reference files rewritten for lift, deeprock, vanilla structures. */
public final class Overrides {

    private Overrides() {}

    /** Reference worldgen data the pack layers onto: "vanilla" | "lithosphere". */
    public interface RefData {

        JsonElement read(String layer, String path);

        /** File names (not paths) under dir. */
        List<String> list(String layer, String dir);
    }

    static final int WORLD_MIN_Y = -64;
    /** final_density forced solid below. */
    static final int BOTTOM_SLIDE_TOP_Y = -40;
    /** Deepest stock floor (continents DeepOcean), sea 63, ocean_depth 0. */
    static final double STOCK_DEEP_FLOOR_Y = -5.0;

    /** Sea-relative y gradients; final_density/router slides, minecraft:y, surface vertical_gradient stay absolute. */
    static final List<String> LIFTED_FUNCTIONS = List.of("sloped_cheese", "depth", "caves/underground_rivers",
            "caves/entrance_caves", "caves/cavern");
    static final String NOISE_SETTINGS_PATH = "data/minecraft/worldgen/noise_settings/overworld.json";
    private static final String STRUCTURE_SET_DIR = "data/minecraft/worldgen/structure_set";

    static Map<String, JsonElement> lithosphere(WfConfig c, RefData ref) {
        int lift = c.lift();
        Map<String, JsonElement> out = new LinkedHashMap<>();
        if (lift == 0 && c.deeprockFloor == null && !c.isPlanet()) {
            return out;
        }
        for (String name : LIFTED_FUNCTIONS) {
            if (lift == 0) {
                break;
            }
            String path = "data/lithosphere/worldgen/density_function/" + name + ".json";
            JsonElement v = ref.read("lithosphere", path).deepCopy();
            if (liftGradients(v, lift) == 0) {
                throw new IllegalStateException(path + ": no y_clamped_gradient to lift");
            }
            out.put(path, v);
        }
        JsonObject settings = ref.read("lithosphere", NOISE_SETTINGS_PATH).deepCopy().getAsJsonObject();
        settings.addProperty("sea_level", c.seaLevel);
        if (liftAnchors(settings.get("surface_rule"), lift) == 0 && lift != 0) {
            throw new IllegalStateException(NOISE_SETTINGS_PATH + ": no y_above anchor to lift");
        }
        if (c.deeprockFloor != null) {
            insertDeeprock(settings, c);
        }
        out.put(NOISE_SETTINGS_PATH, settings);
        return out;
    }

    /** Deeprock rule right before the deepslate rule => bedrock and surface rules still win. */
    private static void insertDeeprock(JsonObject settings, WfConfig c) {
        JsonObject rule = settings.getAsJsonObject("surface_rule");
        JsonArray seq = rule.getAsJsonArray("sequence");
        for (int i = 0; i < seq.size(); i++) {
            if (!(seq.get(i) instanceof JsonObject cond) || !(cond.get("if_true") instanceof JsonObject grad) ||
                    !isType(grad, "vertical_gradient") || !"minecraft:deepslate".equals(str(grad.get("random_name")))) {
                continue;
            }
            JsonObject test;
            if (c.relative()) {
                test = RockGen.condition(c, "deeprock", "wflib:deeprock");
                cond.add("if_true", RockGen.condition(c, "deepslate", "minecraft:deepslate"));
            } else {
                int top = c.deeprockFloor;
                test = Dj.obj("type", "minecraft:vertical_gradient", "random_name", "wflib:deeprock",
                        "true_at_and_below", Dj.obj("absolute", top - RockGen.DEEPROCK_BLEND),
                        "false_at_and_above", Dj.obj("absolute", top));
            }
            JsonObject deeprock = Dj.obj("type", "minecraft:condition", "if_true", test, "then_run",
                    Dj.obj("type", "minecraft:block", "result_state", Dj.obj("Name", "wflib:deeprock", "Properties",
                            Dj.obj("axis", "y"))));
            JsonArray next = new JsonArray();
            for (int k = 0; k < seq.size(); k++) {
                if (k == i) {
                    next.add(deeprock);
                }
                next.add(seq.get(k));
            }
            rule.add("sequence", next);
            return;
        }
        throw new IllegalStateException(NOISE_SETTINGS_PATH + ": no top-level deepslate rule to put deeprock before");
    }

    private static String str(JsonElement e) {
        return e instanceof JsonPrimitive p && p.isString() ? p.getAsString() : null;
    }

    static boolean isType(JsonObject m, String t) {
        String s = str(m.get("type"));
        if (s == null) {
            s = "";
        }
        return (s.startsWith("minecraft:") ? s.substring("minecraft:".length()) : s).equals(t);
    }

    private static void walk(JsonElement v, Consumer<JsonObject> f) {
        if (v instanceof JsonObject o) {
            f.accept(o);
            for (var e : o.entrySet()) {
                walk(e.getValue(), f);
            }
        } else if (v instanceof JsonArray a) {
            for (JsonElement e : a) {
                walk(e, f);
            }
        }
    }

    private static double number(JsonElement e, String key) {
        if (!(e instanceof JsonPrimitive p) || !p.isNumber()) {
            throw new IllegalStateException(key + ": " + e + " is not a number");
        }
        return p.getAsDouble();
    }

    /** y_clamped_gradient(a->b) -> (a+lift -> b+lift); endpoint at WORLD_MIN_Y stays, value extrapolated. */
    private static int liftGradients(JsonElement v, int lift) {
        int[] n = { 0 };
        walk(v, m -> {
            if (!isType(m, "y_clamped_gradient")) {
                return;
            }
            double[] ys = { number(m.get("from_y"), "from_y"), number(m.get("to_y"), "to_y") };
            double[] vs = { number(m.get("from_value"), "from_value"), number(m.get("to_value"), "to_value") };
            for (int i = 0; i < 2; i++) {
                int j = 1 - i;
                if (ys[i] == WORLD_MIN_Y) {
                    vs[i] += (vs[j] - vs[i]) * (double) -lift / (ys[j] - ys[i]);
                } else {
                    ys[i] += lift;
                }
            }
            m.addProperty("from_y", (int) ys[0]);
            m.addProperty("to_y", (int) ys[1]);
            m.addProperty("from_value", vs[0]);
            m.addProperty("to_value", vs[1]);
            n[0]++;
        });
        return n[0];
    }

    /** Every y_above absolute anchor += lift; any other anchor kind refused. */
    private static int liftAnchors(JsonElement rule, int lift) {
        int[] n = { 0 };
        walk(rule, m -> {
            if (!isType(m, "y_above")) {
                return;
            }
            if (!(m.get("anchor") instanceof JsonObject a) || a.size() != 1 || !(a.get("absolute") instanceof
                    JsonPrimitive p) || !p.isNumber()) {
                throw new IllegalStateException("y_above anchor " + m.get("anchor") +
                        ": only absolute anchors are liftable");
            }
            a.addProperty("absolute", (int) p.getAsDouble() + lift);
            n[0]++;
        });
        return n[0];
    }

    /** Every vanilla structure set emptied unless vanilla_structures; placement kept (codec requires it). */
    static Map<String, JsonElement> structures(WfConfig c, RefData ref) {
        Map<String, JsonElement> out = new LinkedHashMap<>();
        if (c.vanillaStructures) {
            return out;
        }
        for (String name : ref.list("vanilla", STRUCTURE_SET_DIR)) {
            if (!name.endsWith(".json")) {
                continue;
            }
            String p = STRUCTURE_SET_DIR + "/" + name;
            JsonObject set = ref.read("vanilla", p).deepCopy().getAsJsonObject();
            set.add("structures", new JsonArray());
            out.put(p, set);
        }
        return out;
    }
}
