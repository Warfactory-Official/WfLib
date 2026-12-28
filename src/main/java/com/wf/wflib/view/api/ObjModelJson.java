package com.wf.wflib.view.api;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import com.wf.wflib.platform.ids.Ids;

/** {@code neoforge:obj} model json: mesh + skin it names. */
public record ObjModelJson(ResourceLocation obj, ResourceLocation texture, List<Hinge> hinges) {

    /** An OBJ group turning about {@code axis} through {@code pivot}, model space; {@code degrees} from flight to stowed. */
    public record Hinge(String part, Vector3f pivot, Vector3f axis, float degrees) {}

    public ObjModelJson(ResourceLocation obj, ResourceLocation texture) {
        this(obj, texture, List.of());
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

        List<Hinge> hinges = new ArrayList<>();
        if ("flight_model".equals(meshKey) && json.has("hinges")) {
            for (var element : json.getAsJsonArray("hinges")) {
                JsonObject hinge = element.getAsJsonObject();
                hinges.add(new Hinge(hinge.get("part").getAsString(), vector(hinge, "pivot"), vector(hinge, "axis"),
                        hinge.get("degrees").getAsFloat()));
            }
        }
        return new ObjModelJson(Ids.parse(json.get(json.has(meshKey) ? meshKey : "model")
                .getAsString()), texture(json, path), List.copyOf(hinges));
    }

    private static Vector3f vector(JsonObject json, String key) {
        var xyz = json.getAsJsonArray(key);
        return new Vector3f(xyz.get(0).getAsFloat(), xyz.get(1).getAsFloat(), xyz.get(2).getAsFloat());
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
