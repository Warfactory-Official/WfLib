package com.wf.wflib.view.api;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import com.wf.wflib.platform.ids.Ids;

/** {@code neoforge:obj} model json: mesh + skin it names. */
public record ObjModelJson(ResourceLocation obj, ResourceLocation texture, @Nullable WingHinge wings) {

    /** A mirrored pair of OBJ wing groups, pivot in model space and signed fold angle on the right. */
    public record WingHinge(float x, float y, float degrees) {}

    public ObjModelJson(ResourceLocation obj, ResourceLocation texture) {
        this(obj, texture, null);
    }

    /** @param modelId registry id, e.g. {@code wflib:entity/missiles/v2} */
    public static ObjModelJson read(ResourceLocation modelId) throws IOException {
        return read(modelId, "model");
    }

    /** Optional deployed geometry uses the same paint and origin as the folded item model. */
    public static ObjModelJson readFlight(ResourceLocation modelId) throws IOException {
        return read(modelId, "flight_model");
    }

    private static ObjModelJson read(ResourceLocation modelId, String meshKey) throws IOException {
        ResourceLocation path = Ids.of(modelId.getNamespace(),
                "models/" + modelId.getPath() + ".json");

        JsonObject json;
        try (InputStream in = Minecraft.getInstance()
                .getResourceManager()
                .getResourceOrThrow(path)
                .open()) {
            json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                    .getAsJsonObject();
        } catch (RuntimeException e) {
            throw new IOException("could not parse " + path, e);
        }

        if (!json.has("model")) {
            throw new IOException(path + " names no obj; is it a " + json.get("loader") + " model?");
        }

        WingHinge wings = null;
        if ("flight_model".equals(meshKey) && json.has("wing_hinge") && json.has(meshKey)) {
            JsonObject hinge = json.getAsJsonObject("wing_hinge");
            wings = new WingHinge(hinge.get("x").getAsFloat(), hinge.get("y").getAsFloat(),
                    hinge.get("degrees").getAsFloat());
        }
        return new ObjModelJson(Ids.parse(json.get(json.has(meshKey) ? meshKey : "model")
                .getAsString()), texture(json, path), wings);
    }

    /** Prefers the non-particle texture entry; falls back to particle if that's the only one named. */
    private static ResourceLocation texture(JsonObject json, ResourceLocation path) throws IOException {
        if (!json.has("textures")) {
            throw new IOException(path + " names no textures");
        }

        JsonObject textures = json.getAsJsonObject("textures");
        String chosen = null;
        for (Map.Entry<String, JsonElement> entry : textures.entrySet()) {
            if (!"particle".equals(entry.getKey())) {
                chosen = entry.getValue()
                        .getAsString();
                break;
            }
        }
        if (chosen == null && textures.has("particle")) {
            chosen = textures.get("particle")
                    .getAsString();
        }
        if (chosen == null || chosen.startsWith("#")) {
            throw new IOException(path + " has no resolvable texture, only " + textures.keySet());
        }

        ResourceLocation sprite = Ids.parse(chosen);
        return Ids.of(sprite.getNamespace(),
                "textures/" + sprite.getPath() + ".png");
    }
}
