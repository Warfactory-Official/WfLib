package com.wf.wflib.tutorial;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Tutorial JSON -> {@link Script}. Actions of a step run on a cursor only {@code wait} moves; a step ends once everything
 * it started has finished. Unknown keys and actions are errors.
 */
public final class ScriptParser {
    /** One block of a structure file, relative to its corner. */
    public record Block(int x, int y, int z, String state, @Nullable CompoundTag nbt) {
    }

    private static final int MAX_SIZE = 48;
    private static final int OUTLINE_RGB = 0xA9D46C;
    private static final int CAMERA_TICKS = 20;
    private static final int READ_BASE = 30;
    private static final float READ_PER_CHAR = 1.1f;
    private static final float HINT_ITEM = 0.6f;

    private final ResourceLocation id;
    private final Function<ResourceLocation, List<Block>> structures;
    private final List<Script.Step> steps = new ArrayList<>();
    private final List<Script.Placement> placements = new ArrayList<>();
    private final List<Script.Caption> captions = new ArrayList<>();
    private final List<Script.Outline> outlines = new ArrayList<>();
    private final List<Script.Line> lines = new ArrayList<>();
    private final List<Script.Sound> sounds = new ArrayList<>();
    private final Map<String, Cast> cast = new LinkedHashMap<>();
    private final List<Script.Actor> actors = new ArrayList<>();
    private CameraTrack camera;
    private int cursor;
    private int busy;

    private static final class Cast {
        Script.Kind kind;
        String value;
        CompoundTag nbt;
        int start;
        float scale;
        boolean ticks;
        final List<Script.Move> moves = new ArrayList<>();

        Script.Actor end(int time) {
            return new Script.Actor(kind, value, nbt, start, time, scale, false, ticks, List.copyOf(moves));
        }
    }

    private ScriptParser(ResourceLocation id, Function<ResourceLocation, List<Block>> structures) {
        this.id = id;
        this.structures = structures;
    }

    /** @throws IllegalArgumentException naming the offending step and action. */
    public static Script parse(ResourceLocation id, JsonObject json, Function<ResourceLocation, List<Block>> structures) {
        return new ScriptParser(id, structures).run(json);
    }

    private Script run(JsonObject json) {
        Fields f = new Fields(json);
        String title = f.string("title");
        int[] size = f.ints("size", 3);
        for (int s : size) {
            check(s >= 1 && s <= MAX_SIZE, "size: 1.." + MAX_SIZE);
        }
        floor(f, size);
        float[] view = {35, 28, 1, size[0] / 2f, size[1] * 0.4f, size[2] / 2f};
        if (f.has("camera")) {
            Fields c = new Fields(f.object("camera"));
            override(view, view(c));
            c.done();
        }
        camera = new CameraTrack(view);
        JsonArray list = f.array("steps");
        check(!list.isEmpty(), "steps: empty");
        f.done();
        for (int s = 0; s < list.size(); s++) {
            Fields step = new Fields(list.get(s).getAsJsonObject());
            steps.add(new Script.Step(step.string("title"), cursor));
            JsonArray actions = step.array("actions");
            step.done();
            for (int a = 0; a < actions.size(); a++) {
                try {
                    Fields action = new Fields(actions.get(a).getAsJsonObject());
                    act(action);
                    action.done();
                } catch (RuntimeException e) {
                    throw new IllegalArgumentException("steps[" + s + "].actions[" + a + "]: " + e.getMessage(), e);
                }
            }
            cursor = busy = Math.max(cursor, busy);
        }
        check(cursor > 0, "no running time");
        for (Cast c : cast.values()) {
            actors.add(c.end(Integer.MAX_VALUE));
        }
        placements.sort(Comparator.comparingInt(Script.Placement::time));
        return new Script(id, title, size[0], size[1], size[2], cursor, List.copyOf(steps), List.copyOf(placements),
                List.copyOf(captions), List.copyOf(outlines), List.copyOf(lines), List.copyOf(sounds), List.copyOf(actors), camera);
    }

    /** One state, or two for a checkerboard, under the scene at y = -1. */
    private void floor(Fields f, int[] size) {
        if (!f.has("floor")) {
            return;
        }
        JsonElement e = f.take("floor");
        String a = e.isJsonArray() ? e.getAsJsonArray().get(0).getAsString() : e.getAsString();
        String b = e.isJsonArray() ? e.getAsJsonArray().get(1).getAsString() : a;
        for (int x = 0; x < size[0]; x++) {
            for (int z = 0; z < size[2]; z++) {
                placements.add(new Script.Placement(0, x, -1, z, (x + z) % 2 == 0 ? a : b, null, false));
            }
        }
    }

    private void act(Fields f) {
        String type = f.string("do");
        switch (type) {
            case "wait" -> {
                cursor = f.has("ticks") ? cursor + f.positive("ticks") : Math.max(cursor, busy);
                busy = Math.max(busy, cursor);
            }
            case "set" -> set(f);
            case "structure" -> structure(f);
            case "text" -> caption(f, null);
            case "input" -> {
                String item = f.string("item", null);
                caption(f, f.string("key"));
                Script.Caption c = captions.getLast();
                if (item != null) {
                    check(c.at() != null, "item needs at");
                    float[] at = {c.at().x, c.at().y, c.at().z, 0};
                    actors.add(new Script.Actor(Script.Kind.ITEM, item, null, c.start(), c.end(), HINT_ITEM, true, false,
                            List.of(new Script.Move(c.start(), c.start(), at, at))));
                }
            }
            case "outline" -> {
                float[][] box = box(f);
                int ticks = f.positive("ticks", 40);
                outlines.add(new Script.Outline(cursor, cursor + ticks, new Vector3f(box[0]), new Vector3f(box[1]),
                        color(f)));
                occupy(ticks);
            }
            case "line" -> {
                int ticks = f.positive("ticks", 40);
                lines.add(new Script.Line(cursor, cursor + ticks, new Vector3f(f.floats("from", 3)),
                        new Vector3f(f.floats("to", 3)), color(f)));
                occupy(ticks);
            }
            case "sound" -> {
                boolean loop = f.has("ticks");
                int ticks = f.positive("ticks", 1);
                sounds.add(new Script.Sound(cursor, cursor + ticks, f.string("sound"), f.number("volume", 1),
                        f.number("pitch", 1), loop));
                occupy(loop ? ticks : 0);
            }
            case "camera" -> {
                int ticks = f.positive("ticks", CAMERA_TICKS);
                camera.move(cursor, ticks, view(f));
                occupy(ticks);
            }
            case "entity", "item", "model" -> spawn(f, Script.Kind.valueOf(type.toUpperCase(Locale.ROOT)));
            case "move" -> {
                Cast c = cast(f);
                float[] from = new float[4];
                c.end(Integer.MAX_VALUE).at(cursor, from);
                float[] to = from.clone();
                if (f.has("at")) {
                    System.arraycopy(f.floats("at", 3), 0, to, 0, 3);
                }
                to[3] = f.number("yaw", to[3]);
                int ticks = f.positive("ticks", 20);
                c.moves.add(new Script.Move(cursor, cursor + ticks, from, to));
                occupy(ticks);
            }
            case "remove" -> {
                String name = f.string("id");
                Cast c = cast.remove(name);
                check(c != null, "no actor " + name);
                actors.add(c.end(cursor));
            }
            default -> throw new IllegalArgumentException("unknown action " + type);
        }
    }

    /** One block ({@code at}) or a filled box ({@code from}, {@code to}), bottom up, {@code stagger} ticks apart. */
    private void set(Fields f) {
        int[] from = f.ints(f.has("at") ? "at" : "from", 3);
        int[] to = f.has("to") ? f.ints("to", 3) : from;
        String state = f.string("block");
        CompoundTag nbt = f.nbt();
        boolean drop = f.bool("drop", !state.equals("minecraft:air"));
        int stagger = f.count("stagger", 1);
        int time = cursor;
        for (int y = Math.min(from[1], to[1]); y <= Math.max(from[1], to[1]); y++) {
            for (int z = Math.min(from[2], to[2]); z <= Math.max(from[2], to[2]); z++) {
                for (int x = Math.min(from[0], to[0]); x <= Math.max(from[0], to[0]); x++) {
                    placements.add(new Script.Placement(time, x, y, z, state, nbt, drop));
                    time += stagger;
                }
            }
        }
        occupy(time - stagger - cursor + (drop ? Script.DROP : 0));
    }

    private void structure(Fields f) {
        List<Block> blocks = new ArrayList<>(structures.apply(Ids.parse(f.string("id"))));
        int[] at = f.has("at") ? f.ints("at", 3) : new int[3];
        boolean drop = f.bool("drop", true);
        int stagger = f.count("stagger", 1);
        blocks.sort(Comparator.comparingInt(Block::y).thenComparingInt(Block::z).thenComparingInt(Block::x));
        int time = cursor;
        for (Block b : blocks) {
            placements.add(new Script.Placement(time, at[0] + b.x, at[1] + b.y, at[2] + b.z, b.state, b.nbt, drop));
            time += stagger;
        }
        occupy(Math.max(0, time - stagger - cursor) + (drop ? Script.DROP : 0));
    }

    private void caption(Fields f, @Nullable String key) {
        String text = key == null ? f.string("text") : f.string("text", "");
        int ticks = f.positive("ticks", READ_BASE + Math.round(text.length() * READ_PER_CHAR));
        captions.add(new Script.Caption(cursor, cursor + ticks, text, f.has("at") ? new Vector3f(f.floats("at", 3)) : null,
                key, key != null && f.bool("sneak", false)));
        occupy(ticks);
    }

    private void spawn(Fields f, Script.Kind kind) {
        String name = f.string("id");
        check(!cast.containsKey(name), "actor " + name + " exists");
        Cast c = new Cast();
        c.kind = kind;
        c.value = f.string(kind == Script.Kind.ENTITY ? "type" : kind == Script.Kind.ITEM ? "item" : "model");
        c.nbt = kind == Script.Kind.ENTITY ? f.nbt() : null;
        c.start = cursor;
        c.scale = kind == Script.Kind.ENTITY ? 1 : f.number("scale", 1);
        c.ticks = kind == Script.Kind.ENTITY && f.bool("tick", false);
        float[] at = Arrays.copyOf(f.floats("at", 3), 4);
        at[3] = f.number("yaw", 0);
        c.moves.add(new Script.Move(cursor, cursor, at, at));
        cast.put(name, c);
    }

    private Cast cast(Fields f) {
        String name = f.string("id");
        Cast c = cast.get(name);
        check(c != null, "no actor " + name);
        return c;
    }

    private void occupy(int ticks) {
        busy = Math.max(busy, cursor + ticks);
    }

    /** Whole cells {@code from}..{@code to} inclusive, or the cell {@code at}. */
    private static float[][] box(Fields f) {
        int[] from = f.ints(f.has("at") ? "at" : "from", 3);
        int[] to = f.has("to") ? f.ints("to", 3) : from;
        float[][] out = new float[2][3];
        for (int i = 0; i < 3; i++) {
            out[0][i] = Math.min(from[i], to[i]);
            out[1][i] = Math.max(from[i], to[i]) + 1;
        }
        return out;
    }

    private static int color(Fields f) {
        return f.has("color") ? Integer.decode(f.string("color")) : OUTLINE_RGB;
    }

    private static float[] view(Fields f) {
        float[] out = new float[CameraTrack.SIZE];
        Arrays.fill(out, Float.NaN);
        out[CameraTrack.YAW] = f.number("yaw", Float.NaN);
        out[CameraTrack.PITCH] = f.number("pitch", Float.NaN);
        out[CameraTrack.ZOOM] = f.number("zoom", Float.NaN);
        if (f.has("focus")) {
            System.arraycopy(f.floats("focus", 3), 0, out, CameraTrack.FOCUS, 3);
        }
        return out;
    }

    private static void override(float[] base, float[] with) {
        for (int i = 0; i < base.length; i++) {
            base[i] = Float.isNaN(with[i]) ? base[i] : with[i];
        }
    }

    private static void check(boolean ok, String message) {
        if (!ok) {
            throw new IllegalArgumentException(message);
        }
    }

    /** JSON object whose unread keys are an error. */
    private static final class Fields {
        private final JsonObject json;
        private final Set<String> read = new HashSet<>();

        Fields(JsonObject json) {
            this.json = json;
        }

        boolean has(String key) {
            return json.has(key);
        }

        JsonElement take(String key) {
            read.add(key);
            JsonElement e = json.get(key);
            check(e != null, "missing " + key);
            return e;
        }

        String string(String key) {
            return take(key).getAsString();
        }

        String string(String key, @Nullable String fallback) {
            return has(key) ? string(key) : fallback;
        }

        float number(String key, float fallback) {
            return has(key) ? take(key).getAsFloat() : fallback;
        }

        boolean bool(String key, boolean fallback) {
            return has(key) ? take(key).getAsBoolean() : fallback;
        }

        int count(String key, int fallback) {
            int n = has(key) ? take(key).getAsInt() : fallback;
            check(n >= 0, key + " < 0");
            return n;
        }

        int positive(String key) {
            int n = take(key).getAsInt();
            check(n > 0, key + " <= 0");
            return n;
        }

        int positive(String key, int fallback) {
            return has(key) ? positive(key) : fallback;
        }

        float[] floats(String key, int n) {
            JsonArray a = array(key);
            check(a.size() == n, key + ": " + n + " numbers");
            float[] out = new float[n];
            for (int i = 0; i < n; i++) {
                out[i] = a.get(i).getAsFloat();
            }
            return out;
        }

        int[] ints(String key, int n) {
            float[] a = floats(key, n);
            int[] out = new int[n];
            for (int i = 0; i < n; i++) {
                out[i] = (int) a[i];
                check(out[i] == a[i], key + ": whole numbers");
            }
            return out;
        }

        JsonArray array(String key) {
            return take(key).getAsJsonArray();
        }

        JsonObject object(String key) {
            return take(key).getAsJsonObject();
        }

        @Nullable
        CompoundTag nbt() {
            if (!has("nbt")) {
                return null;
            }
            try {
                return TagParser.parseTag(string("nbt"));
            } catch (CommandSyntaxException e) {
                throw new IllegalArgumentException("nbt: " + e.getMessage(), e);
            }
        }

        void done() {
            for (String key : json.keySet()) {
                check(read.contains(key), "unknown key " + key);
            }
        }
    }
}
