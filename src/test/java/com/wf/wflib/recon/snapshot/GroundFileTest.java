package com.wf.wflib.recon.snapshot;

import com.wf.wflib.recon.api.ReconTerrain;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GroundFileTest {

    @Test
    void tilesComeBackAsWritten(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("sub").resolve("ground.bin");
        assertTrue(GroundFile.read(file).isEmpty());
        GroundTile tile = new GroundTile();
        tile.set(7, (short) -60, (short) -64, (short) -62, ReconTerrain.MAT_SAND, (byte) 0xF3);
        GroundFile.write(file, List.of(new GroundFile.Entry(-5L, tile.planes())));
        GroundFile.write(file, List.of(new GroundFile.Entry(-5L, tile.planes()), new GroundFile.Entry(9L, tile.planes())));
        List<GroundFile.Entry> back = GroundFile.read(file);
        assertEquals(List.of(-5L, 9L), back.stream().map(GroundFile.Entry::pos).toList());
        assertArrayEquals(tile.planes(), back.get(1).planes());
    }

    @Test
    void aCutOffFileIsRefused(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("ground.bin");
        GroundTile tile = new GroundTile();
        tile.set(0, (short) 1, (short) 1, (short) 1, ReconTerrain.MAT_ROCK, (byte) 1);
        GroundFile.write(file, List.of(new GroundFile.Entry(1L, tile.planes())));
        byte[] whole = Files.readAllBytes(file);
        Files.write(file, java.util.Arrays.copyOf(whole, whole.length / 2));
        assertThrows(IOException.class, () -> GroundFile.read(file));
    }

    @Test
    void newerSamplesSurviveARestore() {
        GroundTile old = new GroundTile();
        old.set(1, (short) 10, (short) 9, (short) 9, ReconTerrain.MAT_WATER, (byte) 2);
        old.set(2, (short) 20, (short) 19, (short) 18, ReconTerrain.MAT_SAND, (byte) 2);
        GroundTile tile = new GroundTile();
        tile.set(1, (short) 50, (short) 50, (short) 50, ReconTerrain.MAT_ROCK, (byte) 3);
        tile.setSolid(4, (short) 40);
        tile.setSolid(1, (short) 41);
        tile.restore(old.planes());
        assertEquals(50, tile.height(1));
        assertEquals(ReconTerrain.MAT_ROCK, tile.material(1));
        assertEquals(20, tile.height(2));
        assertEquals(19, tile.seabed(2));
        assertEquals(ReconTerrain.UNKNOWN, tile.height(3));
        assertEquals(50, tile.solid(1));
        assertEquals(18, tile.solid(2));
        assertEquals(ReconTerrain.UNKNOWN, tile.solid(3));
        assertEquals(40, tile.solid(4));
    }
}
