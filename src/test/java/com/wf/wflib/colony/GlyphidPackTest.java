package com.wf.wflib.colony;

import com.google.gson.JsonParser;
import com.wf.wflib.colony.api.GlyphidCaste;
import com.wf.wflib.colony.api.GlyphidCastes;
import com.wf.wflib.colony.api.GlyphidObjective;
import com.wf.wflib.colony.api.capability.GlyphidTags;
import com.wf.wflib.colony.glyphid.GlyphidBodyPlan;
import com.wf.wflib.colony.glyphid.capability.Capabilities;
import com.wf.wflib.colony.glyphid.capability.DigCapability;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The shipped glyphid pack parses, and the parser refuses what it must. */
class GlyphidPackTest {

    private static final String ROOT = "/data/wflib/wflib/";
    private static final String[] CASTES = {"grunt", "scout", "bombardier", "blaster", "brawler", "digger", "behemoth",
            "nuclear", "brenda"};
    private static final String[] DOCTRINES = {"machines", "breach", "player"};

    @BeforeAll
    static void capabilities() {
        Capabilities.init();
    }

    static String file(String path) {
        try (InputStream in = GlyphidPackTest.class.getResourceAsStream(ROOT + path)) {
            assertNotNull(in, path);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static GlyphidBodyPlan plan(String name) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("wflib", name);
        return GlyphidBodyPlan.parse(id, JsonParser.parseString(file("glyphid_body_plans/" + name + ".json")).getAsJsonObject());
    }

    private static Map<ResourceLocation, String> files(String dir, String... names) {
        Map<ResourceLocation, String> out = new HashMap<>();
        for (String n : names) {
            out.put(ResourceLocation.fromNamespaceAndPath("wflib", n), file(dir + "/" + n + ".json"));
        }
        return out;
    }

    private static GlyphidCastes.Table parse(Map<ResourceLocation, String> castes) {
        return GlyphidCastes.parse(files("glyphid_body_plans", "standard"), castes, files("glyphid_doctrines", DOCTRINES));
    }

    private static GlyphidCaste caste(GlyphidCastes.Table t, String name) {
        return t.byId().get(ResourceLocation.fromNamespaceAndPath("wflib", name));
    }

    @Test
    void shippedPackLoads() {
        GlyphidCastes.Table t = parse(files("glyphid_castes", CASTES));
        assertEquals(CASTES.length, t.all().size());
        assertEquals(GlyphidCastes.FALLBACK, t.fallback().id());
        assertEquals(125, caste(t, "behemoth").stats().health());
        for (int i = 0; i < t.all().size(); i++) {
            assertEquals(i, t.all().get(i).index());
        }
        assertEquals(1, t.doctrines().get(GlyphidObjective.Kind.MACHINES).wants().get(GlyphidTags.SABOTAGE));
    }

    @Test
    void capabilitiesCarryTagsAndFlags() {
        GlyphidCastes.Table t = parse(files("glyphid_castes", CASTES));
        GlyphidCaste nuclear = caste(t, "nuclear"), scout = caste(t, "scout"), digger = caste(t, "digger");
        assertTrue(nuclear.has(GlyphidTags.SABOTAGE));
        assertFalse(nuclear.simmable());
        assertTrue(scout.solitary() && !scout.simmable());
        assertFalse(scout.has(GlyphidTags.BREACH));
        assertTrue(caste(t, "bombardier").has(GlyphidTags.SIEGE));
        DigCapability.Params dig = digger.params(Capabilities.DIG);
        assertEquals(6.25, dig.strength());
        assertTrue(dig.despiteConfig());
        assertTrue(caste(t, "grunt").simmable());
    }

    @Test
    void packCasteMixesCapabilities() {
        Map<ResourceLocation, String> castes = files("glyphid_castes", CASTES);
        // A leaping sapper: brawler body, nuclear's charge.
        String leap = file("glyphid_castes/brawler.json");
        String detonate = file("glyphid_castes/nuclear.json");
        String detonateBlock = detonate.substring(detonate.indexOf("\"wflib:detonate\""), detonate.lastIndexOf('}', detonate.lastIndexOf('}') - 1));
        castes.put(ResourceLocation.parse("mypack:sapper"), leap.replace("\"wflib:leap\"", detonateBlock + ",\n    \"wflib:leap\""));
        GlyphidCaste sapper = parse(castes).byId().get(ResourceLocation.parse("mypack:sapper"));
        assertTrue(sapper.has(GlyphidTags.SABOTAGE) && sapper.has(GlyphidTags.ASSAULT));
        assertNotNull(sapper.params(Capabilities.LEAP));
    }

    @Test
    void warbandRosterFillsDoctrineFirst() {
        GlyphidCastes.replace(parse(files("glyphid_castes", CASTES)));
        Map<ResourceLocation, Integer> wants = GlyphidCastes.wants(GlyphidObjective.Kind.MACHINES);
        java.util.List<ResourceLocation> late = GlyphidComposition.roster(net.minecraft.util.RandomSource.create(1), 1.0F,
                10, wants);
        assertEquals(10, late.size());
        assertTrue(late.stream().anyMatch(id -> GlyphidCastes.get(id).has(GlyphidTags.SABOTAGE)));
        assertTrue(late.stream().filter(id -> GlyphidCastes.get(id).has(GlyphidTags.SIEGE)).count() >= 2);
        // Evolution 0: no sabotage caste unlocked; the want is skipped, the roster still full.
        java.util.List<ResourceLocation> early = GlyphidComposition.roster(net.minecraft.util.RandomSource.create(1), 0.0F,
                10, wants);
        assertEquals(10, early.size());
        assertTrue(early.stream().noneMatch(id -> GlyphidCastes.get(id).has(GlyphidTags.SABOTAGE)));
    }

    @Test
    void refusesBadPacks() {
        Map<ResourceLocation, String> noGrunt = files("glyphid_castes", CASTES);
        noGrunt.remove(GlyphidCastes.FALLBACK);
        assertTrue(assertThrows(IllegalArgumentException.class, () -> parse(noGrunt)).getMessage().contains("wflib:grunt"));

        Map<ResourceLocation, String> unknownCap = files("glyphid_castes", CASTES);
        unknownCap.put(GlyphidCastes.FALLBACK, file("glyphid_castes/grunt.json").replace("wflib:dig", "wflib:nope"));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> parse(unknownCap)).getMessage().contains("wflib:nope"));

        Map<ResourceLocation, String> badBrood = files("glyphid_castes", CASTES);
        badBrood.put(ResourceLocation.fromNamespaceAndPath("wflib", "brenda"),
                file("glyphid_castes/brenda.json").replace("\"caste\": \"wflib:grunt\"", "\"caste\": \"wflib:ghost\""));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> parse(badBrood)).getMessage().contains("wflib:ghost"));

        Map<ResourceLocation, String> shares = Map.of(ResourceLocation.fromNamespaceAndPath("wflib", "standard"),
                file("glyphid_body_plans/standard.json").replace("0.36", "0.5"));
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> GlyphidCastes.parse(shares, files("glyphid_castes", CASTES), Map.of())).getMessage().contains("sum"));
    }
}
