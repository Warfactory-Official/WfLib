package com.wf.wflib.recon.snapshot;

import com.wf.wflib.recon.api.ReconTerrain;

import java.util.Arrays;

/** {@link #SIDE} x {@link #SIDE} cells of ground. Written on the world thread, read from anywhere. */
public final class GroundTile {

    public static final int SHIFT = 6;
    public static final int SIDE = 1 << SHIFT;

    private static final int CELLS = SIDE * SIDE;
    static final int LENGTH = CELLS * 3;

    /** Height, seabed, material over climate; null until something here was sampled. */
    private volatile short[] planes;

    /** Of a cell counted from any tile's edge. */
    public static int index(int cellX, int cellZ) {
        return (cellZ & SIDE - 1) << SHIFT | cellX & SIDE - 1;
    }

    /** @return whether that changed anything */
    public boolean set(int index, short height, short seabed, byte material, byte climate) {
        short[] to = planes;
        if (to == null) {
            to = new short[LENGTH];
            Arrays.fill(to, 0, CELLS * 2, ReconTerrain.UNKNOWN);
        }
        short look = (short) (material << 8 | climate & 0xFF);
        boolean changed = to[index] != height || to[CELLS + index] != seabed || to[CELLS * 2 + index] != look;
        to[index] = height;
        to[CELLS + index] = seabed;
        to[CELLS * 2 + index] = look;
        planes = to;
        return changed;
    }

    /** Null while nothing here was sampled. */
    short[] planes() {
        return planes;
    }

    /** Takes over what was not sampled since. */
    void restore(short[] stored) {
        short[] to = planes;
        if (to != null) {
            for (int i = 0; i < CELLS; i++) {
                if (to[i] != ReconTerrain.UNKNOWN) {
                    stored[i] = to[i];
                    stored[CELLS + i] = to[CELLS + i];
                    stored[CELLS * 2 + i] = to[CELLS * 2 + i];
                }
            }
        }
        planes = stored;
    }

    public short height(int index) {
        short[] from = planes;
        return from == null ? ReconTerrain.UNKNOWN : from[index];
    }

    public short seabed(int index) {
        short[] from = planes;
        return from == null ? ReconTerrain.UNKNOWN : from[CELLS + index];
    }

    public byte material(int index) {
        short[] from = planes;
        return from == null ? ReconTerrain.MAT_UNKNOWN : (byte) (from[CELLS * 2 + index] >> 8);
    }

    public byte climate(int index) {
        short[] from = planes;
        return from == null ? ReconTerrain.CLIMATE_UNKNOWN : (byte) from[CELLS * 2 + index];
    }
}
