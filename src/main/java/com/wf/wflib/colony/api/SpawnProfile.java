package com.wf.wflib.colony.api;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.wf.wflib.colony.nest.NestShape;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.RandomSource;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/**
 * Pack data {@code data/<ns>/wflib/glyphid_spawns/<id>.json}: which castes a colony fields. A colony keeps the one
 * profile drawn when it was founded.
 *
 * <pre>{@code
 * {"weight": 20, "nest": "spiral",
 *  "when": {"min_tier": 1, "max_tier": 4, "min_distance": 0, "max_distance": 9000,
 *           "min_evolution": 0, "max_evolution": 1,
 *           "dimensions": ["minecraft:overworld"], "biomes": ["#minecraft:is_forest", "minecraft:swamp"]},
 *  "castes": {"wflib:grunt": {"weight": 60, "per_tier": -5},
 *             "wflib:behemoth": {"weight": -8, "per_tier": 3, "per_evolution": 10, "min": 1, "max": 1}}}
 * }</pre>
 * Caste weight at tier {@code t}, evolution {@code e}: {@code max(0, weight + per_tier*t + per_evolution*e)}; 0 =>
 * not fielded. {@code min}: garrison holds that many first, while the weight is above 0. {@code max}: cap on the
 * standing garrison and on one warband. {@code weight} of the profile: share among profiles whose {@code when}
 * matches; 0 => only by command or API. Every {@code when} key is optional, all must hold.
 * {@code nest}: {@code spiral} (default), {@code bulbs}, {@code tower} or {@code crystal}; ground too shallow => tower.
 * {@code {"enabled": false}} switches a profile off.
 */
public record SpawnProfile(ResourceLocation id, float weight, When when, NestShape nest, List<Share> castes) {

    public record Share(ResourceLocation caste, float weight, float perTier, float perEvolution, int min, int max) {

        public float weightAt(int tier, float evolution) {
            return Math.max(0.0F, weight + perTier * tier + perEvolution * evolution);
        }
    }

    public record When(int minTier, int maxTier, double minDistance, double maxDistance, float minEvolution,
                       float maxEvolution, List<ResourceLocation> dimensions, List<String> biomes) {

        public boolean matches(Site site) {
            return site.tier >= minTier && site.tier <= maxTier
                    && site.distance >= minDistance && site.distance <= maxDistance
                    && site.evolution >= minEvolution && site.evolution <= maxEvolution
                    && (dimensions.isEmpty() || dimensions.contains(site.dimension))
                    && (biomes.isEmpty() || biomes.stream().anyMatch(site.biome));
        }
    }

    /** @param biome tests one {@code ns:id} or {@code #ns:tag} against the biome at the site */
    public record Site(int tier, double distance, float evolution, ResourceLocation dimension, Predicate<String> biome) {
    }

    private static final Set<String> KEYS = Set.of("enabled", "weight", "when", "nest", "castes");
    private static final Set<String> WHEN_KEYS = Set.of("min_tier", "max_tier", "min_distance", "max_distance",
            "min_evolution", "max_evolution", "dimensions", "biomes");
    private static final Set<String> SHARE_KEYS = Set.of("weight", "per_tier", "per_evolution", "min", "max");
    private static final long SALT = 0x5EED_C0_10_47L;

    /** @return null when switched off */
    static @Nullable SpawnProfile parse(ResourceLocation id, JsonObject o, Predicate<ResourceLocation> casteExists) {
        known(o, KEYS);
        if (!GsonHelper.getAsBoolean(o, "enabled", true)) {
            return null;
        }
        float weight = GsonHelper.getAsFloat(o, "weight");
        if (weight < 0) {
            throw new IllegalArgumentException("weight must be >= 0");
        }
        JsonObject w = GsonHelper.getAsJsonObject(o, "when", new JsonObject());
        known(w, WHEN_KEYS);
        List<ResourceLocation> dimensions = new ArrayList<>();
        for (JsonElement e : GsonHelper.getAsJsonArray(w, "dimensions", new com.google.gson.JsonArray())) {
            dimensions.add(Ids.parse(e.getAsString()));
        }
        List<String> biomes = new ArrayList<>();
        for (JsonElement e : GsonHelper.getAsJsonArray(w, "biomes", new com.google.gson.JsonArray())) {
            String biome = e.getAsString();
            Ids.parse(biome.startsWith("#") ? biome.substring(1) : biome);
            biomes.add(biome);
        }
        When when = new When(GsonHelper.getAsInt(w, "min_tier", 0), GsonHelper.getAsInt(w, "max_tier", Integer.MAX_VALUE),
                GsonHelper.getAsDouble(w, "min_distance", 0), GsonHelper.getAsDouble(w, "max_distance", Double.MAX_VALUE),
                GsonHelper.getAsFloat(w, "min_evolution", 0), GsonHelper.getAsFloat(w, "max_evolution", 1),
                List.copyOf(dimensions), List.copyOf(biomes));

        NestShape nest = NestShape.valueOf(GsonHelper.getAsString(o, "nest", "spiral").toUpperCase(Locale.ROOT));
        TreeMap<ResourceLocation, Share> shares = new TreeMap<>();
        for (Map.Entry<String, JsonElement> e : GsonHelper.getAsJsonObject(o, "castes").entrySet()) {
            ResourceLocation caste = Ids.parse(e.getKey());
            if (!casteExists.test(caste)) {
                throw new IllegalArgumentException("unknown caste " + caste);
            }
            JsonObject s = GsonHelper.convertToJsonObject(e.getValue(), e.getKey());
            known(s, SHARE_KEYS);
            int min = GsonHelper.getAsInt(s, "min", 0);
            int max = GsonHelper.getAsInt(s, "max", Integer.MAX_VALUE);
            if (min < 0 || max < min) {
                throw new IllegalArgumentException(caste + ": needs 0 <= min <= max");
            }
            shares.put(caste, new Share(caste, GsonHelper.getAsFloat(s, "weight"), GsonHelper.getAsFloat(s, "per_tier", 0),
                    GsonHelper.getAsFloat(s, "per_evolution", 0), min, max));
        }
        if (shares.isEmpty()) {
            throw new IllegalArgumentException("castes is empty");
        }
        return new SpawnProfile(id, weight, when, nest, List.copyOf(shares.values()));
    }

    private static void known(JsonObject o, Set<String> keys) {
        for (String key : o.keySet()) {
            if (!keys.contains(key)) {
                throw new IllegalArgumentException("unknown key " + key);
            }
        }
    }

    /**
     * The profile drawn for a colony at {@code (x, z)}: same seed, position, table and site => same answer.
     *
     * @param profiles in a stable order
     * @return null if none matches
     */
    public static @Nullable SpawnProfile choose(List<SpawnProfile> profiles, Site site, long seed, int x, int z) {
        float total = 0.0F;
        for (SpawnProfile p : profiles) {
            total += p.when.matches(site) ? p.weight : 0.0F;
        }
        if (total <= 0.0F) {
            return null;
        }
        long h = seed ^ SALT ^ ((long) x << 32 | z & 0xFFFFFFFFL);
        h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
        float pick = (float) (((h ^ h >>> 31) >>> 11) * 0x1.0p-53) * total;
        SpawnProfile last = null;
        for (SpawnProfile p : profiles) {
            if (p.weight <= 0.0F || !p.when.matches(site)) {
                continue;
            }
            last = p;
            pick -= p.weight;
            if (pick < 0.0F) {
                return p;
            }
        }
        return last;
    }

    /**
     * One caste to add to a group.
     *
     * @param present how many of a caste the group already holds
     * @param filter castes eligible for this draw
     * @param minimums fill unmet {@code min} counts before drawing by weight
     * @return null if nothing is eligible
     */
    public @Nullable ResourceLocation pick(RandomSource random, int tier, float evolution,
                                           ToIntFunction<ResourceLocation> present, Predicate<ResourceLocation> filter,
                                           boolean minimums) {
        float total = 0.0F;
        for (Share s : castes) {
            float w = s.weightAt(tier, evolution);
            if (w <= 0.0F || !filter.test(s.caste)) {
                continue;
            }
            int have = present.applyAsInt(s.caste);
            if (minimums && have < s.min) {
                return s.caste;
            }
            total += have < s.max ? w : 0.0F;
        }
        if (total <= 0.0F) {
            return null;
        }
        float pick = random.nextFloat() * total;
        ResourceLocation last = null;
        for (Share s : castes) {
            float w = s.weightAt(tier, evolution);
            if (w <= 0.0F || !filter.test(s.caste) || present.applyAsInt(s.caste) >= s.max) {
                continue;
            }
            last = s.caste;
            pick -= w;
            if (pick < 0.0F) {
                return last;
            }
        }
        return last;
    }

    /**
     * Expected share per caste of a group of {@code size}: minimums, then the rest by weight with caps. Sums to 1;
     * what no caste may take goes to {@link GlyphidCastes#FALLBACK}.
     */
    public Map<ResourceLocation, Float> expected(int tier, float evolution, int size) {
        Map<ResourceLocation, Float> counts = new LinkedHashMap<>();
        List<Share> open = new ArrayList<>();
        float left = size;
        for (Share s : castes) {
            if (s.weightAt(tier, evolution) > 0.0F) {
                float min = Math.min(s.min, left);
                left -= min;
                counts.put(s.caste, min);
                open.add(s);
            }
        }
        while (left > 1.0E-4F) {
            float total = 0.0F;
            for (Share s : open) {
                total += s.weightAt(tier, evolution);
            }
            if (total <= 0.0F) {
                break;
            }
            float share = left;
            boolean capped = false;
            for (var it = open.iterator(); it.hasNext(); ) {
                Share s = it.next();
                float have = counts.get(s.caste);
                if (have + share * s.weightAt(tier, evolution) / total >= s.max) {
                    counts.put(s.caste, (float) s.max);
                    left -= s.max - have;
                    it.remove();
                    capped = true;
                }
            }
            if (!capped) {
                for (Share s : open) {
                    counts.merge(s.caste, share * s.weightAt(tier, evolution) / total, Float::sum);
                }
                left = 0.0F;
            }
        }
        if (left > 1.0E-4F) {
            counts.merge(GlyphidCastes.FALLBACK, left, Float::sum);
        }
        counts.values().removeIf(v -> v <= 0.0F);
        counts.replaceAll((caste, v) -> v / size);
        return counts;
    }
}
