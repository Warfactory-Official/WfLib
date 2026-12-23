package com.wf.wflib.audio.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SurroundingsTest {
    @Test
    void fieldRoomStreetAndWood() {
        assertEquals(Surroundings.Kind.OPEN, Surroundings.classify(0, 0, 0, 0, 40).kind());
        assertEquals(0, Surroundings.classify(0, 0, 0, 0, 40).enclosed());
        assertEquals(1, Surroundings.classify(1, 1, 0, 1, 5).enclosed());
        assertEquals(Surroundings.Kind.URBAN, Surroundings.classify(0.7F, 0.8F, 0, 0, 12).kind());
        assertEquals(0, Surroundings.classify(0.7F, 0.8F, 0, 0, 12).enclosed(), "street: no roof");
        assertEquals(0, Surroundings.classify(0, 0, 0, 1, 5).enclosed(), "canopy roof: no walls");
        assertEquals(Surroundings.Kind.FOREST, Surroundings.classify(0.1F, 0, 0.6F, 0, 12).kind());
    }
}
