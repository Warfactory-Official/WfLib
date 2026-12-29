package com.wf.wflib.compat.spacecore;

import com.golem.spacecore.SpaceCore;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;

import com.wf.wflib.platform.nbt.Nbt;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;

import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * The star system of Space Core's "Star System" world type, read from its jar: written out there because world types load
 * before its registries, and a copy here would age.
 */
final class StandardSystem {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String FILE = "data/spacecore/worldgen/world_preset/cube_planet.json";
    private static volatile Optional<CompoundTag> read;

    private StandardSystem() {}

    /** Empty (logged): the world begins with the installed bodies only. */
    static Optional<CompoundTag> get() {
        Optional<CompoundTag> r = read;
        if (r == null) {
            read = r = load();
        }
        return r.map(CompoundTag::copy);
    }

    /** The body on the overworld as a file of its own, for a picture: air and colours, no place in a system. */
    static JsonObject earth(double radius) {
        JsonObject out = new JsonObject();
        get().ifPresent(system -> {
            JsonObject bodies = NbtOps.INSTANCE.convertTo(JsonOps.INSTANCE, Nbt.getCompound(system, "bodies")).getAsJsonObject();
            bodies.entrySet().stream().map(e -> e.getValue().getAsJsonObject()).filter(b -> b.has("dimension")
                    && b.get("dimension").getAsString().equals("minecraft:overworld")).findFirst().ifPresent(b -> {
                        for (String key : new String[] { "atmosphere", "color", "gravity", "oblateness" }) {
                            if (b.has(key)) {
                                out.add(key, b.get(key));
                            }
                        }
                    });
        });
        out.addProperty("radius", radius);
        return out;
    }

    private static Optional<CompoundTag> load() {
        try (InputStream in = SpaceCore.class.getResourceAsStream("/" + FILE)) {
            JsonObject system = parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            return Optional.of((CompoundTag) JsonOps.INSTANCE.convertTo(NbtOps.INSTANCE, system));
        } catch (IOException | RuntimeException e) {
            LOGGER.error("Space Core's standard star system cannot be read from {}", FILE, e);
            return Optional.empty();
        }
    }

    /** Bodies on the overworld lose what their own ground says: radius and recipe. */
    static JsonObject parse(String preset) {
        JsonObject system = JsonParser.parseString(preset).getAsJsonObject().getAsJsonObject("dimensions")
                .getAsJsonObject("minecraft:overworld").getAsJsonObject("generator").getAsJsonObject("system");
        system.getAsJsonObject("bodies").entrySet().forEach(e -> {
            JsonObject body = e.getValue().getAsJsonObject();
            if (body.has("dimension") && body.get("dimension").getAsString().equals("minecraft:overworld")) {
                body.remove("radius");
                body.remove("land");
            }
        });
        return system;
    }
}
