package com.wf.wflib.core.api;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HardwareTest {

    private static final long MS = 1_000_000L;

    @TempDir
    Path config;

    private Hardware machine(int threads, long heapMb) {
        return new Hardware(new Hardware.Specs(threads, 16_000, heapMb), config);
    }

    @Test
    void tiersFollowSize() {
        assertEquals(Hardware.Tier.LOW, machine(4, 2048).cpu());
        assertEquals(Hardware.Tier.MID, machine(8, 4096).heap());
        assertEquals(Hardware.Tier.HIGH, machine(24, 8192).heap());
    }

    @Test
    void workersLeaveRoomForTheGame() {
        assertEquals(1, machine(2, 4096).workers("a", 1.0, 6));
        assertEquals(2, machine(4, 4096).workers("b", 1.0, 6));
        assertEquals(6, machine(24, 4096).workers("c", 1.0, 6));
    }

    @Test
    void untouchedLineIsCommentedAndPlayerLineWins() throws IOException {
        Path file = config.resolve("wf-hardware.properties");
        assertEquals(6, machine(24, 4096).workers("pool", 1.0, 6));
        assertTrue(Files.readString(file).contains("#pool=6\n"));
        assertEquals(2, machine(4, 4096).workers("pool", 1.0, 6));
        assertFalse(Files.readString(file).contains("#pool=6"));
        Files.writeString(file, Files.readString(file).replace("#pool=2", "pool=3"));
        assertEquals(3, machine(24, 4096).workers("pool", 1.0, 6));
    }

    @Test
    void speedSurvivesRestartAndDropsOnOtherMachine() {
        Hardware first = machine(8, 4096);
        first.record("load", 500, 900 * MS);
        first.record("load", 999, 999 * MS);
        assertTrue(first.speed("load").isEmpty());
        first.record("load", 1, MS);
        assertEquals(1000.0, first.speed("load").orElseThrow(), 1e-6);
        assertEquals(1000.0, machine(8, 8192).speed("load").orElseThrow(), 1e-6);
        assertTrue(machine(12, 4096).speed("load").isEmpty());
    }

    @Test
    void paceBacksOffRecoversAndSkipsPauses() {
        Hardware.Pace pace = new Hardware.Pace();
        long[] now = {5_000 * MS};
        pace.frame(now[0], 25 * MS);
        assertEquals(8, run(pace, now, 120, 10));
        assertEquals(6, run(pace, now, 120, 40));
        assertEquals(2, run(pace, now, 1200, 40));
        pace.frame(now[0] += 5_000 * MS, 25 * MS);
        assertEquals(8, run(pace, now, 120 * 8, 10));
    }

    private static int run(Hardware.Pace pace, long[] now, int frames, long ms) {
        for (int i = 0; i < frames; i++) {
            pace.frame(now[0] += ms * MS, 25 * MS);
        }
        return pace.limit(8);
    }
}
