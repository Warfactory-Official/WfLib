package com.wf.wflib.recon.api;

import com.wf.wflib.core.api.Ground;
import com.wf.wflib.core.api.Turn;
import net.minecraft.world.phys.AABB;
import com.wf.wflib.recon.snapshot.GroundTile;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;

/**
 * A deliberately coarse picture of the ground around one sensor: the surface height and surface material of every
 * {@link #CELL}-block column, as a read-only window on tiles every sensor shares. Newer samples show up in it by
 * themselves.
 */
public final class ReconTerrain {

    /** Blocks per column. */
    public static final int CELL = 8;
    /**
     * Marker for a column that was never sampled.
     */
    public static final short UNKNOWN = Short.MIN_VALUE;

    public static final byte MAT_UNKNOWN = 0;
    public static final byte MAT_ROCK = 1;
    public static final byte MAT_SOIL = 2;
    public static final byte MAT_SAND = 3;
    public static final byte MAT_WATER = 4;
    public static final byte MAT_WOOD = 5;
    public static final byte MAT_METAL = 6;

    /** Marker for a column whose climate was never sampled. */
    public static final byte CLIMATE_UNKNOWN = 0;
    /** Biome temperature the climate scale runs between, in vanilla units: snowy peaks to desert. */
    private static final double TEMP_MIN = -0.5;
    private static final double TEMP_MAX = 2.0;
    /** What unknown ground is assumed to be. */
    public static final double DEFAULT_TEMP = 0.8;
    public static final double DEFAULT_DOWNFALL = 0.4;

    /** An empty field, used where terrain has not been built yet. */
    public static final ReconTerrain EMPTY = new ReconTerrain(0, 0, 1, 1,
            new short[]{UNKNOWN}, new short[]{UNKNOWN}, new byte[]{MAT_UNKNOWN}, new byte[]{CLIMATE_UNKNOWN},
            Short.MIN_VALUE / 2);

    @FunctionalInterface
    public interface Tiles {
        GroundTile at(int tileX, int tileZ);
    }

    /** Tiles west to east, then north to south, from {@code tileX}, {@code tileZ} on; level positions. */
    private record Window(int tileX, int tileZ, int width, int depth, GroundTile[] tiles) {

        @Nullable
        private GroundTile tile(int cellX, int cellZ) {
            int x = (cellX >> GroundTile.SHIFT) - tileX;
            int z = (cellZ >> GroundTile.SHIFT) - tileZ;
            return x < 0 || z < 0 || x >= width || z >= depth ? null : tiles[z * width + x];
        }
    }

    private final Ground ground;
    private final double eyeX;
    private final double eyeZ;
    private final Window[] windows;
    private final int fallbackHeight;

    private ReconTerrain(Ground ground, double eyeX, double eyeZ, Window[] windows, int fallbackHeight) {
        this.ground = ground;
        this.eyeX = eyeX;
        this.eyeZ = eyeZ;
        this.windows = windows;
        this.fallbackHeight = fallbackHeight;
    }

    /**
     * The ground within {@code reach} of an eye, over face edges too, asked for in the coordinates of that eye.
     *
     * @param tiles by tile position in the level
     */
    public static ReconTerrain around(Ground ground, double x, double z, double reach, Tiles tiles, int fallbackHeight) {
        List<AABB> areas = ground.areas(new AABB(x - reach, 0, z - reach, x + reach, 1, z + reach));
        Window[] windows = new Window[areas.size()];
        for (int i = 0; i < windows.length; i++) {
            AABB area = areas.get(i);
            int x0 = cell(area.minX) >> GroundTile.SHIFT;
            int z0 = cell(area.minZ) >> GroundTile.SHIFT;
            int width = (cell(area.maxX) >> GroundTile.SHIFT) - x0 + 1;
            int depth = (cell(area.maxZ) >> GroundTile.SHIFT) - z0 + 1;
            GroundTile[] window = new GroundTile[width * depth];
            Arrays.setAll(window, k -> tiles.at(x0 + k % width, z0 + k / width));
            windows[i] = new Window(x0, z0, width, depth, window);
        }
        return new ReconTerrain(windows.length == 1 ? Ground.FLAT : ground, x, z, windows, fallbackHeight);
    }

    /**
     * A field of its own.
     *
     * @param originX a multiple of {@link #CELL}, as is {@code originZ}
     * @param height the highest surface in each cell, water included. The maximum over the cell, so the grid
     *      over-reports on purpose and {@code margin} on the sight-line walks is where that bias goes.
     * @param seabed the lowest ground in each cell, water excluded: the deepest channel through it. The
     *      minimum for the opposite reason: sonar should not invent a wall across a strait narrower
     *      than one cell.
     */
    public ReconTerrain(int originX, int originZ, int width, int depth,
                        short[] height, short[] seabed, byte[] material, byte[] climate, int fallbackHeight) {
        int x0 = originX / CELL;
        int z0 = originZ / CELL;
        int tileX = x0 >> GroundTile.SHIFT;
        int tileZ = z0 >> GroundTile.SHIFT;
        int across = (x0 + width - 1 >> GroundTile.SHIFT) - tileX + 1;
        int down = (z0 + depth - 1 >> GroundTile.SHIFT) - tileZ + 1;
        GroundTile[] tiles = new GroundTile[across * down];
        Arrays.setAll(tiles, i -> new GroundTile());
        this.ground = Ground.FLAT;
        this.eyeX = 0;
        this.eyeZ = 0;
        this.windows = new Window[]{new Window(tileX, tileZ, across, down, tiles)};
        this.fallbackHeight = fallbackHeight;
        for (int i = 0; i < width * depth; i++) {
            int x = x0 + i % width;
            int z = z0 + i / width;
            windows[0].tile(x, z).set(GroundTile.index(x, z), height[i], seabed[i], material[i], climate[i]);
        }
    }

    private static int cell(double world) {
        return (int) Math.floor(world) >> 3;
    }

    /** Null outside the windows. */
    @Nullable
    private GroundTile tile(int cellX, int cellZ) {
        for (Window window : windows) {
            GroundTile tile = window.tile(cellX, cellZ);
            if (tile != null) {
                return tile;
            }
        }
        return null;
    }

    private Turn there(double x, double z) {
        return ground.flat() ? Turn.NONE : ground.leaving(eyeX, eyeZ, x, z);
    }

    public int heightAt(double worldX, double worldZ) {
        Turn there = there(worldX, worldZ);
        int cx = cell(there.x(worldX, worldZ));
        int cz = cell(there.z(worldX, worldZ));
        GroundTile tile = tile(cx, cz);
        short h = tile == null ? UNKNOWN : tile.height(GroundTile.index(cx, cz));
        return h == UNKNOWN ? fallbackHeight : h;
    }

    /**
     * @return the y of the deepest solid ground in this cell. Equal to {@link #heightAt} on dry land, and the
     *      floor of the water column where there is one.
     */
    public int seabedAt(double worldX, double worldZ) {
        Turn there = there(worldX, worldZ);
        int cx = cell(there.x(worldX, worldZ));
        int cz = cell(there.z(worldX, worldZ));
        GroundTile tile = tile(cx, cz);
        short h = tile == null ? UNKNOWN : tile.seabed(GroundTile.index(cx, cz));
        return h == UNKNOWN ? fallbackHeight : h;
    }

    public byte materialAt(double worldX, double worldZ) {
        Turn there = there(worldX, worldZ);
        int cx = cell(there.x(worldX, worldZ));
        int cz = cell(there.z(worldX, worldZ));
        GroundTile tile = tile(cx, cz);
        return tile == null ? MAT_UNKNOWN : tile.material(GroundTile.index(cx, cz));
    }

    /** Pack a biome's climate into one byte: temperature in the high nibble, downfall in the low one. */
    public static byte packClimate(double baseTemp, double downfall) {
        double t = (baseTemp - TEMP_MIN) / (TEMP_MAX - TEMP_MIN);
        int tb = 1 + (int) Math.round(Math.max(0.0, Math.min(1.0, t)) * 14.0);
        int db = (int) Math.round(Math.max(0.0, Math.min(1.0, downfall)) * 15.0);
        return (byte) ((tb << 4) | db);
    }

    /**
     * @return the biome temperature of the ground here, in vanilla units, or {@link #DEFAULT_TEMP} where
     *      nothing was sampled.
     */
    public double baseTempAt(double worldX, double worldZ) {
        byte packed = climateAt(worldX, worldZ);
        if (packed == CLIMATE_UNKNOWN) {
            return DEFAULT_TEMP;
        }
        int bucket = Math.max(0, ((packed >> 4) & 0xF) - 1);
        return TEMP_MIN + bucket / 14.0 * (TEMP_MAX - TEMP_MIN);
    }

    /**
     * @return the biome downfall here, 0 to 1, or {@link #DEFAULT_DOWNFALL} where nothing was sampled.
     */
    public double downfallAt(double worldX, double worldZ) {
        byte packed = climateAt(worldX, worldZ);
        return packed == CLIMATE_UNKNOWN ? DEFAULT_DOWNFALL : (packed & 0xF) / 15.0;
    }

    private byte climateAt(double worldX, double worldZ) {
        Turn there = there(worldX, worldZ);
        int cx = cell(there.x(worldX, worldZ));
        int cz = cell(there.z(worldX, worldZ));
        GroundTile tile = tile(cx, cz);
        return tile == null ? CLIMATE_UNKNOWN : tile.climate(GroundTile.index(cx, cz));
    }

    /**
     * Surface line of sight, as a height-profile walk rather than a voxel raycast.
     *
     * @param margin blocks the terrain must rise <em>above</em> the sight line before it masks. Each cell
     *      holds the highest ground in an 8x8 square, so the grid over-reports by nature; this is
     *      where that bias goes. Zero means grazing the skyline counts as masked.
     */
    public boolean lineOfSight(double x0, double y0, double z0, double x1, double y1, double z1, double margin) {
        double dx = x1 - x0;
        double dz = z1 - z0;
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        int steps = (int) Math.ceil(horizontal / CELL);
        if (steps <= 1) {
            return true;
        }
        double dy = y1 - y0;
        for (int i = 1; i < steps; i++) {
            double t = (double) i / steps;
            double ground = heightAt(x0 + dx * t, z0 + dz * t);
            if (ground - margin > y0 + dy * t) {
                return false;
            }
        }
        return true;
    }

    /**
     * @return true if this position is close enough to the ground that a slow-moving return would be lost in
     *      the clutter. Half of the doppler notch mechanic; the other half is radial velocity.
     */
    public boolean nearClutter(double worldX, double worldY, double worldZ, double margin) {
        return worldY - heightAt(worldX, worldZ) <= margin;
    }

    /**
     * Sonar's line of sight: the same height-profile walk, run against both surfaces at once.
     *
     * <p>Two tests, and between them they cover a shoreline, an island, a seabed ridge and a target that has
     * left the water, with no special case for any of them. The path is blocked where the bottom rises into
     * it, and blocked where the local surface falls below it.
     *
     * @param margin blocks the seabed must rise <em>above</em> the path before it stops it. The seabed array
     *      is a per-cell minimum, so unlike {@link #lineOfSight} this grid under-reports blockage and
     *      the margin is small.
     */
    public WaterPath waterPath(double x0, double y0, double z0, double x1, double y1, double z1,
                               double margin) {
        double dx = x1 - x0;
        double dz = z1 - z0;
        double dy = y1 - y0;
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        int steps = Math.max(2, (int) Math.ceil(horizontal / CELL));
        double sum = 0.0;
        int samples = 0;
        for (int i = 1; i < steps; i++) {
            double t = (double) i / steps;
            double x = x0 + dx * t;
            double z = z0 + dz * t;
            Turn there = there(x, z);
            int cx = cell(there.x(x, z));
            int cz = cell(there.z(x, z));
            GroundTile tile = tile(cx, cz);
            if (tile == null) {
                continue;
            }
            int index = GroundTile.index(cx, cz);
            short surface = tile.height(index);
            short floor = tile.seabed(index);
            // An unsampled cell is not evidence of land, and a field that has not been built yet must not
            // read as a continent: this is the one place the fallback height would be actively wrong.
            if (surface == UNKNOWN || floor == UNKNOWN) {
                continue;
            }
            double rayY = y0 + dy * t;
            if (floor - margin > rayY || surface < rayY) {
                return new WaterPath(true, 0.0, samples);
            }
            sum += Math.max(0.0, surface - floor);
            samples++;
        }
        return new WaterPath(false, samples == 0 ? 0.0 : sum / samples, samples);
    }

    /**
     * @param meanDepth mean blocks of water over the path. Zero on a blocked one, which never reaches a
     *      caller that would use it.
     * @param samples how many cells the walk actually had data for. Zero means nothing is known about the
     *      path rather than that it is dry, and a shallow-water penalty applied to it would be a
     *      number invented out of an unbuilt field.
     */
    public record WaterPath(boolean blocked, double meanDepth, int samples) {
    }
}
