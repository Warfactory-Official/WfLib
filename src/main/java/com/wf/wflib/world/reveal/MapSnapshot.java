package com.wf.wflib.world.reveal;

import com.wf.wflib.world.api.PlanetShape;
import com.wf.wflib.world.density.Distance;
import com.wf.wflib.world.preview.PreviewEngine;
import com.wf.wflib.world.preview.PreviewRoads;
import com.wf.wflib.world.preview.PreviewTile;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.DensityFunction;

import org.jetbrains.annotations.Nullable;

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
import java.util.stream.IntStream;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;
import com.wf.wflib.platform.ids.Ids;

/**
 * Terrain of the land zone sampled every {@link #spacing} blocks: sample (i, j) = block
 * {@code (originX + i*spacing, originZ + j*spacing)}. Height = top solid y ({@link PreviewTile}). Smooth ground between
 * {@link #ROUGH_SPACING} samples is filled in, not sampled ({@link SurfaceGrid}).
 */
public final class MapSnapshot {

    public static final int SPACING = 8;
    /** First picture while the {@link #SPACING} one is built: 1/64 of the work. Multiple of {@link #SPACING}. */
    public static final int ROUGH_SPACING = 64;
    /** Samples a snapshot may have; more ground (a planet's six faces) => coarser. The flat 40,000 zone at 8 blocks has 26M. */
    private static final long MOST = 45_000_000L;
    /** Biome of samples that are no ground: between a planet's faces. Not painted. */
    public static final ResourceLocation VOID = Ids.withDefaultNamespace("the_void");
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
    public final PackedGrid height;
    public final PackedGrid biome;

    public MapSnapshot(int originX, int originZ, int spacing, int width, int depth, int seaLevel,
            List<ResourceLocation> palette, List<PreviewRoads.Line> roads, short[] height, short[] biome) {
        this(originX, originZ, spacing, width, depth, seaLevel, palette, roads,
                PackedGrid.of(height, width, depth, false), PackedGrid.of(biome, width, depth, true));
    }

    private MapSnapshot(int originX, int originZ, int spacing, int width, int depth, int seaLevel,
            List<ResourceLocation> palette, List<PreviewRoads.Line> roads, PackedGrid height, PackedGrid biome) {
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

    /** Land zone: centre + half-widths in blocks. On a planet the rectangle of all six faces. */
    public record Zone(double x, double z, double halfX, double halfZ) {

        public Zone(double x, double z, double half) {
            this(x, z, half, half);
        }
    }

    public static Optional<Zone> zone(RegistryAccess registries, @Nullable PlanetShape planet) {
        if (planet == null) {
            return zone(registries);
        }
        int[] b = planet.bounds();
        return Optional.of(new Zone((b[0] + b[2]) / 2.0, (b[1] + b[3]) / 2.0, (b[2] - b[0]) / 2.0, (b[3] - b[1]) / 2.0));
    }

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

    /** {@link #SPACING}, or the finest power of two at which {@code zone} has no more than {@link #MOST} samples. */
    public static int spacing(Zone zone) {
        int s = SPACING;
        while (4.0 * zone.halfX() * zone.halfZ() / s / s > MOST) {
            s *= 2;
        }
        return s;
    }

    /** Both pictures of one world: {@link #rough} first, whose samples {@link #fine} goes on from. */
    public static final class Builder {

        private final PreviewEngine engine;
        private final List<PreviewRoads.Line> roads;
        @Nullable
        private final PlanetShape planet;
        private final int x0;
        private final int z0;
        private final int spacing;
        private final int step;
        private final SurfaceGrid grid;

        /** {@code cancelled} polled per row. */
        public Builder(PreviewEngine engine, Zone zone, List<PreviewRoads.Line> roads, ForkJoinPool pool,
                BooleanSupplier cancelled, @Nullable PlanetShape planet) {
            this.engine = engine;
            this.roads = roads;
            this.planet = planet;
            this.spacing = spacing(engine, spacing(zone));
            this.step = Math.max(1, ROUGH_SPACING / spacing);
            int unit = PreviewTile.SIZE * spacing(engine, SPACING);
            x0 = Math.floorDiv((int) Math.floor(zone.x() - zone.halfX()), unit) * unit;
            z0 = Math.floorDiv((int) Math.floor(zone.z() - zone.halfZ()), unit) * unit;
            int width = (Math.floorDiv((int) Math.ceil(zone.x() + zone.halfX()), unit) + 1) * unit - x0;
            int depth = (Math.floorDiv((int) Math.ceil(zone.z() + zone.halfZ()), unit) + 1) * unit - z0;
            // Water: top solid block under seaLevel - 1.
            grid = new SurfaceGrid(width / spacing, depth / spacing, engine.src.seaLevel() - 1, new SurfaceGrid.Ground() {
                @Override
                public boolean wanted(int i, int j) {
                    return planet == null || nearFace(planet, x0 + i * spacing, z0 + j * spacing);
                }

                @Override
                public int at(int i, int j) {
                    return engine.surface(x0 + i * spacing, z0 + j * spacing);
                }
            }, pool, cancelled);
        }

        /** Every {@link #ROUGH_SPACING} blocks == {@link #toRough} of the fine one. Null once cancelled. */
        @Nullable
        public MapSnapshot rough() {
            return grid.coarse(step) ? picture(step, false) : null;
        }

        /** After {@link #rough}. Null once cancelled. */
        @Nullable
        public MapSnapshot fine() {
            return grid.refine(step) ? picture(1, true) : null;
        }

        /** {@code last}: {@code every} 1, uses the grid up. Palette sorted, only what is there: the engine's order = parallel first-seen => same world, other bytes. */
        private MapSnapshot picture(int every, boolean last) {
            int w = (grid.width + every - 1) / every;
            int d = (grid.depth + every - 1) / every;
            // In place: a planet's cells are 150 MB.
            short[] height = last ? grid.height : new short[w * d];
            short[] biome = last ? grid.biome : new short[w * d];
            List<ResourceLocation> names = engine.palette();
            boolean[] seen = new boolean[names.size()];
            boolean gaps = false;
            for (int j = 0; j < d; j++) {
                for (int i = 0; i < w; i++) {
                    int from = j * every * grid.width + i * every;
                    int to = j * w + i;
                    height[to] = grid.height[from];
                    short b = grid.biome[from];
                    if (planet != null && !planet.onFace(x0 + i * every * spacing, z0 + j * every * spacing)) {
                        b = SurfaceGrid.NONE;
                    }
                    biome[to] = b;
                    if (b == SurfaceGrid.NONE) {
                        gaps = true;
                    } else {
                        seen[b] = true;
                    }
                }
            }
            List<ResourceLocation> sorted = new ArrayList<>(IntStream.range(0, seen.length).filter(k -> seen[k])
                    .mapToObj(names::get).sorted().toList());
            short[] remap = new short[seen.length];
            for (int k = 0; k < remap.length; k++) {
                remap[k] = (short) sorted.indexOf(names.get(k));
            }
            if (gaps) {
                sorted.add(VOID);
            }
            for (int k = 0; k < biome.length; k++) {
                biome[k] = biome[k] == SurfaceGrid.NONE ? (short) (sorted.size() - 1) : remap[biome[k]];
            }
            return new MapSnapshot(x0, z0, spacing * every, w, d, engine.src.seaLevel(), sorted, roads, height, biome);
        }
    }

    /** On a face or a rough sample off one: slopes at an edge read the ground past it. */
    private static boolean nearFace(PlanetShape planet, int x, int z) {
        if (planet.onFace(x, z)) {
            return true;
        }
        for (int dz = -ROUGH_SPACING; dz <= ROUGH_SPACING; dz += ROUGH_SPACING) {
            for (int dx = -ROUGH_SPACING; dx <= ROUGH_SPACING; dx += ROUGH_SPACING) {
                if (planet.onFace(x + dx, z + dz)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static int spacing(PreviewEngine engine, int wanted) {
        return engine.cellWidth << Math.max(0, Integer.numberOfTrailingZeros(Math.max(1, wanted / engine.cellWidth)));
    }

    public boolean rough() {
        return spacing >= ROUGH_SPACING;
    }

    /** The {@link #ROUGH_SPACING} snapshot of the same world, from this one's samples; empty when already that coarse. */
    public Optional<MapSnapshot> toRough() {
        int step = ROUGH_SPACING / spacing;
        if (step <= 1) {
            return Optional.empty();
        }
        int skipX = Math.floorMod(-originX, ROUGH_SPACING) / spacing;
        int skipZ = Math.floorMod(-originZ, ROUGH_SPACING) / spacing;
        int w = (width - skipX + step - 1) / step;
        int d = (depth - skipZ + step - 1) / step;
        short[] h = new short[w * d];
        short[] b = new short[w * d];
        for (int j = 0; j < d; j++) {
            for (int i = 0; i < w; i++) {
                h[j * w + i] = height.get(skipX + i * step, skipZ + j * step);
                b[j * w + i] = biome.get(skipX + i * step, skipZ + j * step);
            }
        }
        return Optional.of(new MapSnapshot(originX + skipX * spacing, originZ + skipZ * spacing, ROUGH_SPACING, w, d,
                seaLevel, palette, roads, h, b));
    }

    public void write(OutputStream raw) throws IOException {
        DataOutputStream head = new DataOutputStream(raw);
        head.writeInt(MAGIC);
        head.writeInt(VERSION);
        head.flush();
        // One thread. BEST_COMPRESSION: a minute more on 26M samples for a tenth off.
        Deflater deflater = new Deflater(6);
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
                    short h = height.get(i, j);
                    putShort(buf, i, (short) (h - prev));
                    prev = h;
                }
                out.write(buf);
            }
            for (int j = 0; j < depth; j++) {
                for (int i = 0; i < width; i++) {
                    putShort(buf, i, biome.get(i, j));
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
            PackedGrid.Writer height = new PackedGrid.Writer(width, depth, false);
            PackedGrid.Writer biome = new PackedGrid.Writer(width, depth, true);
            short[] row = new short[width];
            byte[] buf = new byte[width * 2];
            for (int j = 0; j < depth; j++) {
                in.readFully(buf);
                short prev = 0;
                for (int i = 0; i < width; i++) {
                    prev = (short) (prev + getShort(buf, i));
                    row[i] = prev;
                }
                height.row(row, 0);
            }
            for (int j = 0; j < depth; j++) {
                in.readFully(buf);
                for (int i = 0; i < width; i++) {
                    row[i] = getShort(buf, i);
                }
                biome.row(row, 0);
            }
            return new MapSnapshot(originX, originZ, spacing, width, depth, seaLevel, List.copyOf(palette),
                    List.copyOf(roads), height.finish(), biome.finish());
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
