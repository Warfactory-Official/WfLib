package com.wf.wflib.build.plan;

import com.wf.wflib.build.api.BlueprintLimits;
import com.wf.wflib.build.api.BlueprintFormat.BlueprintException;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.zip.Deflater;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlueprintCodeTest {

    private static final BlueprintLimits LIMITS = new BlueprintLimits(64, 64 * 64 * 64, 1024, 32_000);

    private static final List<String> STATES = List.of("minecraft:stone", "minecraft:oak_stairs[facing=east,half=top]");

    private static BlueprintCode.Raw house() {
        int[] cells = new int[7 * 5 * 9];
        Random random = new Random(4);
        for (int i = 0; i < cells.length; i++) {
            cells[i] = random.nextInt(4) == 0 ? random.nextInt(3) : 1;
        }
        return new BlueprintCode.Raw("House", 7, 5, 9, STATES, cells);
    }

    private static byte[] pack(byte[] raw) {
        Deflater deflater = new Deflater();
        deflater.setInput(raw);
        deflater.finish();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(1);
        byte[] block = new byte[4096];
        while (!deflater.finished()) {
            out.write(block, 0, deflater.deflate(block));
        }
        deflater.end();
        return out.toByteArray();
    }

    private static void refused(int... raw) {
        byte[] bytes = new byte[raw.length];
        for (int i = 0; i < raw.length; i++) {
            bytes[i] = (byte) raw[i];
        }
        assertThrows(BlueprintException.class, () -> BlueprintCode.decode(pack(bytes), LIMITS), Arrays.toString(raw));
    }

    @Test
    void roundTripThroughWrappedText() throws BlueprintException {
        BlueprintCode.Raw raw = house();
        String text = BlueprintCode.toText(BlueprintCode.encode(raw, LIMITS));
        BlueprintCode.Raw back = BlueprintCode.decode(BlueprintCode.fromText("  " + text.replaceAll("(.{40})", "$1\r\n") + "\n", LIMITS), LIMITS);
        assertEquals("House", back.name());
        assertEquals(STATES, back.states());
        assertEquals(List.of(7, 5, 9), List.of(back.x(), back.y(), back.z()));
        assertArrayEquals(raw.cells(), back.cells());
    }

    /** name "", size 1 1 1, one state "a", one run. */
    @Test
    void countsOutsideTheirRange() throws BlueprintException {
        assertEquals(1, BlueprintCode.decode(pack(new byte[]{0, 1, 1, 1, 1, 1, 'a', 1, 1}), LIMITS).cells()[0]);
        refused();
        refused(0);
        refused(0, 0, 1, 1, 0, 1, 0);
        refused(0, 65, 1, 1, 0, 65, 0);
        refused(0, 0xFF, 0xFF, 0xFF, 0xFF, 0x0F, 1, 1, 0, 1, 0);
        refused(0, 0xFF, 0xFF, 0xFF, 0xFF, 0x7F, 1, 1, 0, 1, 0);
        refused(0, 0x81, 0x80, 0x80, 0x80, 0x80, 0, 1, 1, 0, 1, 0);
        refused(0, 1, 1, 1, 0xFF, 0xFF, 0xFF, 0xFF, 0x07);
        refused(0, 1, 1, 1, 1, 100, 'a', 1, 1);
        refused(0, 1, 1, 1, 1, 1, '{', 1, 1);
        refused(1, 0xFF, 1, 1, 1, 0, 1, 0);
        refused(0, 1, 1, 1, 1, 1, 'a', 0, 1);
        refused(0, 1, 1, 1, 1, 1, 'a', 2, 1);
        refused(0, 1, 1, 1, 1, 1, 'a', 1, 2);
        refused(0, 2, 1, 1, 1, 1, 'a', 1, 1);
        refused(0, 1, 1, 1, 1, 1, 'a', 1, 1, 0);
    }

    private static BlueprintCode.Raw wired() {
        BlueprintCode.Raw house = house();
        Int2ObjectMap<String> settings = new Int2ObjectOpenHashMap<>();
        for (int at = 0; at < house.cells().length; at += 3) {
            if (house.cells()[at] != 0) {
                settings.put(at, at % 2 == 0 ? "{open:5}" : "{covers:{up:{item:\"a:b\"}}}");
            }
        }
        return new BlueprintCode.Raw("House", 7, 5, 9, STATES, house.cells(), settings);
    }

    @Test
    void settingsComeBack() throws BlueprintException {
        byte[] code = BlueprintCode.encode(wired(), LIMITS);
        assertEquals(wired().settings(), BlueprintCode.decode(code, LIMITS).settings());
        for (int size = 0; size < code.length; size++) {
            byte[] cut = Arrays.copyOf(code, size);
            assertThrows(BlueprintException.class, () -> BlueprintCode.decode(cut, LIMITS));
        }
    }

    /** Two blocks and air, then one text "a". */
    @Test
    void settingsOutsideTheirRange() throws BlueprintException {
        assertEquals("a", BlueprintCode.decode(pack(new byte[]{0, 3, 1, 1, 1, 1, 'a', 2, 1, 1, 0, 1, 1, 'a', 1, 2, 0}), LIMITS)
                .settings().get(1));
        refused(0, 3, 1, 1, 1, 1, 'a', 2, 1, 1, 0, 1, 1, 'a', 0);
        refused(0, 3, 1, 1, 1, 1, 'a', 2, 1, 1, 0, 1, 1, 'a', 1, 0, 0);
        refused(0, 3, 1, 1, 1, 1, 'a', 2, 1, 1, 0, 1, 1, 'a', 1, 3, 0);
        refused(0, 3, 1, 1, 1, 1, 'a', 2, 1, 1, 0, 1, 1, 'a', 1, 4, 0);
        refused(0, 3, 1, 1, 1, 1, 'a', 2, 1, 1, 0, 1, 1, 'a', 1, 2, 1);
        refused(0, 3, 1, 1, 1, 1, 'a', 2, 1, 1, 0, 1, 1, 'a', 2, 2, 0);
        refused(0, 3, 1, 1, 1, 1, 'a', 2, 1, 1, 0, 1, 1, 'a', 1, 2, 0, 0);
        refused(0, 3, 1, 1, 1, 1, 'a', 2, 1, 1, 0, 1, 1, 9, 1, 2, 0);
        refused(0, 3, 1, 1, 1, 1, 'a', 2, 1, 1, 0, 1, 0xFF, 0x7F, 'a', 1, 2, 0);
        refused(0, 3, 1, 1, 1, 1, 'a', 2, 1, 1, 0, 1, 1, 'a', 0xFF, 0xFF, 0xFF, 0xFF, 0x07, 2, 0);
    }

    @Test
    void spaceIsLimitedApartFromTheSides() {
        BlueprintLimits flat = new BlueprintLimits(64, 1000, 8, 32_000);
        assertTrue(flat.fits(64, 1, 15));
        assertFalse(flat.fits(11, 10, 10));
        BlueprintLimits all = BlueprintLimits.CEILING;
        assertFalse(all.fits(all.side(), all.side(), all.side()));
        assertThrows(BlueprintException.class, () -> BlueprintCode.decode(pack(new byte[]{0, 11, 10, 10, 0, (byte) 0xCC, 8, 0}), flat));
    }

    @Test
    void aCityFitsTheDefaults() throws BlueprintException {
        BlueprintLimits limits = BlueprintConfig.limits();
        int[] cells = new int[320 * 128 * 320];
        Random random = new Random(5);
        for (int at = 0; at < cells.length; ) {
            int end = Math.min(cells.length, at + 1 + random.nextInt(60));
            Arrays.fill(cells, at, end, random.nextInt(3));
            at = end;
        }
        BlueprintCode.Raw raw = new BlueprintCode.Raw("City", 320, 128, 320, STATES, cells);
        byte[] code = BlueprintCode.encode(raw, limits);
        assertArrayEquals(cells, BlueprintCode.decode(BlueprintCode.fromText(BlueprintCode.toText(code), limits), limits).cells());
        assertThrows(BlueprintException.class, () -> BlueprintCode.decode(code, LIMITS));
    }

    @Test
    void bombStopsAtTheLimit() {
        byte[] bomb = pack(new byte[20_000_000]);
        assertTrue(bomb.length < LIMITS.bytes());
        assertThrows(BlueprintException.class, () -> BlueprintCode.decode(bomb, LIMITS));
    }

    @Test
    void anyTruncationOrChangedByteIsRefused() throws BlueprintException {
        byte[] good = BlueprintCode.encode(house(), LIMITS);
        for (int size = 0; size < good.length; size++) {
            byte[] cut = Arrays.copyOf(good, size);
            assertThrows(BlueprintException.class, () -> BlueprintCode.decode(cut, LIMITS));
        }
        byte[] longer = Arrays.copyOf(good, good.length + 1);
        assertThrows(BlueprintException.class, () -> BlueprintCode.decode(longer, LIMITS));
        for (int at = 3; at < good.length; at++) {
            byte[] bad = good.clone();
            bad[at] ^= 0x10;
            try {
                assertArrayEquals(house().cells(), BlueprintCode.decode(bad, LIMITS).cells());
            } catch (BlueprintException expected) {
                // refused
            }
        }
    }

    /** Past the checksum: noise inside a valid envelope. */
    @Test
    void noiseNeverEscapesAsAnythingElse() {
        Random random = new Random(11);
        byte[] start = {4, 'n', 'a', 'm', 'e', 3, 2, 2, 1, 1, 'a', 4, 1, 4, 0, 4, 1};
        byte[] set = {0, 3, 1, 1, 1, 1, 'a', 2, 1, 1, 0, 1, 1, 'a', 1, 2, 0};
        for (int i = 0; i < 200_000; i++) {
            byte[] raw = i % 2 == 0 ? (i % 4 == 0 ? start : set).clone() : new byte[random.nextInt(40)];
            if (i % 2 == 0) {
                for (int k = random.nextInt(4); k >= 0; k--) {
                    raw[random.nextInt(raw.length)] = (byte) random.nextInt(256);
                }
            } else {
                random.nextBytes(raw);
            }
            byte[] bytes = i % 5 == 0 ? raw : pack(raw);
            try {
                BlueprintCode.Raw out = BlueprintCode.decode(bytes, LIMITS);
                assertEquals(out.x() * out.y() * out.z(), out.cells().length);
                assertTrue(Arrays.stream(out.cells()).allMatch(c -> c >= 0 && c <= out.states().size()));
            } catch (BlueprintException expected) {
                // refused
            }
        }
    }

    @Test
    void textThatIsNoCode() {
        for (String text : List.of("", "WFB-", "hello", "WFB-!!!!", "WFB-\u00e9\u00e9", "WFB-A", "x".repeat(200_000),
                "WFB-" + "A".repeat(LIMITS.text()))) {
            assertThrows(BlueprintException.class, () -> BlueprintCode.decode(BlueprintCode.fromText(text, LIMITS), LIMITS));
        }
    }

    @Test
    void namesAreHarmless() throws BlueprintException {
        assertEquals("cFort 1", BlueprintCode.cleanName(" \u00a7cFort\u202e\n 1\u0000 "));
        assertEquals(BlueprintCode.MAX_NAME, BlueprintCode.cleanName("x".repeat(500)).length());
        byte[] name = "\u00a7k\u202eevil".getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        raw.write(name.length);
        raw.writeBytes(name);
        raw.writeBytes(new byte[]{1, 1, 1, 0, 1, 0});
        assertEquals("kevil", BlueprintCode.decode(pack(raw.toByteArray()), LIMITS).name());
    }
}
