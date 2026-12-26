package com.wf.wflib.ammo.client;

import com.wf.gemrender.rig.RigGeometry;
import com.wf.wflib.ammo.AmmoCatalogue;
import com.wf.wflib.ammo.api.Ammo;
import com.wf.wflib.ammo.api.AmmoVariant;
import com.wf.wflib.ammo.api.Calibre;
import com.wf.wflib.ammo.api.CalibreKind;
import com.wf.wflib.ammo.api.CartridgeLook;
import com.wf.wflib.ammo.api.CaseMaterial;
import com.wf.wflib.ammo.api.Casing;
import com.wf.wflib.ammo.api.ProjectileLook;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import com.wf.wflib.platform.ids.Ids;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AmmoMeshesTest {

    @BeforeAll
    static void defineCatalogue() {
        AmmoCatalogue.define();
    }

    private static final AmmoMeshes.Uv UV = new AmmoMeshes.Uv() {
        @Override
        public float u(int rgb) {
            return (rgb & 0xFF) / 255f;
        }

        @Override
        public float v(int rgb) {
            return (rgb >> 8 & 0xFF) / 255f;
        }
    };

    /** z extent, max radius, signed volume (outward winding => > 0). */
    private static double[] stats(RigGeometry g) {
        float[] p = g.positions();
        double zmin = 1e9, zmax = -1e9, rmax = 0, vol = 0;
        for (int i = 0; i < p.length; i += 3) {
            zmin = Math.min(zmin, p[i + 2]);
            zmax = Math.max(zmax, p[i + 2]);
            rmax = Math.max(rmax, Math.hypot(p[i], p[i + 1]));
        }
        int[] ix = g.indices();
        for (int t = 0; t < ix.length; t += 3) {
            int a = ix[t] * 3, b = ix[t + 1] * 3, c = ix[t + 2] * 3;
            vol += (p[a] * (p[b + 1] * p[c + 2] - p[b + 2] * p[c + 1])
                    - p[a + 1] * (p[b] * p[c + 2] - p[b + 2] * p[c])
                    + p[a + 2] * (p[b] * p[c + 1] - p[b + 1] * p[c])) / 6.0;
        }
        return new double[]{zmin, zmax, rmax, vol};
    }

    @Test
    void cartridgeSpansOverallLengthWithinRim() {
        for (AmmoVariant v : Ammo.catalogueVariants()) {
            Calibre c = Ammo.catalogueCalibre(v.calibre());
            ProjectileLook look = ProjectileLook.resolve(c, v);
            double[] s = stats(AmmoMeshes.cartridge(c, look, ProjectileLook.COPPER, UV));
            double len = c.hasCase() ? c.overallMm() : look.lengthMm();
            assertEquals(0, s[0], 1e-6, v.id().toString());
            assertEquals(len / 1000, s[1], 1e-5, v.id().toString());
            if (c.hasCase()) {
                assertTrue(s[2] <= Math.max(Math.max(c.rimMm(), c.caseMm()), c.bulletMm() * 1.04) / 2000 + 1e-6, v.id().toString());
            }
            assertTrue(s[3] > 0, v.id() + " inside out: volume " + s[3]);
        }
    }

    @Test
    void projectileSpansLookLength() {
        for (AmmoVariant v : Ammo.catalogueVariants()) {
            ProjectileLook look = ProjectileLook.resolve(Ammo.catalogueCalibre(v.calibre()), v);
            double[] s = stats(AmmoMeshes.projectile(look, UV));
            assertEquals(0, s[0], 1e-6, v.id().toString());
            assertEquals(look.lengthMm() / 1000, s[1], 1e-5, v.id().toString());
            assertTrue(s[3] > 0, v.id() + " inside out");
        }
    }

    /** Flame: nozzle ring (z 0) = the rocket's tail ring, tip FLAME_LENGTH nozzle radii behind, outward. */
    @Test
    void flameBehindTheNozzle() {
        int n = 0;
        for (AmmoVariant v : Ammo.catalogueVariants()) {
            ProjectileLook look = ProjectileLook.resolve(Ammo.catalogueCalibre(v.calibre()), v);
            if (!look.flame()) {
                continue;
            }
            n++;
            float rn = AmmoMeshes.nozzle(look);
            double[] s = stats(AmmoMeshes.flame(look, UV));
            assertEquals(-AmmoMeshes.FLAME_LENGTH * rn, s[0], 1e-6, v.id().toString());
            assertEquals(0, s[1], 1e-6, v.id().toString());
            assertEquals(1.25 * rn, s[2], 1e-6, v.id().toString());
            assertTrue(s[3] > 0, v.id() + " inside out");
            float[] p = AmmoMeshes.projectile(look, UV).positions();
            double tail = 0;
            for (int i = 0; i < p.length; i += 3) {
                if (p[i + 2] == 0) {
                    tail = Math.max(tail, Math.hypot(p[i], p[i + 1]));
                }
            }
            assertEquals(rn, tail, 1e-6, v.id() + " tail ring");
        }
        assertTrue(n > 0, "no flame look in the catalogue");
    }

    @Test
    void tipColouredOnlyWhenSet() {
        Calibre c = Ammo.catalogueCalibre(Ids.of("wflib", "5.56x45"));
        AmmoVariant m855 = Ammo.catalogueVariant(Ids.of("wflib",
                "5.56x45/ball"));
        RigGeometry g = AmmoMeshes.cartridge(c, ProjectileLook.resolve(c, m855), ProjectileLook.COPPER, UV);
        float tipU = UV.u(m855.tip()), tipV = UV.v(m855.tip());
        boolean found = false;
        float[] t = g.texCoords();
        for (int i = 0; i < t.length; i += 2) {
            found |= t[i] == tipU && t[i + 1] == tipV;
        }
        assertTrue(found, "M855 green tip drawn");
    }

    /** The palette {@code AmmoModels.init} builds: a mesh colour missing from it throws. */
    private static AmmoPalette palette() {
        List<Integer> rgbs = new ArrayList<>();
        AmmoMeshes.colours().forEach(rgbs::add);
        for (CaseMaterial m : CaseMaterial.values()) {
            rgbs.add(m.rgb);
        }
        for (AmmoVariant v : Ammo.catalogueVariants()) {
            Calibre c = Ammo.catalogueCalibre(v.calibre());
            AmmoMeshes.colours(ProjectileLook.resolve(c, v), CartridgeLook.resolve(c, v)).forEach(rgbs::add);
        }
        return new AmmoPalette(rgbs);
    }

    private static boolean uses(RigGeometry g, AmmoPalette p, int rgb) {
        float[] t = g.texCoords();
        for (int i = 0; i < t.length; i += 2) {
            if (t[i] == p.u(rgb) && t[i + 1] == p.v(rgb)) {
                return true;
            }
        }
        return false;
    }

    /** Every triangle wound to face the way its vertex normals point. */
    private static void assertOutward(RigGeometry g, String name) {
        float[] p = g.positions(), n = g.normals();
        int[] ix = g.indices();
        for (int t = 0; t < ix.length; t += 3) {
            int a = ix[t] * 3, b = ix[t + 1] * 3, c = ix[t + 2] * 3;
            float ux = p[b] - p[a], uy = p[b + 1] - p[a + 1], uz = p[b + 2] - p[a + 2];
            float vx = p[c] - p[a], vy = p[c + 1] - p[a + 1], vz = p[c + 2] - p[a + 2];
            float nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
            double area = Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (area > 1e-12) {
                double dot = (nx * (n[a] + n[b] + n[c]) + ny * (n[a + 1] + n[b + 1] + n[c + 1])
                        + nz * (n[a + 2] + n[b + 2] + n[c + 2])) / area;
                assertTrue(dot > 0, name + " triangle " + t / 3 + " faces inward");
            }
        }
    }

    @Test
    void liveRoundsDrawWithThePaletteAndTheirMarkings() {
        AmmoPalette p = palette();
        for (AmmoVariant v : Ammo.catalogueVariants()) {
            Calibre c = Ammo.catalogueCalibre(v.calibre());
            ProjectileLook look = ProjectileLook.resolve(c, v);
            CartridgeLook cl = CartridgeLook.resolve(c, v);
            RigGeometry g = AmmoMeshes.cartridge(c, look, cl, p);
            AmmoMeshes.projectile(look, p);
            String name = v.id().toString();
            double[] s = stats(g);
            assertEquals(0, s[0], 1e-6, name);
            assertEquals((c.hasCase() ? c.overallMm() : look.lengthMm()) / 1000, s[1], 1e-5, name);
            assertTrue(s[3] > 0, name + " inside out");
            assertOutward(g, name);
            if (!c.hasCase()) {
                continue;
            }
            assertTrue(s[2] <= Math.max(Math.max(c.rimMm(), c.caseMm()), c.bulletMm() * 1.04) / 2000 + 1e-6, name);
            assertTrue(uses(g, p, cl.caseRgb()), name + " case colour");
            assertTrue(cl.rimfire() || uses(g, p, cl.primerRgb()), name + " primer");
            boolean small = c.kind() == CalibreKind.PISTOL || c.kind() == CalibreKind.RIFLE;
            if (small) {
                for (int rgb : new int[]{cl.tipRgb(), cl.bandRgb(), cl.sealantRgb(), cl.annulusRgb()}) {
                    assertTrue(rgb < 0 || uses(g, p, rgb), name + " marking #" + Integer.toHexString(rgb));
                }
            }
        }
    }

    @Test
    void spentCasesAreOpenStruckAndBulletless() {
        AmmoPalette p = palette();
        int n = 0;
        for (AmmoVariant v : Ammo.catalogueVariants()) {
            Calibre c = Ammo.catalogueCalibre(v.calibre());
            if (c.casing() == Casing.NONE) {
                continue;
            }
            n++;
            CartridgeLook cl = CartridgeLook.resolve(c, v);
            RigGeometry g = AmmoMeshes.casing(c, cl, p);
            String name = v.id().toString();
            double[] s = stats(g);
            assertEquals(0, s[0], 1e-6, name);
            assertEquals(AmmoMeshes.casingLengthMm(c) / 1000, s[1], 1e-5, name);
            assertTrue(s[2] <= Math.max(c.rimMm(), c.caseMm()) / 2000 + 1e-6, name + " radius " + s[2]);
            assertTrue(s[3] > 0, name + " inside out");
            assertOutward(g, name);
            assertTrue(cl.rimfire() || uses(g, p, ProjectileLook.DARK), name + " struck primer");
            int tip = cl.tipRgb();
            if (tip >= 0 && cl.colours().filter(rgb -> rgb == tip).count() == 1) {
                assertFalse(uses(g, p, tip), name + " bullet tip on a spent case");
            }
            // open mouth: nothing near the axis in the top half
            float[] pos = g.positions();
            for (int i = 0; i < pos.length; i += 3) {
                if (Math.hypot(pos[i], pos[i + 1]) < c.bulletMm() / 8000) {
                    assertTrue(pos[i + 2] < s[1] / 2, name + " mouth closed at z " + pos[i + 2]);
                }
            }
        }
        assertTrue(n > 100, "cased variants " + n);
    }

    /** Coincident bullet vertices ahead of the shank share one normal: no lit steps along the ogive. */
    @Test
    void bulletNoseShadesSmooth() {
        AmmoVariant ball = Ammo.catalogueVariant(rl("7.62x51/ball"));
        Calibre c = Ammo.catalogueCalibre(ball.calibre());
        RigGeometry g = AmmoMeshes.cartridge(c, ProjectileLook.resolve(c, ball), CartridgeLook.resolve(c, ball), palette());
        float[] p = g.positions(), n = g.normals();
        float from = (c.caseLengthMm() + (c.overallMm() - c.caseLengthMm()) * 0.3f) / 1000, to = c.overallMm() * 0.995f / 1000;
        int pairs = 0;
        for (int i = 0; i < p.length; i += 3) {
            for (int j = i + 3; j < p.length && p[i + 2] > from && p[i + 2] < to; j += 3) {
                if (Math.abs(p[i] - p[j]) + Math.abs(p[i + 1] - p[j + 1]) + Math.abs(p[i + 2] - p[j + 2]) < 1e-7f) {
                    assertEquals(1, n[i] * n[j] + n[i + 1] * n[j + 1] + n[i + 2] * n[j + 2], 1e-4, "z " + p[i + 2]);
                    pairs++;
                }
            }
        }
        assertTrue(pairs > 50, "shared vertices " + pairs);
    }

    /** Icons drop scale: launcher rounds must differ in outline or colours. */
    @Test
    void launcherRoundsAllLookDifferent() {
        AmmoPalette p = palette();
        Map<String, String> seen = new HashMap<>();
        for (AmmoVariant v : Ammo.catalogueVariants()) {
            Calibre c = Ammo.catalogueCalibre(v.calibre());
            if (c.kind() != CalibreKind.GRENADE) {
                continue;
            }
            RigGeometry g = AmmoMeshes.cartridge(c, ProjectileLook.resolve(c, v), CartridgeLook.resolve(c, v), p);
            double length = stats(g)[1];
            StringBuilder look = new StringBuilder();
            for (float x : g.positions()) {
                look.append(Math.round(x / length * 50)).append(',');
            }
            String other = seen.put(look + Arrays.toString(g.texCoords()), v.id().toString());
            assertNull(other, v.id() + " looks like " + other);
        }
        assertTrue(seen.size() > 15, "launcher rounds " + seen.size());
    }

    @Test
    void firedShotshellOpensLonger() {
        Calibre ga = Ammo.catalogueCalibre(rl("12ga"));
        assertEquals(69.9f, AmmoMeshes.casingLengthMm(ga), 0.05f);
        Calibre nato = Ammo.catalogueCalibre(rl("5.56x45"));
        assertEquals(nato.caseLengthMm(), AmmoMeshes.casingLengthMm(nato));
    }

    @Test
    void casingKeySharedByLoadsWithTheSameCase() {
        assertEquals(key("5.56x45/ball"), key("5.56x45/tracer"));
        assertNotEquals(key("12ga/buck"), key("12ga/slug"));
        assertNotEquals(key("5.56x45/ball"), key("7.62x51/ball"));
    }

    private static ResourceLocation rl(String path) {
        return Ids.of("wflib", path);
    }

    private static ResourceLocation key(String variant) {
        AmmoVariant v = Ammo.catalogueVariant(rl(variant));
        Calibre c = Ammo.catalogueCalibre(v.calibre());
        return AmmoMeshes.casingKey(c, CartridgeLook.resolve(c, v));
    }
}
