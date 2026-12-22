package com.wf.wflib.world;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.wf.wflib.world.api.SpawnAreas;
import com.wf.wflib.world.gen.Validate;
import com.wf.wflib.world.gen.WfConfig;

import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpawnAreasTest {

    private static final String AREAS = "[{\"x\":100,\"z\":-200,\"radius\":50},{\"x\":-9000,\"z\":0,\"radius\":800}]";

    @Test
    void homesSpreadEvenlyAndStay() {
        Random random = new Random(1);
        int[] hits = new int[3];
        for (int i = 0; i < 30_000; i++) {
            UUID id = new UUID(random.nextLong(), random.nextLong());
            int home = SpawnAreas.home(id, 42, 3);
            assertEquals(home, SpawnAreas.home(id, 42, 3));
            hits[home]++;
        }
        for (int h : hits) {
            assertEquals(10_000, h, 500);
        }
    }

    @Test
    void configRoundTripsIntoTheDatapackCodec() {
        WfConfig c = WfConfig.parse("{\"spawns\":" + AREAS + "}");
        WfConfig back = c.copy();
        assertEquals(2, back.spawns().size());
        var parsed = SpawnAreas.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"areas\":"
                + WfConfig.GSON.toJson(back.spawns()) + "}")).getOrThrow();
        assertEquals(new SpawnAreas.Area(-9000, 0, 800), parsed.areas().get(1));
        assertThrows(IllegalArgumentException.class, () -> WfConfig.parse("{\"spawns\":[{\"y\":1}]}"));
    }

    @Test
    void emptyListLeavesTheGoSchemaUntouched() {
        WfConfig c = WfConfig.defaults();
        c.spawns();
        assertFalse(c.json().contains("spawns"));
    }

    @Test
    void validation() {
        WfConfig c = WfConfig.parse("{\"spawns\":[{\"x\":90000,\"z\":0,\"radius\":0}]}");
        assertEquals(2, Validate.config(c).stream().filter(s -> s.startsWith("spawn area 0")).count());
    }

    @Test
    void distanceIsToTheEdge() {
        SpawnAreas.Area a = new SpawnAreas.Area(100, 0, 50);
        assertEquals(0, a.distance(120, 0));
        assertEquals(30, a.distance(180, 0), 1e-9);
        assertTrue(a.contains(150, 0));
    }
}
