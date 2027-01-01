package com.wf.wflib.colony;

import com.wf.wflib.colony.api.Colony;
import com.wf.wflib.colony.api.GlyphidCastes;
import com.wf.wflib.colony.api.GlyphidObjective;
import com.wf.wflib.colony.api.SpawnProfile;
import com.wf.wflib.colony.api.capability.GlyphidTags;
import com.wf.wflib.colony.glyphid.capability.Capabilities;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpawnProfileTest {

    private static final String[] PROFILES = {"swarm", "brawlers", "acid", "skirmishers", "diggers", "siege",
            "colossus", "brood"};
    private static final ResourceLocation OVERWORLD = Ids.of("minecraft", "overworld");

    private static Map<ResourceLocation, String> shipped;

    @BeforeAll
    static void load() {
        Capabilities.init();
        shipped = GlyphidPackTest.files("glyphid_spawns", PROFILES);
    }

    private static GlyphidCastes.Table parse(Map<ResourceLocation, String> spawns) {
        return GlyphidCastes.parse(GlyphidPackTest.files("glyphid_body_plans", "standard"),
                GlyphidPackTest.files("glyphid_castes", GlyphidPackTest.CASTES),
                GlyphidPackTest.files("glyphid_doctrines", GlyphidPackTest.DOCTRINES), spawns);
    }

    private static SpawnProfile profile(GlyphidCastes.Table t, String name) {
        SpawnProfile p = t.profile(Ids.of("wflib", name));
        assertNotNull(p, name);
        return p;
    }

    private static SpawnProfile.Site site(int tier, float evolution) {
        return new SpawnProfile.Site(tier, 1000, evolution, OVERWORLD, name -> name.equals("minecraft:swamp"));
    }

    private static ResourceLocation id(String path) {
        return Ids.of("wflib", path);
    }

    private static Map<ResourceLocation, Integer> fill(SpawnProfile p, int tier, float evolution, int size, long seed) {
        RandomSource random = RandomSource.create(seed);
        Map<ResourceLocation, Integer> held = new HashMap<>();
        for (int i = 0; i < size; i++) {
            held.merge(p.pick(random, tier, evolution, c -> held.getOrDefault(c, 0), c -> true, true), 1, Integer::sum);
        }
        return held;
    }

    @Test
    void shippedProfilesLoad() {
        assertEquals(PROFILES.length, parse(shipped).profiles().size());
    }

    @Test
    void mixFromTheFirstDay() {
        for (SpawnProfile p : parse(shipped).profiles()) {
            if (!p.when().matches(site(0, 0))) {
                continue;
            }
            Map<ResourceLocation, Float> mix = p.expected(0, 0, 12);
            float light = mix.getOrDefault(id("grunt"), 0F) + mix.getOrDefault(id("scout"), 0F);
            assertTrue(light >= 0.75F && light < 0.95F, p.id() + " " + mix);
            for (String heavy : new String[]{"digger", "blaster", "behemoth", "nuclear", "brenda"}) {
                assertNull(mix.get(id(heavy)), p.id() + " " + mix);
            }
        }
    }

    @Test
    void tierAndEvolutionShiftTheMix() {
        SpawnProfile swarm = profile(parse(shipped), "swarm");
        float grunts = swarm.expected(0, 0, 12).get(id("grunt"));
        assertTrue(swarm.expected(3, 0, 24).get(id("grunt")) < grunts);
        assertTrue(swarm.expected(0, 1, 12).get(id("grunt")) < grunts);
        assertNotNull(swarm.expected(3, 0, 24).get(id("behemoth")));
        assertNull(swarm.expected(2, 0, 18).get(id("nuclear")));
        assertNotNull(swarm.expected(4, 0.6F, 30).get(id("nuclear")));
    }

    @Test
    void minimumsFirstAndCapsHold() {
        SpawnProfile swarm = profile(parse(shipped), "swarm");
        RandomSource random = RandomSource.create(1);
        assertEquals(id("behemoth"), swarm.pick(random, 3, 0, c -> 0, c -> true, true));
        for (long seed = 0; seed < 50; seed++) {
            assertEquals(1, fill(swarm, 3, 0, 24, seed).get(id("behemoth")));
            SpawnProfile brood = profile(parse(shipped), "brood");
            Map<ResourceLocation, Integer> held = fill(brood, 4, 1, 36, seed);
            assertEquals(1, held.get(id("brenda")));
            assertTrue(held.getOrDefault(id("nuclear"), 0) <= 2 && held.getOrDefault(id("behemoth"), 0) <= 2, held.toString());
        }
        assertEquals(1F / 24, swarm.expected(3, 0, 24).get(id("behemoth")), 1.0E-6F);
    }

    @Test
    void expectedSumsToOne() {
        for (SpawnProfile p : parse(shipped).profiles()) {
            for (int tier = 0; tier <= 4; tier++) {
                for (float evolution : new float[]{0, 0.3F, 0.6F, 1}) {
                    double sum = p.expected(tier, evolution, 6 * (tier + 1)).values().stream().mapToDouble(f -> f).sum();
                    assertEquals(1.0, sum, 1.0E-4, p.id() + " T" + tier + " " + evolution);
                }
            }
        }
    }

    @Test
    void choiceIsDeterministicPerSeedAndPosition() {
        List<SpawnProfile> all = parse(shipped).profiles();
        Map<ResourceLocation, Integer> seen = new HashMap<>();
        int moved = 0;
        for (int x = 0; x < 2000; x++) {
            SpawnProfile a = SpawnProfile.choose(all, site(0, 0), 42L, x * 512, -700);
            assertEquals(a, SpawnProfile.choose(all, site(0, 0), 42L, x * 512, -700));
            moved += a.equals(SpawnProfile.choose(all, site(0, 0), 43L, x * 512, -700)) ? 0 : 1;
            seen.merge(a.id(), 1, Integer::sum);
        }
        assertTrue(moved > 500, "seed ignored");
        // Tier 0: swarm 40, brawlers 20, acid 20, skirmishers 10.
        assertEquals(4, seen.size(), seen.toString());
        assertEquals(2000 * 40 / 90.0, seen.get(id("swarm")), 100);
        assertEquals(2000 * 10 / 90.0, seen.get(id("skirmishers")), 60);
    }

    @Test
    void conditionsGateTheChoice() {
        Map<ResourceLocation, String> spawns = new HashMap<>();
        spawns.put(id("swamp"), "{\"weight\": 1, \"when\": {\"biomes\": [\"minecraft:swamp\"], \"min_distance\": 500,"
                + " \"dimensions\": [\"minecraft:overworld\"]}, \"castes\": {\"wflib:grunt\": {\"weight\": 1}}}");
        SpawnProfile p = profile(parse(spawns), "swamp");
        assertTrue(p.when().matches(site(0, 0)));
        assertTrue(!p.when().matches(new SpawnProfile.Site(0, 1000, 0, OVERWORLD, name -> false)));
        assertTrue(!p.when().matches(new SpawnProfile.Site(0, 100, 0, OVERWORLD, name -> true)));
        assertTrue(!p.when().matches(new SpawnProfile.Site(0, 1000, 0, Ids.of("minecraft", "the_nether"), name -> true)));
    }

    @Test
    void packsReplaceAndSwitchOff() {
        Map<ResourceLocation, String> spawns = new HashMap<>(shipped);
        spawns.put(id("brawlers"), "{\"enabled\": false}");
        spawns.put(id("swarm"), "{\"weight\": 0, \"castes\": {\"wflib:digger\": {\"weight\": 1}}}");
        spawns.put(Ids.parse("mypack:farm"), "{\"weight\": 1, \"castes\": {\"wflib:grunt\": {\"weight\": 1}}}");
        GlyphidCastes.Table t = parse(spawns);
        assertNull(t.profile(id("brawlers")));
        assertNotNull(t.profile(Ids.parse("mypack:farm")));
        assertEquals(1F, profile(t, "swarm").expected(0, 0, 6).get(id("digger")), 1.0E-6F);
    }

    @Test
    void badFileNamedAndPreviousTableKept() {
        GlyphidCastes.replace(parse(shipped));
        GlyphidCastes.Table before = GlyphidCastes.table();
        String[] bad = {"{\"weight\": 1, \"castes\": {\"wflib:ghost\": {\"weight\": 1}}}",
                "{\"weight\": 1, \"castes\": {}}",
                "{\"weight\": -1, \"castes\": {\"wflib:grunt\": {\"weight\": 1}}}",
                "{\"weight\": 1, \"wehn\": {}, \"castes\": {\"wflib:grunt\": {\"weight\": 1}}}",
                "{\"weight\": 1, \"castes\": {\"wflib:grunt\": {\"weight\": 1, \"min\": 2, \"max\": 1}}}",
                "not json"};
        for (String json : bad) {
            Map<ResourceLocation, String> spawns = new HashMap<>(shipped);
            spawns.put(Ids.parse("mypack:broken"), json);
            String message = assertThrows(IllegalArgumentException.class, () -> parse(spawns)).getMessage();
            assertTrue(message.contains("mypack:broken"), message);
        }
        assertEquals(before, GlyphidCastes.table());
    }

    @Test
    void warbandRosterFollowsProfileAndDoctrine() {
        GlyphidCastes.Table t = parse(shipped);
        GlyphidCastes.replace(t);
        Map<ResourceLocation, Integer> wants = GlyphidCastes.wants(GlyphidObjective.Kind.MACHINES);
        SpawnProfile siege = profile(t, "siege");
        List<ResourceLocation> late = GlyphidComposition.roster(RandomSource.create(1), siege, 4, 1.0F, 20, wants);
        assertEquals(20, late.size());
        assertTrue(late.stream().anyMatch(c -> GlyphidCastes.get(c).has(GlyphidTags.SABOTAGE)));
        assertTrue(late.stream().filter(c -> GlyphidCastes.get(c).has(GlyphidTags.SIEGE)).count() >= 2);
        assertTrue(late.stream().filter(c -> c.equals(id("nuclear"))).count() <= 1);
        // No sabotage caste fielded at tier 0: the want is skipped, the roster still full and in profile.
        SpawnProfile brawlers = profile(t, "brawlers");
        List<ResourceLocation> early = GlyphidComposition.roster(RandomSource.create(1), brawlers, 0, 0, 10, wants);
        assertEquals(10, early.size());
        for (ResourceLocation c : early) {
            assertTrue(brawlers.expected(0, 0, 12).containsKey(c), c.toString());
        }
        assertEquals(List.of(GlyphidCastes.FALLBACK),
                GlyphidComposition.roster(RandomSource.create(1), null, 0, 0, 1, wants));
    }

    @Test
    void recordKeepsProfileAcrossSave() {
        Colony colony = new Colony(java.util.UUID.randomUUID(), 10, 64, -20, 2);
        colony.profile = id("acid");
        colony.garrisonCastes = Map.of(id("bombardier"), 3);
        Colony loaded = Colony.load(colony.save());
        assertEquals(id("acid"), loaded.profile);
        assertEquals(colony.garrisonCastes, loaded.garrisonCastes);
        assertNull(Colony.load(new Colony(java.util.UUID.randomUUID(), 0, 0, 0, 0).save()).profile);
    }
}
