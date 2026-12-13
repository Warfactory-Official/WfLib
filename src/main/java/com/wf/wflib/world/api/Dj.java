package com.wf.wflib.world.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BinaryOperator;

/** Density-function JSON builders (Go dfjson.go). Operand: Double constant, String reference, or JsonElement. */
public final class Dj {

    private Dj() {}

    public static JsonElement of(Object v) {
        return switch (v) {
            case JsonElement e -> e;
            case Number n -> new JsonPrimitive(n.doubleValue());
            case String s -> new JsonPrimitive(s);
            case Boolean b -> new JsonPrimitive(b);
            default -> throw new IllegalArgumentException("not density JSON: " + v);
        };
    }

    public static JsonObject obj(Object... kv) {
        JsonObject o = new JsonObject();
        for (int i = 0; i < kv.length; i += 2) {
            Object v = kv[i + 1];
            o.add((String) kv[i], v instanceof Integer n ? new JsonPrimitive(n) : v instanceof Long n ?
                    new JsonPrimitive(n) : of(v));
        }
        return o;
    }

    public static JsonObject two(String t, Object a, Object b) {
        return obj("type", t, "argument1", a, "argument2", b);
    }

    public static JsonObject one(String t, Object a) {
        return obj("type", t, "argument", a);
    }

    public static JsonObject add(Object a, Object b) {
        return two("minecraft:add", a, b);
    }

    public static JsonObject mul(Object a, Object b) {
        return two("minecraft:mul", a, b);
    }

    public static JsonObject min(Object a, Object b) {
        return two("minecraft:min", a, b);
    }

    public static JsonObject max(Object a, Object b) {
        return two("minecraft:max", a, b);
    }

    public static JsonObject abs(Object a) {
        return one("minecraft:abs", a);
    }

    public static JsonObject flatCache(Object a) {
        return one("minecraft:flat_cache", a);
    }

    public static JsonObject cache2d(Object a) {
        return one("minecraft:cache_2d", a);
    }

    public static JsonObject clamp(Object in, double lo, double hi) {
        return obj("type", "minecraft:clamp", "input", in, "min", lo, "max", hi);
    }

    public static JsonObject axis(String a) {
        return obj("type", "lithostitched:axis", "axis", a);
    }

    public static JsonObject marker() {
        return obj("type", "lithostitched:wrapped_marker");
    }

    public static JsonObject noise(String id, double xz) {
        return obj("type", "minecraft:noise", "noise", id, "xz_scale", xz, "y_scale", 0.0);
    }

    /** lithostitched codec requires all three axes. */
    public static JsonObject shift(Object in, Object sx, Object sz) {
        return obj("type", "lithostitched:shift", "input", in, "shift_x", sx, "shift_y", 0.0, "shift_z", sz);
    }

    /** Point = (location, value, derivative); locations ascend. */
    public static JsonObject spline(Object coord, List<double[]> pts) {
        for (int i = 1; i < pts.size(); i++) {
            if (pts.get(i)[0] < pts.get(i - 1)[0]) {
                throw new IllegalStateException("spline locations must ascend");
            }
        }
        if (pts.size() < 2) {
            throw new IllegalStateException("spline needs at least 2 points");
        }
        JsonArray list = new JsonArray();
        for (double[] p : pts) {
            list.add(obj("location", p[0], "value", p[1], "derivative", p[2]));
        }
        return obj("type", "minecraft:spline", "spline", obj("coordinate", coord, "points", list));
    }

    public static List<double[]> pts(double[]... p) {
        return List.of(p);
    }

    /** Balanced: shallow JSON, MC parses density functions recursively. */
    public static JsonElement fold(List<? extends JsonElement> nodes, BinaryOperator<JsonElement> f) {
        if (nodes.isEmpty()) {
            throw new IllegalStateException("fold needs at least one node");
        }
        List<JsonElement> items = new ArrayList<>(nodes);
        while (items.size() > 1) {
            List<JsonElement> next = new ArrayList<>();
            for (int i = 0; i + 1 < items.size(); i += 2) {
                next.add(f.apply(items.get(i), items.get(i + 1)));
            }
            if (items.size() % 2 == 1) {
                next.add(items.getLast());
            }
            items = next;
        }
        return items.getFirst();
    }
}
