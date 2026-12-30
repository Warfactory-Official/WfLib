package com.wf.wflib.world.reveal.client;

import org.jetbrains.annotations.Nullable;
import com.wf.wflib.world.preview.PreviewRoads;
import com.wf.wflib.world.reveal.MapSnapshot;

/**
 * Snapshot -> map pixels (ABGR, {@code NativeImage} order). Height bilinear, biome nearest sample.
 * Per palette entry: {@code surface} (land, day), {@code water}, {@code biome} (biome map), all 0xRRGGBB.
 */
public final class RevealPainter {

    public enum Kind { DAY, NIGHT, BIOME }

    static final int DEEP = 0x0A1530;
    static final int ROAD = 0x8C8C8C;
    static final int TRACK = 0x6E5A46;
    static final int ROAD_HALF_WIDTH = 1;

    public final long hash;
    private final MapSnapshot s;
    private final int[] surface;
    private final int[] water;
    private final int[] biome;
    /** Palette index of what is no ground, -1 none. */
    private final int nowhere;
    /** What clients painted before this snapshot arrived; null while this is that picture. */
    @Nullable
    private final RevealPainter rough;

    public RevealPainter(long hash, MapSnapshot s, int[] surface, int[] water, int[] biome) {
        this.hash = hash;
        this.s = s;
        this.surface = surface;
        this.water = water;
        this.biome = biome;
        this.nowhere = s.palette.indexOf(MapSnapshot.VOID);
        this.rough = s.toRough().map(r -> new RevealPainter(hash, r, surface, water, biome)).orElse(null);
    }

    /**
     * Clears pixels the rough picture left in a saved map image (JourneyMap saves live edits and fill as one PNG), so
     * {@link #fill} repaints them.
     */
    public void dropRough(int x0, int z0, int size, int step, Kind kind, int[] abgr) {
        if (rough == null) {
            return;
        }
        int[] old = new int[size * size];
        rough.fill(x0, z0, size, step, kind, old);
        for (int k = 0; k < old.length; k++) {
            if (old[k] != 0 && old[k] == abgr[k]) {
                abgr[k] = 0;
            }
        }
    }

    public int minX() {
        return s.originX;
    }

    public int minZ() {
        return s.originZ;
    }

    /** Sampled extent in blocks (square). */
    public int span() {
        return Math.max(s.width, s.depth) * s.spacing;
    }

    /** Square {@code [x0, x0+size) x [z0, z0+size)} overlaps the sampled area. */
    public boolean covers(int x0, int z0, int size) {
        int x1 = s.originX + (s.width - 1) * s.spacing;
        int z1 = s.originZ + (s.depth - 1) * s.spacing;
        return x0 + size > s.originX && x0 <= x1 && z0 + size > s.originZ && z0 <= z1;
    }

    /**
     * Fills transparent pixels of {@code abgr} ({@code size}^2, row-major z, pixel = {@code step}^2 blocks from
     * {@code (x0, z0)}) inside the sampled area; true if any.
     */
    public boolean fill(int x0, int z0, int size, int step, Kind kind, int[] abgr) {
        if (!covers(x0, z0, size * step)) {
            return false;
        }
        boolean[] mine = new boolean[size * size];
        boolean any = false;
        Cells cells = new Cells(x0, z0, size * step);
        for (int pz = 0; pz < size; pz++) {
            for (int px = 0; px < size; px++) {
                int k = pz * size + px;
                if ((abgr[k] >>> 24) != 0) {
                    continue;
                }
                int rgb = color(x0 + px * step, z0 + pz * step, kind, cells);
                if (rgb < 0) {
                    continue;
                }
                abgr[k] = abgr(rgb);
                mine[k] = true;
                any = true;
            }
        }
        if (any && kind != Kind.BIOME) {
            for (PreviewRoads.Line line : s.roads) {
                int rgb = line.track() ? TRACK : ROAD;
                drawLine(line, x0, z0, size, step, kind == Kind.NIGHT ? night(rgb) : rgb, abgr, mine);
            }
        }
        return any;
    }

    /** 0xRRGGBB, or -1 outside the sampled area and between a planet's faces. */
    private int color(int bx, int bz, Kind kind, Cells cells) {
        double fx = (bx - s.originX) / (double) s.spacing;
        double fz = (bz - s.originZ) / (double) s.spacing;
        if (fx < 0 || fz < 0 || fx > s.width - 1 || fz > s.depth - 1) {
            return -1;
        }
        int b = s.biome.get(Math.min(s.width - 1, (int) Math.round(fx)),
                Math.min(s.depth - 1, (int) Math.round(fz)));
        if (b == nowhere) {
            return -1;
        }
        if (kind == Kind.BIOME) {
            return biome[b];
        }
        double h = cells.height(fx, fz);
        int waterTop = s.seaLevel - 1;
        int rgb;
        if (h < waterTop) {
            rgb = mix(water[b], DEEP, Math.min(1.0, (waterTop - h) / 40.0));
        } else {
            double step = 1.0 / s.spacing;
            double slope = (h - cells.height(fx - step, fz)) + (h - cells.height(fx, fz - step));
            rgb = scale(surface[b], Math.clamp(1.0 + slope * 0.08, 0.6, 1.3));
        }
        return kind == Kind.NIGHT ? night(rgb) : rgb;
    }

    /** The heights round a square, unpacked: a pixel reads twelve. */
    private final class Cells {

        private final int i0;
        private final int j0;
        private final int across;
        private final short[] height;

        Cells(int x0, int z0, int blocks) {
            i0 = Math.clamp(Math.floorDiv(x0 - s.originX, s.spacing) - 1, 0, s.width - 2);
            j0 = Math.clamp(Math.floorDiv(z0 - s.originZ, s.spacing) - 1, 0, s.depth - 2);
            int i1 = Math.clamp(Math.floorDiv(x0 + blocks - s.originX, s.spacing) + 1, i0 + 1, s.width - 1);
            int j1 = Math.clamp(Math.floorDiv(z0 + blocks - s.originZ, s.spacing) + 1, j0 + 1, s.depth - 1);
            across = i1 - i0 + 1;
            height = new short[across * (j1 - j0 + 1)];
            for (int j = j0; j <= j1; j++) {
                for (int i = i0; i <= i1; i++) {
                    height[(j - j0) * across + i - i0] = s.height.get(i, j);
                }
            }
        }

        double height(double fx, double fz) {
            fx = Math.clamp(fx, 0, s.width - 1);
            fz = Math.clamp(fz, 0, s.depth - 1);
            int i = Math.min(s.width - 2, (int) fx);
            int j = Math.min(s.depth - 2, (int) fz);
            double u = fx - i;
            double v = fz - j;
            int at = (j - j0) * across + i - i0;
            double a = height[at];
            double b = height[at + 1];
            double c = height[at + across];
            double d = height[at + across + 1];
            return (a * (1 - u) + b * u) * (1 - v) + (c * (1 - u) + d * u) * v;
        }
    }

    private static void drawLine(PreviewRoads.Line line, int x0, int z0, int size, int step, int rgb, int[] abgr,
            boolean[] mine) {
        int[] xs = line.x();
        int[] zs = line.z();
        int r = ROAD_HALF_WIDTH / step;
        int span = size * step;
        for (int k = 0; k + 1 < xs.length; k++) {
            int ax = xs[k], az = zs[k], bx = xs[k + 1], bz = zs[k + 1];
            if (Math.max(ax, bx) + ROAD_HALF_WIDTH < x0 || Math.min(ax, bx) - ROAD_HALF_WIDTH >= x0 + span
                    || Math.max(az, bz) + ROAD_HALF_WIDTH < z0 || Math.min(az, bz) - ROAD_HALF_WIDTH >= z0 + span) {
                continue;
            }
            int steps = Math.max(1, Math.max(Math.abs(bx - ax), Math.abs(bz - az)) / step);
            for (int t = 0; t <= steps; t++) {
                int cx = Math.floorDiv(ax + (int) Math.round((bx - ax) * (double) t / steps) - x0, step);
                int cz = Math.floorDiv(az + (int) Math.round((bz - az) * (double) t / steps) - z0, step);
                for (int dz = -r; dz <= r; dz++) {
                    for (int dx = -r; dx <= r; dx++) {
                        int px = cx + dx;
                        int pz = cz + dz;
                        if (px >= 0 && pz >= 0 && px < size && pz < size && mine[pz * size + px]) {
                            abgr[pz * size + px] = abgr(rgb);
                        }
                    }
                }
            }
        }
    }

    static int night(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        return ((r * 30 / 100) << 16) | ((g * 30 / 100) << 8) | (b * 45 / 100);
    }

    static int abgr(int rgb) {
        return 0xFF000000 | ((rgb & 0xFF) << 16) | (rgb & 0xFF00) | ((rgb >> 16) & 0xFF);
    }

    static int scale(int rgb, double f) {
        int r = (int) Math.min(255, ((rgb >> 16) & 0xFF) * f);
        int g = (int) Math.min(255, ((rgb >> 8) & 0xFF) * f);
        int b = (int) Math.min(255, (rgb & 0xFF) * f);
        return (r << 16) | (g << 8) | b;
    }

    static int mix(int a, int b, double t) {
        int r = (int) Math.round(((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t);
        int g = (int) Math.round(((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t);
        int bl = (int) Math.round((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
        return (r << 16) | (g << 8) | bl;
    }
}
