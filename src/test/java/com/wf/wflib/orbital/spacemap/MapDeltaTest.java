package com.wf.wflib.orbital.spacemap;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MapDeltaTest {
    private static final MapEntry.Key OWN = new MapEntry.Key(MapEntry.Kind.OWN, 7);
    private static final MapEntry.Key OTHER = new MapEntry.Key(MapEntry.Kind.OTHER, 0xABCDEF);

    private static MapEntry own(int fuel) {
        return new MapEntry(new MapEntry.Info("KH-1", "imagery", false),
                new MapEntry.Orbit(false, 0, 0, 100, 1500, 1, 2, 0.5, 0.5, 2400, 1200, 0),
                new MapEntry.State(true, 1, false, true, fuel, 1200, 90, 100, 100, true, false, List.of("camera"),
                        -1, 3),
                List.of(new MapEntry.Verb("park", 2, false, true, "park <x> <z>")));
    }

    private static MapEntry other() {
        return new MapEntry(new MapEntry.Info("", "laser", false), MapEntry.Orbit.fixed(3, 4), null, List.of());
    }

    private static MapDelta overTheWire(MapDelta delta) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        delta.write(buf);
        MapDelta read = MapDelta.read(buf);
        assertEquals(0, buf.readableBytes());
        return read;
    }

    @Test
    void aViewerRebuildsEverySnapshotFromTheDeltas() {
        Map<MapEntry.Key, MapEntry> viewer = new HashMap<>();
        Map<MapEntry.Key, MapEntry> first = Map.of(OWN, own(80), OTHER, other());
        MapDelta full = overTheWire(MapDelta.between(Map.of(), first));
        full.applyTo(viewer);
        assertEquals(first, viewer);

        Map<MapEntry.Key, MapEntry> second = Map.of(OWN, own(79));
        MapDelta delta = overTheWire(MapDelta.between(first, second));
        delta.applyTo(viewer);
        assertEquals(second, viewer);
        assertEquals(List.of(OTHER), delta.removed());
    }

    @Test
    void onlyTheChangedGroupIsSent() {
        MapDelta delta = MapDelta.between(Map.of(OWN, own(80)), Map.of(OWN, own(79)));
        MapDelta.Upsert upsert = delta.upserts().getFirst();
        assertNotNull(upsert.state());
        assertNull(upsert.info());
        assertNull(upsert.orbit());
        assertNull(upsert.verbs());
    }

    @Test
    void nothingChangedIsEmpty() {
        assertTrue(MapDelta.between(Map.of(OWN, own(80), OTHER, other()), Map.of(OWN, own(80), OTHER, other()))
                .isEmpty());
    }
}
