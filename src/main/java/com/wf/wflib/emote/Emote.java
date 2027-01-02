package com.wf.wflib.emote;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.wf.ahf.pose.PoseClip;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * @param name   translation key, or the text itself
 * @param icon   item
 * @param fadeIn ticks from the normal pose; {@code fadeOut}: back to it
 * @param locked the player's facing stays; the mouse only moves the third person camera
 */
record Emote(ResourceLocation id, String name, ResourceLocation icon, int fadeIn, int fadeOut, boolean locked,
             byte[] glb, PoseClip clip) {
    static final int MAX_BYTES = 512 * 1024;
    private static final int FADE = 8;
    private static final int MAX_FADE = 100;
    private static final Set<String> KEYS = Set.of("name", "icon", "fade_in", "fade_out", "lock_rotation");

    static Emote read(ResourceLocation id, JsonObject json, byte[] glb, Predicate<ResourceLocation> items) {
        for (String key : json.keySet()) {
            if (!KEYS.contains(key)) {
                throw new JsonParseException("unknown field " + key);
            }
        }
        if (!json.has("name")) {
            throw new JsonParseException("name missing");
        }
        ResourceLocation icon = Ids.tryParse(json.has("icon") ? json.get("icon").getAsString() : "minecraft:jukebox");
        if (icon == null || !items.test(icon)) {
            throw new JsonParseException("icon: no item " + json.get("icon"));
        }
        return new Emote(id, json.get("name").getAsString(), icon, fade(json, "fade_in"), fade(json, "fade_out"),
                json.has("lock_rotation") && json.get("lock_rotation").getAsBoolean(), glb, clip(glb));
    }

    static PoseClip clip(byte[] glb) {
        if (glb.length > MAX_BYTES) {
            throw new IllegalArgumentException("animation larger than " + MAX_BYTES + " bytes");
        }
        Map<String, PoseClip> clips = PoseClip.read(glb);
        if (clips.size() != 1) {
            throw new IllegalArgumentException("one animation per file, found " + clips.keySet());
        }
        return clips.values().iterator().next();
    }

    private static int fade(JsonObject json, String key) {
        int ticks = json.has(key) ? json.get(key).getAsInt() : FADE;
        if (ticks < 1 || ticks > MAX_FADE) {
            throw new JsonParseException(key + ": 1 to " + MAX_FADE + " ticks");
        }
        return ticks;
    }
}
