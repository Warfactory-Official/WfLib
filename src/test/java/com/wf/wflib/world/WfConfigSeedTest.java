package com.wf.wflib.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import com.wf.wflib.world.gen.WfConfig;

import org.junit.jupiter.api.Test;

class WfConfigSeedTest {

    /** Expected values shared with Go {@code TestReseed}. */
    @Test
    void levelSeedPicksLayoutAndRoads() {
        WfConfig c = WfConfig.defaults().reseed(-987654321L);
        assertEquals(4, c.continents);
        assertEquals(-987654321L, c.worldSeed);
        assertEquals(261614, c.layoutSeed);
        assertEquals(910202, c.roadSeed);
        assertNotEquals(c.layoutSeed, WfConfig.defaults().reseed(5).layoutSeed);
    }
}
