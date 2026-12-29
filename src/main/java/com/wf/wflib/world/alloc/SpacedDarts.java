package com.wf.wflib.world.alloc;

import net.minecraft.world.level.levelgen.RandomSupport;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Hashed dart-throwing over a cell rectangle: a pure function of {@code base}, rectangle and predicates. */
public final class SpacedDarts {

    /** Block coordinate a cell is measured at, per axis. */
    @FunctionalInterface
    public interface Point {

        double at(int cell);
    }

    @FunctionalInterface
    public interface Accept {

        boolean test(int cellX, int cellZ, double x, double z);
    }

    /** Blocks between two points. */
    @FunctionalInterface
    public interface Metric {

        Metric FLAT = (x1, z1, x2, z2) -> Math.sqrt((x1 - x2) * (x1 - x2) + (z1 - z2) * (z1 - z2));

        double between(double x1, double z1, double x2, double z2);
    }

    /** Region index of a point, {@code 0 .. regions - 1}. */
    @FunctionalInterface
    public interface Region {

        int of(double x, double z);
    }

    private SpacedDarts() {}

    /**
     * Up to {@code count} accepted cells, points at least {@code spacing} blocks apart; fewer => no room within
     * {@code tries} darts per cell.
     */
    public static List<int[]> place(long base, int x1, int z1, int w, int h, int count, double spacing, long tries,
            Point point, Accept accept) {
        return place(base, x1, z1, w, h, count, spacing, tries, point, accept, 1, (x, z) -> 0);
    }

    /** Each cell goes to a region holding the fewest; a region without room in {@code tries} darts drops out. */
    public static List<int[]> place(long base, int x1, int z1, int w, int h, int count, double spacing, long tries,
            Point point, Accept accept, int regions, Region region) {
        return place(base, x1, z1, w, h, count, spacing, tries, point, accept, regions, region, Metric.FLAT);
    }

    public static List<int[]> place(long base, int x1, int z1, int w, int h, int count, double spacing, long tries,
            Point point, Accept accept, int regions, Region region, Metric metric) {
        List<int[]> out = new ArrayList<>(count);
        int[] held = new int[regions];
        int fewest = 0;
        long missed = 0;
        for (long k = 0; out.size() < count; k++) {
            if (missed++ == tries) {
                missed = 0;
                for (int i = 0; i < regions; i++) {
                    if (held[i] == fewest) {
                        held[i] = Integer.MAX_VALUE;
                    }
                }
                fewest = Arrays.stream(held).min().orElseThrow();
                if (fewest == Integer.MAX_VALUE) {
                    break;
                }
            }
            long hash = RandomSupport.mixStafford13(base + k * 0x9E3779B97F4A7C15L);
            int cx = x1 + (int) Math.floorMod(hash, (long) w);
            int cz = z1 + (int) Math.floorMod(hash >>> 24, (long) h);
            double x = point.at(cx);
            double z = point.at(cz);
            boolean clear = true;
            for (int[] c : out) {
                double cxAt = point.at(c[0]);
                double czAt = point.at(c[1]);
                boolean near;
                if (metric == Metric.FLAT) {
                    double dx = cxAt - x;
                    double dz = czAt - z;
                    near = dx * dx + dz * dz < spacing * spacing;
                } else {
                    near = metric.between(cxAt, czAt, x, z) < spacing;
                }
                if (near) {
                    clear = false;
                    break;
                }
            }
            int r = clear ? region.of(x, z) : 0;
            if (clear && held[r] == fewest && accept.test(cx, cz, x, z)) {
                out.add(new int[] {cx, cz});
                held[r]++;
                fewest = Arrays.stream(held).min().orElseThrow();
                missed = 0;
            }
        }
        return out;
    }
}
