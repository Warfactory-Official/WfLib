package com.wf.wflib.ammo;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import com.wf.wflib.ammo.api.Ammo;
import com.wf.wflib.ammo.api.AmmoVariant;
import com.wf.wflib.ammo.api.Calibre;
import com.wf.wflib.ammo.api.CalibreKind;
import com.wf.wflib.ammo.api.CartridgeLook;
import com.wf.wflib.ammo.api.CaseMaterial;
import com.wf.wflib.platform.ids.Ids;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AmmoCatalogueTest {

    @BeforeAll
    static void defineCatalogue() {
        AmmoCatalogue.define();
    }

    private static ResourceLocation rl(String p) {
        return Ids.of("wflib", p);
    }

    private static Map<ResourceLocation, List<AmmoVariant>> byCalibre() {
        return Ammo.catalogueVariants().stream().collect(Collectors.groupingBy(AmmoVariant::calibre));
    }

    @Test
    void coreClasses() {
        Map<String, com.wf.wflib.damage.api.Core> expected = Map.of(
                "5.56x45/ball", com.wf.wflib.damage.api.Core.TIP, "5.56x45/m855a1", com.wf.wflib.damage.api.Core.TIP,
                "5.56x45/ap", com.wf.wflib.damage.api.Core.TUNGSTEN, "7.62x39/ap", com.wf.wflib.damage.api.Core.HARD,
                "7.62x51/ap", com.wf.wflib.damage.api.Core.HARD, "7.62x51/m61", com.wf.wflib.damage.api.Core.HARD,
                "7.62x51/ball", com.wf.wflib.damage.api.Core.SOFT, "9x19/ball", com.wf.wflib.damage.api.Core.SOFT,
                "12.7x99/slap", com.wf.wflib.damage.api.Core.TUNGSTEN, "5.56x45/sff", com.wf.wflib.damage.api.Core.HARD);
        expected.forEach((id, core) -> assertEquals(core, AmmoCatalogue.variant(rl(id)).core(), id));
    }

    @Test
    void specCalibresWithTheirVariants() {
        Map<ResourceLocation, List<AmmoVariant>> by = byCalibre();
        for (String c : List.of("9x19", "11.43x23", "5.56x45", "5.45x39", "7.62x39", "7.62x51", "7.62x54r",
                "9.3x64", "8.6x70", "12.7x99", "12.7x108")) {
            assertNotNull(Ammo.catalogueCalibre(rl(c)), c);
            assertEquals(rl(c + "/ball"), by.get(rl(c)).getFirst().id(), c + " default = ball");
        }
        for (String c : List.of("5.56x45", "5.45x39", "7.62x39", "7.62x51", "7.62x54r", "12.7x99", "12.7x108")) {
            AmmoVariant t = Ammo.catalogueVariant(rl(c + "/tracer"));
            assertNotEquals(AmmoVariant.NONE, t.tracer(), c);
            assertTrue(Ammo.catalogueVariant(rl(c + "/ap")).blockPen() > Ammo.catalogueVariant(rl(c + "/ball")).blockPen(), c);
        }
        for (String c : List.of("9x19", "5.45x39", "7.62x39")) {
            assertTrue(Ammo.catalogueVariant(rl(c + "/subsonic")).speed() < 343, c);
        }
        assertEquals(9, Ammo.catalogueVariant(rl("12ga/buck")).pellets());
        assertNotNull(Ammo.catalogueVariant(rl("12ga/slug")));
        assertNotNull(Ammo.catalogueVariant(rl("40x46/he")).explosive());
        for (String c : List.of("20x102", "25x137", "30x173")) {
            assertNotNull(Ammo.catalogueVariant(rl(c + "/he")).explosive(), c);
            assertEquals(CalibreKind.AUTOCANNON, Ammo.catalogueCalibre(rl(c)).kind());
        }
        for (String c : List.of("105mm", "120mm", "125mm")) {
            assertNull(Ammo.catalogueVariant(rl(c + "/apfsds")).explosive(), c);
            assertEquals("shaped_charge", Ammo.catalogueVariant(rl(c + "/heat")).explosive().warhead().getPath(), c);
            assertNotNull(Ammo.catalogueVariant(rl(c + "/he")).explosive(), c);
        }
    }

    private static void assertNull(Object o, String m) {
        assertEquals(null, o, m);
    }

    @Test
    void everyCalibreHasAVariantAndAnItemModel() {
        Map<ResourceLocation, List<AmmoVariant>> by = byCalibre();
        for (Calibre c : Ammo.catalogueCalibres()) {
            assertFalse(by.getOrDefault(c.id(), List.of()).isEmpty(), c.id().toString());
            Path json = Path.of("src/main/resources/assets", c.itemId().getNamespace(), "models/item",
                    c.itemId().getPath() + ".json");
            assertTrue(Files.isRegularFile(json), json.toString());
        }
    }

    @Test
    void variantIdsAreCalibreSlashRole() {
        for (AmmoVariant v : Ammo.catalogueVariants()) {
            assertTrue(v.id().getPath().startsWith(v.calibre().getPath() + "/"), v.id().toString());
            assertTrue(v.projectileMassKg() > 0 && v.speed() > 0, v.id().toString());
        }
    }

    private static CartridgeLook look(AmmoVariant v) {
        return CartridgeLook.resolve(Ammo.catalogueCalibre(v.calibre()), v);
    }

    @Test
    void shotshellLoadsHaveTheirOwnHullColour() {
        for (String c : List.of("12ga", "23x75r")) {
            List<AmmoVariant> vs = byCalibre().get(rl(c));
            assertEquals(vs.size(), vs.stream().map(v -> look(v).caseRgb()).distinct().count(), c);
        }
    }

    /** Loads of one calibre look different, bar those that are marked alike in service. */
    @Test
    void loadsOfACalibreAreDistinct() {
        Set<Set<String>> alike = Set.of(Set.of("5.45x39/ap_7n24", "5.45x39/ap_7n39"),
                Set.of("7.62x51/ap", "7.62x51/m61"), Set.of("7.62x51/m118lr", "7.62x51/mk316"));
        byCalibre().forEach((c, vs) -> {
            if (Ammo.catalogueCalibre(c).kind() != CalibreKind.PISTOL && Ammo.catalogueCalibre(c).kind()
                    != CalibreKind.RIFLE && Ammo.catalogueCalibre(c).kind() != CalibreKind.SHOTSHELL) {
                return;
            }
            for (int i = 0; i < vs.size(); i++) {
                for (int j = i + 1; j < vs.size(); j++) {
                    Set<String> pair = Set.of(vs.get(i).id().getPath(), vs.get(j).id().getPath());
                    assertEquals(alike.contains(pair), look(vs.get(i)).equals(look(vs.get(j))), pair.toString());
                }
            }
        });
    }

    @Test
    void casesColouredByTheirMaterial() {
        for (String c : List.of("5.45x39", "7.62x39", "9x39", "5.8x42")) {
            assertEquals(CaseMaterial.LACQUERED_STEEL, Ammo.catalogueCalibre(rl(c)).caseMaterial(), c);
        }
        for (String c : List.of("9x18", "7.62x25", "7.62x54r")) {
            assertEquals(CaseMaterial.COPPER_WASHED_STEEL, Ammo.catalogueCalibre(rl(c)).caseMaterial(), c);
        }
        // Polte headstamp "67": 67 % copper brass
        assertEquals(CaseMaterial.BRASS, Ammo.catalogueCalibre(rl("13.2x92sr")).caseMaterial());
        for (AmmoVariant v : Ammo.catalogueVariants()) {
            Calibre c = Ammo.catalogueCalibre(v.calibre());
            if (c.kind() != CalibreKind.SHOTSHELL) {
                assertEquals(c.caseMaterial().rgb, look(v).caseRgb(), v.id().toString());
            }
        }
        for (CaseMaterial m : CaseMaterial.values()) {
            assertEquals(m, CaseMaterial.byKey(m.key));
        }
    }

    @Test
    void itemIdSanitised() {
        assertEquals(rl("cartridge_5_56x45"), Ammo.catalogueCalibre(rl("5.56x45")).itemId());
        assertEquals(rl("cartridge_12ga"), Ammo.catalogueCalibre(rl("12ga")).itemId());
    }

    @Test
    void duplicateIdNamesBothSources() {
        Calibre c = Ammo.catalogueCalibre(rl("5.56x45"));
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> Ammo.register(c, "packA"));
        assertTrue(e.getMessage().contains("packA") && e.getMessage().contains("wflib"), e.getMessage());
        AmmoVariant v = Ammo.catalogueVariant(rl("5.56x45/ball"));
        e = assertThrows(IllegalStateException.class, () -> Ammo.register(v, "packB"));
        assertTrue(e.getMessage().contains("packB") && e.getMessage().contains("wflib"), e.getMessage());
        AmmoVariant clash = AmmoVariant.builder(rl("9x19"), rl("9x19"), "x").flight(300, 0.008f, 0).build();
        e = assertThrows(IllegalStateException.class, () -> Ammo.register(clash, "packC"));
        assertTrue(e.getMessage().contains("packC"), e.getMessage());
    }

    @Test
    void ballPenAnchorsAndEnergyScaling() {
        assertEquals(10f, Ammo.catalogueVariant(rl("5.56x45/ball")).blockPen());
        assertEquals(16f, Ammo.catalogueVariant(rl("7.62x51/ball")).blockPen());
        assertEquals(40f, Ammo.catalogueVariant(rl("12.7x99/ball")).blockPen());
        assertTrue(Ammo.catalogueVariant(rl("9x19/subsonic")).blockPen() < Ammo.catalogueVariant(rl("9x19/ball")).blockPen());
    }

    @Test
    void quadDragIsConverterFormula() {
        // converted-pack reference quad_drag(5.70, 4.0, 0.30) = 0.001172214
        assertEquals(0.001172214, AmmoCatalogue.quadDrag(5.70f, 4.0f, 0.30f), 1e-8);
    }

    @Test
    void twelveGaugeShellsHaveOneHullEach() {
        Map<String, List<String>> families = Map.of(
                "birdshot", List.of("birdshot_fine", "birdshot_small", "birdshot_large"),
                "buck", List.of("buck_small", "buck", "buck_large"),
                "slug", List.of("slug", "sabot"),
                "specialty", List.of("beanbag", "breaching", "signal", "dragons_breath"));
        Calibre ga = Ammo.catalogueCalibre(rl("12ga"));
        Set<Integer> seen = new java.util.HashSet<>();
        families.forEach((family, ids) -> {
            for (String id : ids) {
                int rgb = CartridgeLook.resolve(ga, Ammo.catalogueVariant(rl("12ga/" + id))).caseRgb();
                assertTrue(seen.add(rgb), id + " repeats a hull colour");
                int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
                switch (family) {
                    case "birdshot" -> assertTrue(g > r && g > b, id + " not green");
                    case "buck" -> assertTrue(r > g * 2 && r > b * 2 || r > 200, id + " not red");
                    case "slug" -> assertTrue(b > r && b > g - 20, id + " not blue");
                    default -> {
                    }
                }
            }
        });
    }

    @Test
    void dragonsBreathSetsAlightAndBurns() {
        List<String> effects = Ammo.catalogueVariant(rl("12ga/dragons_breath")).effects().stream()
                .map(e -> e.id().getPath()).toList();
        assertTrue(effects.contains("ignite"), effects.toString());
        assertTrue(effects.contains("damage"), effects.toString());
    }
}
