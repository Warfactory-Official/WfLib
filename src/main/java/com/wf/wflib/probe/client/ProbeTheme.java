package com.wf.wflib.probe.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.wf.gemrender.ui.Canvas;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

import java.io.Reader;
import java.util.List;

/**
 * Probe colours and panel style, {@code assets/wflib/probe_theme.json}. Every key required, unknown keys rejected;
 * highest pack whose file parses wins. {@code bevel}, {@code header}, {@code rule}: plates only.
 */
public record ProbeTheme(boolean plates, int panel, int border, int bevel, int header, int rule,
                         int title, int label, int value,
                         int action, int actionOff, int actionHint, int actionHighlight,
                         int jobText, int jobNote, int jobTrack, int jobFill, int alert,
                         int nodeBack, int prompt, int suggestion) {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation FILE = Ids.of(WFLib.MODID, "probe_theme.json");
    /** Top-left and bottom-right corner cut. */
    private static final int CUT = 3;

    private static ProbeTheme current;

    public static ProbeTheme current() {
        return current;
    }

    static ProbeTheme parse(JsonObject source) {
        JsonObject json = source.deepCopy();
        ProbeTheme theme = new ProbeTheme(plates(json), colour(json, "panel"), colour(json, "border"),
                colour(json, "bevel"), colour(json, "header"), colour(json, "rule"),
                colour(json, "title"), colour(json, "label"), colour(json, "value"),
                colour(json, "action"), colour(json, "actionOff"), colour(json, "actionHint"),
                colour(json, "actionHighlight"),
                colour(json, "jobText"), colour(json, "jobNote"), colour(json, "jobTrack"), colour(json, "jobFill"),
                colour(json, "alert"), colour(json, "nodeBack"), colour(json, "prompt"), colour(json, "suggestion"));
        if (!json.keySet().isEmpty()) {
            throw new JsonParseException("unknown keys: " + json.keySet());
        }
        return theme;
    }

    private static boolean plates(JsonObject json) {
        String style = take(json, "panelStyle");
        return switch (style) {
            case "flat" -> false;
            case "plates" -> true;
            default -> throw new JsonParseException("panelStyle = " + style + " is not flat or plates");
        };
    }

    private static int colour(JsonObject json, String key) {
        String hex = take(json, key);
        if (!hex.matches("#([0-9a-fA-F]{6}|[0-9a-fA-F]{8})")) {
            throw new JsonParseException(key + " = " + hex + " is not #RRGGBB or #AARRGGBB");
        }
        int value = Integer.parseUnsignedInt(hex.substring(1), 16);
        return hex.length() == 7 ? 0xFF000000 | value : value;
    }

    private static String take(JsonObject json, String key) {
        if (!json.has(key)) {
            throw new JsonParseException("missing " + key);
        }
        return json.remove(key).getAsString();
    }

    /** @param headerHeight title strip from the top edge; 0 = none, {@code >= y1 - y0} = whole box */
    void box(Canvas canvas, int x0, int y0, int x1, int y1, int headerHeight) {
        if (!plates) {
            canvas.fill(x0, y0, x1, y1, panel);
            canvas.frame(x0, y0, x1, y1, 1, border);
            return;
        }
        int split = y0 + headerHeight;
        if (headerHeight == 0) {
            interior(canvas, x0 + 1, y0 + 1, x1 - 1, y1 - 1, CUT, CUT, panel);
        } else if (split >= y1) {
            interior(canvas, x0 + 1, y0 + 1, x1 - 1, y1 - 1, CUT, CUT, header);
        } else {
            interior(canvas, x0 + 1, y0 + 1, x1 - 1, split, CUT, 0, header);
            interior(canvas, x0 + 1, split, x1 - 1, y1 - 1, 0, CUT, panel);
        }
        canvas.fill(x0 + CUT + 1, y0 + 1, x1 - 1, y0 + 2, bevel);
        canvas.fill(x0 + 1, y0 + CUT + 1, x0 + 2, y1 - 1, bevel);
        if (headerHeight > 0 && split < y1) {
            canvas.fill(x0 + 1, split, x1 - 1, split + 1, rule);
        }

        canvas.fill(x0 + CUT, y0, x1, y0 + 1, border);
        canvas.fill(x0, y1 - 1, x1 - CUT, y1, border);
        canvas.fill(x0, y0 + CUT + 1, x0 + 1, y1 - 1, border);
        canvas.fill(x1 - 1, y0 + 1, x1, y1 - 1 - CUT, border);
        for (int r = 1; r <= CUT; r++) {
            canvas.fill(x0 + CUT - r, y0 + r, x0 + CUT - r + 2, y0 + r + 1, border);
            canvas.fill(x1 - CUT + r - 2, y1 - 1 - r, x1 - CUT + r, y1 - r, border);
        }
    }

    private static void interior(Canvas canvas, int x0, int y0, int x1, int y1, int cutTop, int cutBottom, int argb) {
        for (int r = 0; r < cutTop; r++) {
            canvas.fill(x0 + cutTop - r, y0 + r, x1, y0 + r + 1, argb);
        }
        canvas.fill(x0, y0 + cutTop, x1, y1 - cutBottom, argb);
        for (int r = 0; r < cutBottom; r++) {
            canvas.fill(x0, y1 - 1 - r, x1 - cutBottom + r, y1 - r, argb);
        }
    }

    static final class Loader extends SimplePreparableReloadListener<ProbeTheme> {
        @Override
        protected ProbeTheme prepare(ResourceManager manager, ProfilerFiller profiler) {
            List<Resource> stack = manager.getResourceStack(FILE);
            for (int i = stack.size() - 1; i >= 0; i--) {
                Resource pack = stack.get(i);
                try (Reader in = pack.openAsReader()) {
                    return parse(JsonParser.parseReader(in).getAsJsonObject());
                } catch (Exception e) {
                    LOGGER.error("{} from {} rejected: {}", FILE, pack.sourcePackId(), e.toString());
                }
            }
            throw new IllegalStateException(FILE + " missing or invalid in every pack");
        }

        @Override
        protected void apply(ProbeTheme theme, ResourceManager manager, ProfilerFiller profiler) {
            current = theme;
        }
    }
}
