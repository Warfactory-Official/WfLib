package com.wf.wflib.world.client.editor;

import com.golem.spacecore.planet.world.PlanetGeometry;
import com.golem.spacecore.planet.world.PlanetSettings;

import com.wf.wflib.compat.spacecore.SpaceCoreShape;
import com.wf.wflib.world.api.PlanetShape;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LayerGlowTest {

    private static final PlanetShape PLANET = new SpaceCoreShape(new PlanetGeometry(PlanetSettings.forFace(40_000)));

    @Test
    void lightsFromTheLeastToTheMost() {
        LayerGlow zone = new LayerGlow(PLANET, (x, z) -> Math.hypot(x, z) < 5_000 ? 2 : Math.hypot(x, z) < 9_000 ? 1.5 : 1);
        assertEquals(1, zone.at(100, 100));
        assertEquals(0.5, zone.at(7_000, 0));
        assertEquals(0, zone.at(12_000, 0));
    }

    @Test
    void aLayerThatIsTheSameEverywhereIsDark() {
        assertEquals(0, new LayerGlow(PLANET, (x, z) -> 1).at(0, 0));
    }

    @Test
    void aSpotBetweenTheSamplesIsLit() {
        LayerGlow spot = new LayerGlow(PLANET, (x, z) -> x == 33 && z == 77 ? 2 : 1);
        assertEquals(1, spot.at(33, 77));
        assertEquals(0, spot.at(34, 77));
    }
}
