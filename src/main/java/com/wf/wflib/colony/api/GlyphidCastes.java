package com.wf.wflib.colony.api;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wf.wflib.colony.api.capability.CapabilitySlot;
import com.wf.wflib.colony.glyphid.GlyphidBodyPlan;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import com.wf.wflib.platform.ids.Ids;

/**
 * Loaded castes + body plans: server from packs ({@code GlyphidPackLoader}), client from {@code GlyphidPackSyncPacket}
 * (same JSON, same parser). Immutable table swapped whole; a bad pack keeps the previous table.
 */
public final class GlyphidCastes {

    /**
     * @param doctrines server only: never synced, clients get none
     * @param profiles server only, sorted by id, switched off ones left out
     * @param plans file id -> JSON text, as loaded: what the client is sent; {@code castes} likewise
     */
    public record Table(List<GlyphidCaste> all, Map<ResourceLocation, GlyphidCaste> byId, GlyphidCaste fallback,
                        Map<GlyphidObjective.Kind, GlyphidDoctrine> doctrines, List<SpawnProfile> profiles,
                        Map<ResourceLocation, String> plans, Map<ResourceLocation, String> castes, int generation) {

        public @Nullable SpawnProfile profile(ResourceLocation id) {
            for (SpawnProfile p : profiles) {
                if (p.id().equals(id)) {
                    return p;
                }
            }
            return null;
        }
    }

    /** Entity without a caste, unknown caste, nothing to field. Required. */
    public static final ResourceLocation FALLBACK = Ids.of("wflib", "grunt");

    /** Sim tier sends the index as one byte. */
    private static final int MAX = 256;

    private static volatile @Nullable Table table;

    private GlyphidCastes() {
    }

    /** @throws IllegalArgumentException naming the bad file; nothing replaced */
    public static Table parse(Map<ResourceLocation, String> plans, Map<ResourceLocation, String> castes,
                              Map<ResourceLocation, String> doctrines, Map<ResourceLocation, String> spawns) {
        Map<ResourceLocation, GlyphidBodyPlan> parsedPlans = new HashMap<>();
        plans.forEach((id, json) -> parsedPlans.put(id, read("body plan", id, () -> GlyphidBodyPlan.parse(id, object(json)))));
        TreeMap<ResourceLocation, String> sorted = new TreeMap<>(castes);
        if (sorted.size() > MAX) {
            throw new IllegalArgumentException(sorted.size() + " glyphid castes, at most " + MAX);
        }
        List<GlyphidCaste> all = new ArrayList<>(sorted.size());
        Map<ResourceLocation, GlyphidCaste> byId = new HashMap<>();
        sorted.forEach((id, json) -> {
            GlyphidCaste caste = read("caste", id, () -> GlyphidCaste.parse(id, object(json), parsedPlans, all.size()));
            all.add(caste);
            byId.put(id, caste);
        });
        GlyphidCaste fallback = byId.get(FALLBACK);
        if (fallback == null) {
            throw new IllegalArgumentException("no " + FALLBACK + " caste: it is the fallback");
        }
        for (GlyphidCaste caste : all) {
            read("caste", caste.id(), () -> {
                caste.capabilities().forEach(slot -> slot.link(byId::containsKey));
                return caste;
            });
        }
        Map<GlyphidObjective.Kind, GlyphidDoctrine> byKind = new java.util.EnumMap<>(GlyphidObjective.Kind.class);
        new TreeMap<>(doctrines).forEach((id, json) -> {
            GlyphidDoctrine d = read("doctrine", id, () -> GlyphidDoctrine.parse(id, object(json)));
            GlyphidDoctrine clash = byKind.put(d.objective(), d);
            if (clash != null) {
                throw new IllegalArgumentException("glyphid doctrines " + clash.id() + " and " + id + " both cover "
                        + d.objective());
            }
        });
        List<SpawnProfile> profiles = new ArrayList<>();
        new TreeMap<>(spawns).forEach((id, json) -> {
            SpawnProfile p = read("spawn profile", id, () -> SpawnProfile.parse(id, object(json), byId::containsKey));
            if (p != null) {
                profiles.add(p);
            }
        });
        Table old = table;
        return new Table(List.copyOf(all), Map.copyOf(byId), fallback, byKind, List.copyOf(profiles), Map.copyOf(plans),
                Map.copyOf(castes), old == null ? 1 : old.generation + 1);
    }

    private static JsonObject object(String json) {
        return JsonParser.parseString(json).getAsJsonObject();
    }

    private static <T> T read(String what, ResourceLocation id, java.util.function.Supplier<T> parse) {
        try {
            return parse.get();
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("glyphid " + what + " " + id + ": " + e.getMessage(), e);
        }
    }

    /** Registry checks parse cannot make (unit tests have no registries). @throws IllegalArgumentException */
    public static void validate(Table table) {
        for (GlyphidCaste caste : table.all) {
            read("caste", caste.id(), () -> {
                caste.capabilities().forEach(CapabilitySlot::validate);
                return caste;
            });
        }
    }

    public static void replace(Table next) {
        table = next;
    }

    public static Table table() {
        Table t = table;
        if (t == null) {
            throw new IllegalStateException("glyphid castes not loaded (data/<ns>/wflib/glyphid_castes)");
        }
        return t;
    }

    public static boolean loaded() {
        return table != null;
    }

    /** Bumped per load: entities re-resolve their caste. */
    public static int generation() {
        Table t = table;
        return t == null ? 0 : t.generation;
    }

    public static List<GlyphidCaste> all() {
        return table().all;
    }

    public static @Nullable GlyphidCaste get(ResourceLocation id) {
        return table().byId.get(id);
    }

    /** Command input: {@code ns:path}, bare path = {@code wflib}. */
    public static @Nullable GlyphidCaste byName(String name) {
        ResourceLocation id = name.indexOf(':') < 0 ? Ids.tryBuild("wflib", name) : Ids.tryParse(name);
        return id == null ? null : get(id);
    }

    /** Wanted tags for {@code kind}; none when no doctrine (or on a client). */
    public static Map<ResourceLocation, Integer> wants(GlyphidObjective.Kind kind) {
        GlyphidDoctrine d = table().doctrines.get(kind);
        return d == null ? Map.of() : d.wants();
    }

    public static GlyphidCaste fallback() {
        return table().fallback;
    }

    /** Sim tier wire index; out of range => null. */
    public static @Nullable GlyphidCaste byIndex(int index) {
        List<GlyphidCaste> all = table().all;
        return index >= 0 && index < all.size() ? all.get(index) : null;
    }
}
