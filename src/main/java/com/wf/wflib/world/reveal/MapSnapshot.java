package com.wf.wflib.world.reveal;

import com.wf.wflib.world.density.Distance;
import com.wf.wflib.world.preview.PreviewEngine;
import com.wf.wflib.world.preview.PreviewRoads;
import com.wf.wflib.world.preview.PreviewTile;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.DensityFunction;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ForkJoinPool;
import java.util.function.BooleanSupplier;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;
import com.wf.wflib.platform.ids.Ids;

/**
 * Terrain of the land zone sampled every {@link #spacing} blocks: sample (i, j) = block
 * {@code (originX + i*spacing, originZ + j*spacing)}. Height = top solid y ({@link PreviewTile}).
 */
public final class MapSnapshot {

    public static final int SPACING = 8;
    private static final int MAGIC = 0x57464D53;
    private static final int VERSION = 1;

    public final int originX;
    public final int originZ;
    public final int spacing;
    public final int width;
    public final int depth;
    public final int seaLevel;
    public final List<ResourceLocation> palette;
    public final List<PreviewRoads.Line> roads;
    public final short[] height;
    public final short[] biome;

    public MapSnapshot(int originX, int originZ, int spacing, int width, int depth, int seaLevel,
            List<ResourceLocation> palette, List<PreviewRoads.Line> roads, short[] height, short[] biome) {
        this.originX = originX;
        this.originZ = originZ;
        this.spacing = spacing;
        this.width = width;
        this.depth = depth;
        this.seaLevel = seaLevel;
        this.palette = palette;
        this.roads = roads;
        this.height = height;
        this.biome = biome;
    }

    /** Land zone: centre + half-width in blocks. */
    public record Zone(double x, double z, double half) {}

    /** The pack's {@code <ns>:zone_distance} density function (wfworld output); absent => not a wfworld world. */
    public static Optional<Zone> zone(RegistryAccess registries) {
        var functions = registries.registryOrThrow(Registries.DENSITY_FUNCTION);
        for (var entry : functions.entrySet()) {
            if (!entry.getKey().location().getPath().equals("zone_distance")) {
                continue;
            }
            List<Distance> found = new ArrayList<>();
            entry.getValue().mapAll(f -> {
                if (f instanceof Distance d) {
                    found.add(d);
                }
                return f;
            });
            if (found.size() == 1 && found.getFirst().scale() > 0) {
                Distance d = found.getFirst();
                return Optional.of(new Zone(d.x(), d.z(), 1.0 / d.scale()));
            }
        }
        return Optional.empty();
    }

    /**
     * Tiles at the level nearest {@link #SPACING}; {@code cancelled} polled per tile => null. Palette sorted: engine
     * palette order = parallel first-seen => same world, different bytes.
     */
    public static MapSnapshot build(PreviewEngine engine, Zone zone, List<PreviewRoads.Line> roads, ForkJoinPool pool,
            BooleanSupplier cancelled) {
        int level = Math.max(0, Integer.numberOfTrailingZeros(Math.max(1, SPACING / engine.cellWidth)));
        int spacing = engine.cellWidth << level;
        int tileBlocks = PreviewTile.SIZE * spacing;
        int tx0 = Math.floorDiv((int) Math.floor(zone.x() - zone.half()), tileBlocks);
        int tx1 = Math.floorDiv((int) Math.ceil(zone.x() + zone.half()), tileBlocks);
        int tz0 = Math.floorDiv((int) Math.floor(zone.z() - zone.half()), tileBlocks);
        int tz1 = Math.floorDiv((int) Math.ceil(zone.z() + zone.half()), tileBlocks);
        int width = (tx1 - tx0 + 1) * PreviewTile.SIZE;
        int depth = (tz1 - tz0 + 1) * PreviewTile.SIZE;
        short[] height = new short[width * depth];
        short[] biome = new short[width * depth];
        for (int tz = tz0; tz <= tz1; tz++) {
            for (int tx = tx0; tx <= tx1; tx++) {
                if (cancelled.getAsBoolean()) {
                    return null;
                }
                PreviewTile t = engine.tile(level, tx, tz, PreviewEngine.NO_FIELD, PreviewEngine.SURFACE, pool);
                int baseI = (tx - tx0) * PreviewTile.SIZE;
                int baseJ = (tz - tz0) * PreviewTile.SIZE;
                for (int j = 0; j < PreviewTile.SIZE; j++) {
                    int row = (baseJ + j) * width + baseI;
                    for (int i = 0; i < PreviewTile.SIZE; i++) {
                        height[row + i] = (short) t.heightAt(i, j);
                        biome[row + i] = t.biome[j * PreviewTile.SIZE + i];
                    }
                }
            }
        }
        List<ResourceLocation> palette = new ArrayList<>(engine.palette());
        List<ResourceLocation> sorted = palette.stream().sorted().toList();
        short[] remap = new short[palette.size()];
        for (int k = 0; k < remap.length; k++) {
            remap[k] = (short) sorted.indexOf(palette.get(k));
        }
        for (int k = 0; k < biome.length; k++) {
            biome[k] = remap[biome[k]];
        }
        return new MapSnapshot(tx0 * tileBlocks, tz0 * tileBlocks, spacing, width, depth, engine.src.seaLevel(),
                sorted, roads, height, biome);
    }

    public void write(OutputStream raw) throws IOException {
        DataOutputStream head = new DataOutputStream(raw);
        head.writeInt(MAGIC);
        head.writeInt(VERSION);
        head.flush();
        Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
        try {
            DeflaterOutputStream zip = new DeflaterOutputStream(raw, deflater, 1 << 16);
            DataOutputStream out = new DataOutputStream(zip);
            out.writeInt(originX);
            out.writeInt(originZ);
            out.writeInt(spacing);
            out.writeInt(width);
            out.writeInt(depth);
            out.writeInt(seaLevel);
            out.writeInt(palette.size());
            for (ResourceLocation id : palette) {
                out.writeUTF(id.toString());
            }
            out.writeInt(roads.size());
            for (PreviewRoads.Line line : roads) {
                out.writeBoolean(line.track());
                out.writeInt(line.x().length);
                for (int k = 0; k < line.x().length; k++) {
                    out.writeInt(line.x()[k]);
                    out.writeInt(line.z()[k]);
                }
            }
            byte[] buf = new byte[width * 2];
            for (int j = 0; j < depth; j++) {
                short prev = 0;
                for (int i = 0; i < width; i++) {
                    short h = height[j * width + i];
                    putShort(buf, i, (short) (h - prev));
                    prev = h;
                }
                out.write(buf);
            }
            for (int j = 0; j < depth; j++) {
                for (int i = 0; i < width; i++) {
                    putShort(buf, i, biome[j * width + i]);
                }
                out.write(buf);
            }
            out.flush();
            zip.finish();
        } finally {
            deflater.end();
        }
    }

    public static MapSnapshot read(InputStream raw) throws IOException {
        DataInputStream head = new DataInputStream(raw);
        if (head.readInt() != MAGIC || head.readInt() != VERSION) {
            throw new IOException("not a map snapshot v" + VERSION);
        }
        Inflater inflater = new Inflater();
        try {
            DataInputStream in = new DataInputStream(new InflaterInputStream(raw, inflater, 1 << 16));
            int originX = in.readInt();
            int originZ = in.readInt();
            int spacing = in.readInt();
            int width = in.readInt();
            int depth = in.readInt();
            int seaLevel = in.readInt();
            int n = in.readInt();
            List<ResourceLocation> palette = new ArrayList<>(n);
            for (int k = 0; k < n; k++) {
                palette.add(Ids.parse(in.readUTF()));
            }
            int roadCount = in.readInt();
            List<PreviewRoads.Line> roads = new ArrayList<>(roadCount);
            for (int r = 0; r < roadCount; r++) {
                boolean track = in.readBoolean();
                int points = in.readInt();
                int[] x = new int[points];
                int[] z = new int[points];
                for (int k = 0; k < points; k++) {
                    x[k] = in.readInt();
                    z[k] = in.readInt();
                }
                roads.add(new PreviewRoads.Line(x, z, track));
            }
            short[] height = new short[width * depth];
            short[] biome = new short[width * depth];
            byte[] buf = new byte[width * 2];
            for (int j = 0; j < depth; j++) {
                in.readFully(buf);
                short prev = 0;
                for (int i = 0; i < width; i++) {
                    prev = (short) (prev + getShort(buf, i));
                    height[j * width + i] = prev;
                }
            }
            for (int j = 0; j < depth; j++) {
                in.readFully(buf);
                for (int i = 0; i < width; i++) {
                    biome[j * width + i] = getShort(buf, i);
                }
            }
            return new MapSnapshot(originX, originZ, spacing, width, depth, seaLevel, List.copyOf(palette),
                    List.copyOf(roads), height, biome);
        } finally {
            inflater.end();
        }
    }

    private static void putShort(byte[] b, int i, short v) {
        b[i * 2] = (byte) (v >> 8);
        b[i * 2 + 1] = (byte) v;
    }

    private static short getShort(byte[] b, int i) {
        return (short) ((b[i * 2] << 8) | (b[i * 2 + 1] & 0xFF));
    }
}
