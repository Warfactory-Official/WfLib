package com.wf.wflib.world.reveal;

import com.wf.wflib.world.preview.PreviewRoads;
import com.wf.wflib.world.reveal.client.RevealPainter;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Random;
import com.wf.wflib.platform.ids.Ids;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MapSnapshotTest {

    static final int SEA = 63;

    static MapSnapshot sample(int w, int d, long seed) {
        Random r = new Random(seed);
        short[] h = new short[w * d];
        short[] b = new short[w * d];
        for (int k = 0; k < h.length; k++) {
            h[k] = (short) (r.nextInt(400) - 64);
            b[k] = (short) r.nextInt(3);
        }
        return new MapSnapshot(-1024, 2048, 8, w, d, SEA,
                List.of(Ids.withDefaultNamespace("plains"), Ids.withDefaultNamespace("ocean"),
                        Ids.of("mod", "x")),
                List.of(new PreviewRoads.Line(new int[] {-1000, -900}, new int[] {2100, 2100}, false)), h, b);
    }

    static MapSnapshot roundTrip(MapSnapshot s) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        s.write(out);
        return MapSnapshot.read(new ByteArrayInputStream(out.toByteArray()));
    }

    @Test
    void roundTripIsExact() throws IOException {
        MapSnapshot s = sample(256, 128, 1);
        MapSnapshot t = roundTrip(s);
        assertEquals(s.originX, t.originX);
        assertEquals(s.originZ, t.originZ);
        assertEquals(s.spacing, t.spacing);
        assertEquals(s.width, t.width);
        assertEquals(s.depth, t.depth);
        assertEquals(s.seaLevel, t.seaLevel);
        assertEquals(s.palette, t.palette);
        for (int j = 0; j < s.depth; j++) {
            for (int i = 0; i < s.width; i++) {
                assertEquals(s.height.get(i, j), t.height.get(i, j));
                assertEquals(s.biome.get(i, j), t.biome.get(i, j));
            }
        }
        assertEquals(1, t.roads.size());
        assertArrayEquals(s.roads.getFirst().x(), t.roads.getFirst().x());
        assertArrayEquals(s.roads.getFirst().z(), t.roads.getFirst().z());
    }

    @Test
    void readRejectsForeignBytes() {
        assertThrowsIo(new byte[] {1, 2, 3, 4, 5, 6, 7, 8});
    }

    private static void assertThrowsIo(byte[] bytes) {
        try {
            MapSnapshot.read(new ByteArrayInputStream(bytes));
        } catch (IOException e) {
            return;
        }
        throw new AssertionError("no IOException");
    }

    static RevealPainter painter(MapSnapshot s) {
        return new RevealPainter(0, s, new int[] {0x00FF00, 0x00FF00, 0x00FF00}, new int[] {0x0000FF, 0x0000FF,
                0x0000FF}, new int[] {0x111111, 0x222222, 0x333333});
    }

    static MapSnapshot flat(int y) {
        int w = 16;
        short[] h = new short[w * w];
        java.util.Arrays.fill(h, (short) y);
        return new MapSnapshot(0, 0, 8, w, w, SEA, List.of(Ids.withDefaultNamespace("plains")),
                List.of(), h, new short[w * w]);
    }

    @Test
    void fillKeepsExploredPixels() {
        RevealPainter p = painter(flat(80));
        int[] px = new int[16 * 16];
        px[5] = 0xFF123456;
        assertTrue(p.fill(0, 0, 16, 1, RevealPainter.Kind.DAY, px));
        assertEquals(0xFF123456, px[5]);
        assertEquals(0xFF, px[6] >>> 24);
    }

    @Test
    void waterBelowSeaLevelLandAbove() {
        int[] land = new int[4];
        int[] sea = new int[4];
        painter(flat(80)).fill(0, 0, 2, 1, RevealPainter.Kind.DAY, land);
        painter(flat(20)).fill(0, 0, 2, 1, RevealPainter.Kind.DAY, sea);
        assertEquals(0, (land[0] >> 16) & 0xFF, "land green, no blue");
        assertTrue(((sea[0] >> 16) & 0xFF) > 0, "sea has blue");
        assertNotEquals(land[0], sea[0]);
    }

    @Test
    void outsideSampledAreaUntouched() {
        RevealPainter p = painter(flat(80));
        assertFalse(p.covers(10_000, 10_000, 512));
        int[] px = new int[4];
        assertFalse(p.fill(10_000, 10_000, 2, 1, RevealPainter.Kind.DAY, px));
        assertEquals(0, px[0]);
    }

    @Test
    void roadsDrawnOnlyOnFilledPixels() {
        int w = 16;
        short[] h = new short[w * w];
        java.util.Arrays.fill(h, (short) 80);
        MapSnapshot s = new MapSnapshot(0, 0, 8, w, w, SEA, List.of(Ids.withDefaultNamespace("plains")),
                List.of(new PreviewRoads.Line(new int[] {0, 31}, new int[] {4, 4}, false)), h, new short[w * w]);
        int[] px = new int[32 * 32];
        px[4 * 32 + 10] = 0xFF000001;
        painter(s).fill(0, 0, 32, 1, RevealPainter.Kind.DAY, px);
        assertEquals(0xFF000001, px[4 * 32 + 10]);
        assertNotEquals(px[20 * 32 + 20], px[4 * 32 + 20], "road differs from terrain");
    }

    @Test
    void roughKeepsEveryEighthSample() {
        MapSnapshot s = sample(256, 128, 3);
        MapSnapshot r = s.toRough().orElseThrow();
        assertEquals(32, r.width);
        assertEquals(16, r.depth);
        assertEquals(s.originX, r.originX);
        assertTrue(r.rough());
        assertTrue(r.toRough().isEmpty());
        for (int j = 0; j < r.depth; j++) {
            for (int i = 0; i < r.width; i++) {
                assertEquals(s.height.get(i * 8, j * 8), r.height.get(i, j));
                assertEquals(s.biome.get(i * 8, j * 8), r.biome.get(i, j));
            }
        }
    }

    /** Saved image = explored pixels + rough fill; the fine picture replaces the fill only. */
    @Test
    void fineReplacesSavedRoughFill() {
        MapSnapshot fine = sample(256, 128, 4);
        int[] saved = new int[256 * 256];
        saved[77] = 0xFF123456;
        painter(fine.toRough().orElseThrow()).fill(-1024, 2048, 256, 1, RevealPainter.Kind.DAY, saved);
        RevealPainter p = painter(fine);
        p.dropRough(-1024, 2048, 256, 1, RevealPainter.Kind.DAY, saved);
        p.fill(-1024, 2048, 256, 1, RevealPainter.Kind.DAY, saved);
        int[] want = new int[256 * 256];
        want[77] = 0xFF123456;
        p.fill(-1024, 2048, 256, 1, RevealPainter.Kind.DAY, want);
        assertArrayEquals(want, saved);
    }
}
