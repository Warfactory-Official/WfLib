package com.wf.wflib.pda.client.theme;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.wf.wflib.ui.api.theme.PdaTheme;
import com.wf.wflib.ui.api.theme.ThemeSkin;
import com.wf.wflib.ui.api.theme.ThemeSkin.Ctl;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.resources.ResourceLocation;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/** {@code pda_themes/<id>.json} => {@link PdaTheme}. Missing or malformed required key => {@link JsonParseException}. */
public final class PdaThemeJson {
    public static final int DEFAULT_ORDER = 100;

    public record Entry(int order, PdaTheme theme) {
    }

    private PdaThemeJson() {
    }

    public static Entry parse(String id, JsonObject json) {
        JsonObject c = object(json, "colors");
        int back = color(c, "back");
        int bar = color(c, "bar");
        int panel = color(c, "panel");
        int hover = color(c, "hover");
        int press = color(c, "press");
        int edge = color(c, "edge");
        int hi = color(c, "hi");
        int text = color(c, "text");
        int dim = color(c, "dim");
        int accent = color(c, "accent");
        int alert = color(c, "alert");
        int field = color(c, "field");
        int caret = color(c, "caret");
        int select = color(c, "select");
        ThemeSkin skin = skin(json.has("skin") ? object(json, "skin") : new JsonObject(), edge, back, text, dim);
        PdaTheme theme = new PdaTheme(id, string(json, "name"), back, bar, panel, hover, press, edge, hi, text, dim, accent,
                alert, field, caret, select,
                unit(json, "scanlines", PdaTheme.MAX_SCANLINES), unit(json, "vignette", PdaTheme.MAX_VIGNETTE),
                unit(json, "noise", PdaTheme.MAX_NOISE), unit(json, "flicker", PdaTheme.MAX_FLICKER),
                unit(json, "gleam", PdaTheme.MAX_GLEAM), json.has("backTop") ? color(json, "backTop") : 0,
                json.has("backBottom") ? color(json, "backBottom") : 0, json.has("font") ? location(json, "font") : null,
                skin, json.has("ore") ? object(json, "ore") : new JsonObject());
        return new Entry(integer(json, "order", DEFAULT_ORDER), theme);
    }

    private static ThemeSkin skin(JsonObject s, int edge, int back, int text, int dim) {
        Map<Ctl, Integer> controls = new EnumMap<>(Ctl.class);
        controls.put(Ctl.CARD_LINE, edge & 0xFFFFFF | 0x33000000);
        controls.put(Ctl.SCROLL_TRACK, back);
        controls.put(Ctl.SCROLL_ARROW, dim);
        controls.put(Ctl.SCROLL_THUMB, text);
        controls.put(Ctl.SLIDER_TRACK, edge);
        controls.put(Ctl.SLIDER_FILL, text);
        controls.put(Ctl.SLIDER_THUMB, dim);
        controls.put(Ctl.SLIDER_NOTCH, edge);
        if (s.has("controls")) {
            JsonObject given = object(s, "controls");
            for (String key : given.keySet()) {
                Ctl ctl = null;
                for (Ctl candidate : Ctl.values()) {
                    if (candidate.key.equals(key)) {
                        ctl = candidate;
                    }
                }
                if (ctl == null) {
                    throw new JsonParseException("unknown control colour: " + key);
                }
                controls.put(ctl, color(given, key));
            }
        }
        return new ThemeSkin(s.has("button") ? plate(object(s, "button"), edge) : null,
                s.has("panel") ? plate(object(s, "panel"), edge) : null, Map.copyOf(controls));
    }

    private static ThemeSkin.Plate plate(JsonObject p, int edge) {
        ThemeSkin.Sprite sprite = null;
        if (p.has("sprite")) {
            JsonObject s = object(p, "sprite");
            sprite = new ThemeSkin.Sprite(location(s, "texture"), s.has("hoverTexture") ? location(s, "hoverTexture") : null,
                    integer(s, "border", -1), integer(s, "width", -1), integer(s, "height", -1));
            if (sprite.border() <= 0 || sprite.width() <= 0 || sprite.height() <= 0) {
                throw new JsonParseException("sprite needs positive border, width, height");
            }
        }
        return new ThemeSkin.Plate(
                constant(ThemeSkin.Shape.class, p, "shape", ThemeSkin.Shape.RECT),
                (float) number(p, "cut", 0, 0, 16),
                constant(ThemeSkin.Border.class, p, "border", ThemeSkin.Border.FLAT),
                p.has("bevelLight") ? color(p, "bevelLight") : edge,
                (float) number(p, "gradient", 0, 0, 1), (float) number(p, "texture", 0, 0, 1),
                bool(p, "rivets"), constant(ThemeSkin.Hover.class, p, "hover", ThemeSkin.Hover.NONE),
                p.has("selectedEdge") ? color(p, "selectedEdge") : 0, sprite);
    }

    /** {@code #RRGGBB} (opaque) or {@code #AARRGGBB}. */
    static int parseColor(String hex) {
        if (hex.isEmpty() || hex.charAt(0) != '#' || hex.length() != 7 && hex.length() != 9) {
            throw new JsonParseException("colour must be #RRGGBB or #AARRGGBB: " + hex);
        }
        try {
            long v = Long.parseLong(hex.substring(1), 16);
            return (int) (hex.length() == 7 ? 0xFF000000L | v : v);
        } catch (NumberFormatException e) {
            throw new JsonParseException("colour must be #RRGGBB or #AARRGGBB: " + hex);
        }
    }

    private static JsonElement required(JsonObject o, String key) {
        JsonElement e = o.get(key);
        if (e == null || e.isJsonNull()) {
            throw new JsonParseException("missing key: " + key);
        }
        return e;
    }

    private static JsonObject object(JsonObject o, String key) {
        JsonElement e = required(o, key);
        if (!e.isJsonObject()) {
            throw new JsonParseException("not an object: " + key);
        }
        return e.getAsJsonObject();
    }

    private static String string(JsonObject o, String key) {
        return required(o, key).getAsString();
    }

    private static int color(JsonObject o, String key) {
        return parseColor(string(o, key));
    }

    private static boolean bool(JsonObject o, String key) {
        return o.has(key) && o.get(key).getAsBoolean();
    }

    private static int integer(JsonObject o, String key, int fallback) {
        return o.has(key) ? o.get(key).getAsInt() : fallback;
    }

    private static double number(JsonObject o, String key, double fallback, double min, double max) {
        double v = o.has(key) ? o.get(key).getAsDouble() : fallback;
        if (!(v >= min && v <= max)) {
            throw new JsonParseException(key + " outside " + min + ".." + max + ": " + v);
        }
        return v;
    }

    private static float unit(JsonObject o, String key, float cap) {
        return (float) number(o, key, 0, 0, cap);
    }

    private static ResourceLocation location(JsonObject o, String key) {
        ResourceLocation id = Ids.tryParse(string(o, key));
        if (id == null) {
            throw new JsonParseException("bad resource location: " + key);
        }
        return id;
    }

    private static <E extends Enum<E>> E constant(Class<E> type, JsonObject o, String key, E fallback) {
        if (!o.has(key)) {
            return fallback;
        }
        try {
            return Enum.valueOf(type, o.get(key).getAsString().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new JsonParseException(key + " must be one of " + java.util.Arrays.toString(type.getEnumConstants()).toLowerCase(Locale.ROOT));
        }
    }
}
