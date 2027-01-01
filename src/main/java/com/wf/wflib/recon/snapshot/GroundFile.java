package com.wf.wflib.recon.snapshot;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/** The sampled tiles of one dimension on disk. */
final class GroundFile {

    private static final int VERSION = 1;

    /** @param pos tile x and z, packed like a chunk's */
    record Entry(long pos, short[] planes) {
    }

    private GroundFile() {
    }

    static List<Entry> read(Path file) throws IOException {
        List<Entry> tiles = new ArrayList<>();
        if (!Files.exists(file)) {
            return tiles;
        }
        try (DataInputStream in = new DataInputStream(new InflaterInputStream(new BufferedInputStream(Files.newInputStream(file))))) {
            int version = in.readInt();
            if (version != VERSION) {
                throw new IOException("version " + version + ", expected " + VERSION);
            }
            byte[] bytes = new byte[GroundTile.LENGTH * Short.BYTES];
            for (int left = in.readInt(); left > 0; left--) {
                long pos = in.readLong();
                in.readFully(bytes);
                short[] planes = new short[GroundTile.LENGTH];
                ByteBuffer.wrap(bytes).asShortBuffer().get(planes);
                tiles.add(new Entry(pos, planes));
            }
        }
        return tiles;
    }

    /** Replaces the file as a whole. */
    static void write(Path file, List<Entry> tiles) throws IOException {
        Files.createDirectories(file.getParent());
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        Deflater fast = new Deflater(Deflater.BEST_SPEED);
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(
                new DeflaterOutputStream(Files.newOutputStream(tmp), fast, 1 << 16)))) {
            out.writeInt(VERSION);
            out.writeInt(tiles.size());
            ByteBuffer bytes = ByteBuffer.allocate(GroundTile.LENGTH * Short.BYTES);
            for (Entry tile : tiles) {
                out.writeLong(tile.pos);
                bytes.asShortBuffer().put(tile.planes);
                out.write(bytes.array());
            }
        } finally {
            fast.end();
        }
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }
}
