package com.wf.wflib.world.reveal;

import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.stream.IntStream;

/**
 * Heights and biomes of a rectangle, coarse to fine: every {@code step}-th sample is worked out, then the ones halfway,
 * down to all. A sample between corners that agree (one biome, all land or all water, heights within {@link #TOLERANCE})
 * is filled in from them, except on low ground, where rivers run. Last, filled samples beside a shore or biome border
 * are worked out after all, and those beside what that finds: a river seen at one place is followed along its length.
 * Every pass reads earlier passes only => same cells whatever the threads do; samples of the first pass stay.
 */
final class SurfaceGrid {

    /** Blocks the corners of a filled square may differ by. */
    static final int TOLERANCE = 8;
    /** Land lower than this over the shore is never filled in. */
    static final int BANK = 4;
    /** Biome of a sample that was not asked for. */
    static final short NONE = -1;

    private static final byte FILLED = 1;
    private static final byte DUE = 2;

    interface Ground {

        /** Whether sample (i, j) is needed. */
        boolean wanted(int i, int j);

        /** {@code height << 16 | biome}, biome 0..32767. Any thread. */
        int at(int i, int j);
    }

    final int width;
    final int depth;
    final short[] height;
    final short[] biome;
    private final byte[] state;
    private final Ground ground;
    /** Lowest height that is land. */
    private final int shore;
    private final ForkJoinPool pool;
    private final BooleanSupplier cancelled;

    SurfaceGrid(int width, int depth, int shore, Ground ground, ForkJoinPool pool, BooleanSupplier cancelled) {
        this.width = width;
        this.depth = depth;
        this.shore = shore;
        this.ground = ground;
        this.pool = pool;
        this.cancelled = cancelled;
        this.height = new short[width * depth];
        this.biome = new short[width * depth];
        this.state = new byte[width * depth];
        java.util.Arrays.fill(biome, NONE);
    }

    /** Every {@code step}-th sample; false once cancelled. */
    boolean coarse(int step) {
        return rows((depth + step - 1) / step, row -> {
            for (int i = 0; i < width; i += step) {
                ask(i, row * step);
            }
        });
    }

    /** The samples between, after {@link #coarse} with the same power of two; false once cancelled. */
    boolean refine(int step) {
        for (int s = step; s > 1; s /= 2) {
            int size = s;
            int half = s / 2;
            boolean done = rows((depth + half - 1) / half, row -> {
                int j = row * half;
                boolean between = (row & 1) != 0;
                for (int i = between ? 0 : half; i < width; i += between ? half : size) {
                    sample(i, j, size, half);
                }
            });
            if (!done) {
                return false;
            }
        }
        return follow();
    }

    private boolean follow() {
        AtomicBoolean more = new AtomicBoolean(true);
        while (more.getAndSet(false)) {
            boolean done = rows(depth, j -> {
                for (int i = 0; i < width; i++) {
                    if (state[j * width + i] == FILLED && border(i, j)) {
                        state[j * width + i] = DUE;
                        more.set(true);
                    }
                }
            }) && rows(depth, j -> {
                for (int i = 0; i < width; i++) {
                    if (state[j * width + i] == DUE) {
                        state[j * width + i] = 0;
                        ask(i, j);
                    }
                }
            });
            if (!done) {
                return false;
            }
        }
        return true;
    }

    /** Another biome, or land beside water, in the eight samples round this one. */
    private boolean border(int i, int j) {
        int at = j * width + i;
        boolean land = height[at] >= shore;
        for (int z = Math.max(0, j - 1); z <= Math.min(depth - 1, j + 1); z++) {
            for (int x = Math.max(0, i - 1); x <= Math.min(width - 1, i + 1); x++) {
                int k = z * width + x;
                if (biome[k] != NONE && (biome[k] != biome[at] || height[k] >= shore != land)) {
                    return true;
                }
            }
        }
        return false;
    }

    private void sample(int i, int j, int s, int half) {
        boolean midX = i % s != 0;
        boolean midZ = j % s != 0;
        int i0 = i - i % s;
        int j0 = j - j % s;
        int at = j * width + i;
        if (midX && midZ) {
            if (agree(i0, j0, s)) {
                int a = j0 * width + i0;
                int b = a + s * width;
                height[at] = (short) (height[a] + height[a + s] + height[b] + height[b + s] + 2 >> 2);
                biome[at] = biome[a];
                state[at] = FILLED;
                return;
            }
        } else if (agree(i0, j0, s) && (midX ? agree(i0, j0 - s, s) : agree(i0 - s, j0, s))) {
            // On an edge both squares have to agree.
            int d = midX ? half : half * width;
            height[at] = (short) (height[at - d] + height[at + d] + 1 >> 1);
            biome[at] = biome[at - d];
            state[at] = FILLED;
            return;
        }
        ask(i, j);
    }

    private boolean agree(int i, int j, int s) {
        if (i < 0 || j < 0 || i + s >= width || j + s >= depth) {
            return false;
        }
        int a = j * width + i;
        int b = a + s * width;
        short k = biome[a];
        if (k == NONE || biome[a + s] != k || biome[b] != k || biome[b + s] != k) {
            return false;
        }
        int lo = Math.min(Math.min(height[a], height[a + s]), Math.min(height[b], height[b + s]));
        int hi = Math.max(Math.max(height[a], height[a + s]), Math.max(height[b], height[b + s]));
        return hi - lo <= TOLERANCE && (lo >= shore + BANK || hi < shore);
    }

    private void ask(int i, int j) {
        if (ground.wanted(i, j)) {
            int v = ground.at(i, j);
            height[j * width + i] = (short) (v >> 16);
            biome[j * width + i] = (short) v;
        }
    }

    private boolean rows(int count, java.util.function.IntConsumer row) {
        pool.submit(() -> IntStream.range(0, count).parallel().forEach(r -> {
            if (!cancelled.getAsBoolean()) {
                row.accept(r);
            }
        })).join();
        return !cancelled.getAsBoolean();
    }
}
