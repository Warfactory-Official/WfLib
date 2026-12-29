package com.wf.wflib.world;

import com.golem.spacecore.planet.world.PlanetGeometry;
import com.golem.spacecore.planet.world.PlanetSettings;

import com.wf.wflib.compat.spacecore.SpaceCoreShape;
import com.wf.wflib.world.api.PlanetShape;
import com.wf.wflib.world.api.PlanetShapes;
import com.wf.wflib.world.gen.Layout;
import com.wf.wflib.world.gen.WfConfig;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlanetLayoutTest {

    private static final PlanetShape PLANET = new SpaceCoreShape(new PlanetGeometry(PlanetSettings.forFace(40_000)));

    @BeforeAll
    static void install() {
        PlanetShapes.install(SpaceCoreShape.PROVIDER);
    }

    private static WfConfig config(long seed) {
        return WfConfig.planetDefaults().reseed(seed);
    }

    @Test
    void columnsAndDirectionsAreInverse() {
        for (int i = 0; i < 2000; i++) {
            double up = 1 - 2 * (i + 0.5) / 2000, flat = Math.sqrt(1 - up * up), turn = i * 2.399963;
            double[] d = { up, flat * Math.cos(turn), flat * Math.sin(turn) };
            double[] at = PLANET.column(d);
            assertTrue(PLANET.onFace((int) Math.floor(at[0]), (int) Math.floor(at[1])));
            assertTrue(PLANET.distance(d, PLANET.direction(at[0], at[1])) < 0.1);
        }
    }

    @Test
    void northIsTowardsNegativeZOnTheFirstFace() {
        assertTrue(PLANET.direction(0.5, -15_000.0)[0] > 0.5);
        assertEquals(0.0, PlanetShape.latitude(PLANET.direction(5_000.0, 0.0)), 1e-6);
    }

    @Test
    void continentsKeepTheirShareOfThePlanetApartFromEachOther() {
        for (long seed = 1; seed <= 6; seed++) {
            WfConfig c = config(seed);
            Layout l = Layout.place(c);
            assertEquals(c.continents, l.continents.size());
            assertTrue(l.landFraction > 0.33 && l.landFraction < 0.43, "seed " + seed + ": " + l.landFraction);
            for (Layout.Continent a : l.continents) {
                for (Layout.Continent b : l.continents) {
                    if (a.index() >= b.index()) {
                        continue;
                    }
                    for (Layout.Disc p : a.lobes()) {
                        for (Layout.Disc q : b.lobes()) {
                            assertTrue(PLANET.distance(p.x(), p.z(), q.x(), q.z()) > p.r() + q.r());
                        }
                    }
                }
            }
        }
    }

    @Test
    void sameSeedSameContinents() {
        assertEquals(Layout.place(config(9)).continents, Layout.place(config(9)).continents);
    }

    @Test
    void planetKeySurvivesTheConfigAndFlatOnesNeverShowIt() {
        assertEquals(40_000, WfConfig.parse(config(3).json()).planetFace);
        assertTrue(!WfConfig.defaults().json().contains("planet_face"));
        assertEquals(List.of(), WfConfig.defaults().spawns());
    }
}
