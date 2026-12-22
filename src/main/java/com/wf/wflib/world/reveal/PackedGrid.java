package com.wf.wflib.world.reveal;

import java.util.Arrays;

/**
 * Immutable {@code short} grid, 16x16 tiles, O(1) reads. Each tile stores {@code value - tile minimum}, or with
 * {@code indexed} the position in the tile's own value list, in the fewest bits that fit. wfworld 10240^2: height
 * 210 -> 54 MB, biome 210 -> 13 MB.
 */
public final class PackedGrid {

    private static final int SHIFT = 4;
    private static final int SIZE = 1 << SHIFT;
    private static final int MASK = SIZE - 1;

    public final int width;
    public final int depth;
    private final boolean indexed;
    private final int tilesX;
    /** Per row of tiles. */
    private final long[][] words;
    /** Per tile, first word in its row. */
    private final int[] start;
    private final byte[] bits;
    /** Per tile: minimum, or with {@link #indexed} unused. */
    private final short[] base;
    /** With {@link #indexed}, per row of tiles: value lists; per tile, where its list starts. */
    private final short[][] values;
    private final int[] list;

    private PackedGrid(int width, int depth, boolean indexed) {
        this.width = width;
        this.depth = depth;
        this.indexed = indexed;
        this.tilesX = width + MASK >> SHIFT;
        int tilesZ = depth + MASK >> SHIFT;
        int tiles = tilesX * tilesZ;
        this.words = new long[tilesZ][];
        this.start = new int[tiles];
        this.bits = new byte[tiles];
        this.base = indexed ? null : new short[tiles];
        this.values = indexed ? new short[tilesZ][] : null;
        this.list = indexed ? new int[tiles] : null;
    }

    public static PackedGrid of(short[] cells, int width, int depth, boolean indexed) {
        Writer out = new Writer(width, depth, indexed);
        for (int j = 0; j < depth; j++) {
            out.row(cells, j * width);
        }
        return out.finish();
    }

    public short get(int i, int j) {
        int row = j >> SHIFT;
        int tile = row * tilesX + (i >> SHIFT);
        int b = bits[tile];
        int v = 0;
        if (b != 0) {
            int at = ((j & MASK) << SHIFT | i & MASK) * b;
            long[] w = words[row];
            int k = start[tile] + (at >> 6);
            int off = at & 63;
            long raw = w[k] >>> off;
            if (off + b > 64) {
                raw |= w[k + 1] << 64 - off;
            }
            v = (int) raw & (1 << b) - 1;
        }
        return indexed ? values[row][list[tile] + v] : (short) (base[tile] + v);
    }

    /** Rows in order, 16 held unpacked. */
    public static final class Writer {
        private final PackedGrid grid;
        private final short[] band;
        private final short[] cells = new short[SIZE * SIZE];
        private final short[] sorted = new short[SIZE * SIZE];
        private long[] words = new long[1024];
        private short[] values = new short[256];
        private int rows;

        public Writer(int width, int depth, boolean indexed) {
            grid = new PackedGrid(width, depth, indexed);
            band = new short[width * SIZE];
        }

        public void row(short[] src, int from) {
            System.arraycopy(src, from, band, (rows & MASK) * grid.width, grid.width);
            if ((++rows & MASK) == 0 || rows == grid.depth) {
                pack((rows - 1 & MASK) + 1);
            }
        }

        public PackedGrid finish() {
            if (rows != grid.depth) {
                throw new IllegalStateException(rows + " rows of " + grid.depth);
            }
            return grid;
        }

        /** Cells past the grid's edge repeat the last one: no extra bits. */
        private void pack(int filled) {
            int row = rows - 1 >> SHIFT;
            int usedWords = 0;
            int usedValues = 0;
            for (int tx = 0; tx < grid.tilesX; tx++) {
                for (int c = 0; c < cells.length; c++) {
                    cells[c] = band[Math.min(c >> SHIFT, filled - 1) * grid.width
                            + Math.min((tx << SHIFT) + (c & MASK), grid.width - 1)];
                }
                System.arraycopy(cells, 0, sorted, 0, cells.length);
                Arrays.sort(sorted);
                int tile = row * grid.tilesX + tx;
                int distinct = sorted.length;
                int top = sorted[sorted.length - 1] - sorted[0];
                if (grid.indexed) {
                    distinct = 1;
                    for (int c = 1; c < sorted.length; c++) {
                        if (sorted[c] != sorted[distinct - 1]) {
                            sorted[distinct++] = sorted[c];
                        }
                    }
                    if (usedValues + distinct > values.length) {
                        values = Arrays.copyOf(values, values.length * 2);
                    }
                    System.arraycopy(sorted, 0, values, usedValues, distinct);
                    grid.list[tile] = usedValues;
                    usedValues += distinct;
                    top = distinct - 1;
                } else {
                    grid.base[tile] = sorted[0];
                }
                int b = 32 - Integer.numberOfLeadingZeros(top);
                int need = b * (SIZE * SIZE / 64);
                if (usedWords + need > words.length) {
                    words = Arrays.copyOf(words, Math.max(words.length * 2, usedWords + need));
                }
                Arrays.fill(words, usedWords, usedWords + need, 0L);
                grid.start[tile] = usedWords;
                grid.bits[tile] = (byte) b;
                for (int c = 0; b != 0 && c < cells.length; c++) {
                    long v = grid.indexed ? Arrays.binarySearch(sorted, 0, distinct, cells[c]) : cells[c] - sorted[0];
                    int k = usedWords + (c * b >> 6);
                    int off = c * b & 63;
                    words[k] |= v << off;
                    if (off + b > 64) {
                        words[k + 1] |= v >>> 64 - off;
                    }
                }
                usedWords += need;
            }
            grid.words[row] = Arrays.copyOf(words, usedWords);
            if (grid.indexed) {
                grid.values[row] = Arrays.copyOf(values, usedValues);
            }
        }
    }
}
