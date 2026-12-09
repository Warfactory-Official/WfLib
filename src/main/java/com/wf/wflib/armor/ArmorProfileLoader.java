package com.wf.wflib.armor;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.wf.wflib.armor.api.ArmorProfiles;
import com.wf.wflib.armor.api.ArmorSpec;
import com.wf.wflib.armor.api.ArmorUnits;
import com.wf.wflib.armor.api.CoreFactors;
import com.wf.wflib.armor.api.ProtectionRow;
import com.wf.wflib.armor.api.ProtectionType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * {@code data/<ns>/wflib/armor_profiles/<path>.json}: file id = item id, so {@code minecraft/wflib/armor_profiles/diamond_chestplate.json}
 * profiles vanilla armour. Fields as an MA armour def: {@code protection{type:{dt,dr,hardness,tier,blunt,rating}}},
 * {@code wornFloor}, {@code inserts{slots,accepts[]}}. Condition scale comes from the item's own durability.
 * Bad file or unknown item => skipped, rest load. Server-side: clients on a remote server keep derived specs.
 */
public final class ArmorProfileLoader extends SimpleJsonResourceReloadListener {
    private static final Logger LOGGER = LoggerFactory.getLogger("wflib/armor");

    public ArmorProfileLoader() {
        super(new Gson(), "wflib/armor_profiles");
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceLocation, ArmorSpec> loaded = new HashMap<>();
        files.forEach((id, json) -> {
            try {
                if (!BuiltInRegistries.ITEM.containsKey(id)) {
                    throw new IllegalArgumentException("no item " + id);
                }
                loaded.put(id, parse(id, GsonHelper.convertToJsonObject(json, "profile")));
            } catch (RuntimeException e) {
                LOGGER.error("Armour profile {} is not loaded: {}", id, e.getMessage());
            }
        });
        ArmorProfiles.replaceData(loaded);
        LOGGER.info("Loaded {} armour profiles", loaded.size());
    }

    static ArmorSpec parse(ResourceLocation id, JsonObject o) {
        ArmorSpec.Builder b = ArmorSpec.builder(id.toString(), ArmorUnits.POINTS_PER_DAMAGE);
        if (o.has("protection")) {
            JsonObject rows = GsonHelper.getAsJsonObject(o, "protection");
            for (Map.Entry<String, JsonElement> e : rows.entrySet()) {
                JsonObject r = GsonHelper.convertToJsonObject(e.getValue(), "protection." + e.getKey());
                double dr = GsonHelper.getAsDouble(r, "dr", 0.0D);
                if (dr > ArmorUnits.MAX_RESISTANCE) {
                    throw new IllegalArgumentException("protection." + e.getKey() + ".dr above " + ArmorUnits.MAX_RESISTANCE);
                }
                b.row(type(e.getKey()), new ProtectionRow(GsonHelper.getAsDouble(r, "dt", 0.0D), dr,
                        GsonHelper.getAsDouble(r, "hardness", 0.0D), GsonHelper.getAsDouble(r, "tier", 0.0D), GsonHelper.getAsDouble(r, "blunt", 0.0D),
                        GsonHelper.getAsDouble(r, "rating", 0.0D), cores(r)));
            }
        }
        b.wornFloor(GsonHelper.getAsDouble(o, "wornFloor", 0.0D));
        if (o.has("inserts")) {
            JsonObject in = GsonHelper.getAsJsonObject(o, "inserts");
            b.inserts(GsonHelper.getAsInt(in, "slots", 1), in.has("accepts")
                    ? GsonHelper.getAsJsonArray(in, "accepts").asList().stream()
                    .map(x -> type(x.getAsString())).toArray(ProtectionType[]::new)
                    : new ProtectionType[0]);
        }
        return b.build();
    }

    private static CoreFactors cores(JsonObject row) {
        if (!row.has("cores")) {
            return CoreFactors.NONE;
        }
        JsonObject c = GsonHelper.getAsJsonObject(row, "cores");
        return new CoreFactors(GsonHelper.getAsDouble(c, "tip", 1.0D), GsonHelper.getAsDouble(c, "hard", 1.0D),
                GsonHelper.getAsDouble(c, "tungsten", 1.0D));
    }

    private static ProtectionType type(String key) {
        for (ProtectionType t : ProtectionType.VALUES) {
            if (t.name().toLowerCase(Locale.ROOT).equals(key)) {
                return t;
            }
        }
        throw new IllegalArgumentException("unknown protection type " + key);
    }
}
