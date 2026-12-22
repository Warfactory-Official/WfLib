package com.wf.wflib.colony.api;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import com.wf.wflib.platform.ids.Ids;

/**
 * Pack data {@code data/<ns>/wflib/glyphid_doctrines/<id>.json}: capability tags a squad wants for one objective kind,
 * filled before the power split. {@code machines} also shapes warbands (they march on industry).
 *
 * <pre>{@code {"objective": "machines", "wants": {"wflib:sabotage": 1, "wflib:siege": 2}}}</pre>
 */
public record GlyphidDoctrine(ResourceLocation id, GlyphidObjective.Kind objective, Map<ResourceLocation, Integer> wants) {

    static GlyphidDoctrine parse(ResourceLocation id, JsonObject o) {
        String kind = GsonHelper.getAsString(o, "objective");
        GlyphidObjective.Kind objective;
        try {
            objective = GlyphidObjective.Kind.valueOf(kind.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("unknown objective " + kind);
        }
        Map<ResourceLocation, Integer> wants = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> e : GsonHelper.getAsJsonObject(o, "wants").entrySet()) {
            int n = GsonHelper.convertToInt(e.getValue(), e.getKey());
            if (n <= 0) {
                throw new IllegalArgumentException("wants." + e.getKey() + " must be > 0");
            }
            wants.put(Ids.parse(e.getKey()), n);
        }
        return new GlyphidDoctrine(id, objective, Map.copyOf(wants));
    }
}
