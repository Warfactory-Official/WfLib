package com.wf.wflib.colony.nest;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.SplittableRandom;
import java.util.stream.IntStream;

/** Voxel carving on a grid centred on the colony, y 0 = top soil block. */
final class NestDig {

    static final int R = 26;
    static final int LOW = -52;
    static final int HIGH = 48;
    static final int W = R * 2 + 1;
    static final int H = HIGH - LOW + 1;
    private static final double BORE = 2.4;

    final boolean[] air = new boolean[W * W * H];
    /** Flesh the nest raises above ground. */
    final boolean[] raised = new boolean[W * W * H];
    final List<Room> rooms = new ArrayList<>();
    private final List<Integer> steps = new ArrayList<>();
    private final SplittableRandom random;
    private final long seed;

    NestDig(long seed) {
        this.seed = seed;
        this.random = new SplittableRandom(seed);
    }

    static int at(int x, int y, int z) {
        return ((y - LOW) * W + z + R) * W + x + R;
    }

    static boolean inside(int x, int y, int z) {
        return x > -R && x < R && z > -R && z < R && y > LOW && y < HIGH;
    }

    double random(double bound) {
        return random.nextDouble() * bound;
    }

    /** @param cells dug for the room itself, ascending */
    record Room(int x, int y, int z, double radius, int[] cells) {
    }

    private void addRoom(double x, double y, double z, double radius, boolean[] own) {
        rooms.add(new Room((int) x, (int) y, (int) z, radius, IntStream.range(0, own.length).filter(i -> own[i]).toArray()));
        for (int i = 0; i < own.length; i++) {
            air[i] |= own[i];
        }
    }

    private interface Test {
        boolean at(int x, int y, int z);
    }

    private void each(double x, double y, double z, double rx, double ry, double rz, boolean[] out, Test test) {
        int x0 = Math.max(1 - R, (int) Math.floor(x - rx)), x1 = Math.min(R - 1, (int) Math.ceil(x + rx));
        int y0 = Math.max(LOW + 1, (int) Math.floor(y - ry)), y1 = Math.min(HIGH - 1, (int) Math.ceil(y + ry));
        int z0 = Math.max(1 - R, (int) Math.floor(z - rz)), z1 = Math.min(R - 1, (int) Math.ceil(z + rz));
        for (int py = y0; py <= y1; py++) {
            for (int pz = z0; pz <= z1; pz++) {
                for (int px = x0; px <= x1; px++) {
                    if (test.at(px, py, pz)) {
                        out[at(px, py, pz)] = true;
                    }
                }
            }
        }
    }

    void tunnel(double ax, double ay, double az, double bx, double by, double bz) {
        double length = Math.sqrt((bx - ax) * (bx - ax) + (by - ay) * (by - ay) + (bz - az) * (bz - az));
        int steps = Math.max(1, (int) Math.ceil(length * 1.5));
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            double x = ax + (bx - ax) * t, y = ay + (by - ay) * t, z = az + (bz - az) * t;
            each(x, y, z, BORE, BORE, BORE, air, (px, py, pz) ->
                    (px - x) * (px - x) + (py - y) * (py - y) + (pz - z) * (pz - z) <= BORE * BORE);
        }
    }

    void room(int x, int y, int z, double rx, double rz, double height, int lobes) {
        double phase = random(Math.PI * 2);
        boolean[] own = new boolean[air.length];
        each(x, y + height / 2, z, rx * 1.2, height, rz * 1.2, own, (px, py, pz) -> {
            double lobe = 1 + 0.2 * Math.cos(lobes * Math.atan2(pz - z, px - x) + phase);
            double d = Math.hypot((px - x) / rx, (pz - z) / rz) / lobe;
            return d <= 1 && py >= y && py < y + height * Math.sqrt(1.15 - d * d);
        });
        addRoom(x, y, z, Math.min(rx, rz), own);
    }

    void bulb(int x, int y, int z, double r) {
        boolean[] own = new boolean[air.length];
        each(x, y, z, r, r, r, own, (px, py, pz) -> py >= y - r * 0.55
                && (px - x) * (px - x) + (py - y) * (py - y) + (pz - z) * (pz - z) <= r * r);
        addRoom(x, Math.ceil(y - r * 0.55), z, r, own);
    }

    void mound(double x, double z, double r, double height) {
        each(x, height / 2, z, r, height, r, raised, (px, py, pz) -> {
            double d = Math.hypot(px - x, pz - z) / r;
            return py > 0 && py <= height * (1 - d * d) + 0.4;
        });
    }

    static double towerRadius(double base, double full, double y) {
        double t = Math.max(0, y) / full;
        return base * (1 - 0.22 * t - 0.12 * t * t);
    }

    private static double lobed(double r, double phase, int x, int z) {
        return r * (1 + 0.05 * Math.cos(5 * Math.atan2(z, x) + phase));
    }

    void tower(double base, int height, double full, double phase) {
        each(0, height / 2.0, 0, base * 1.1, height, base * 1.1, raised, (px, py, pz) -> {
            double left = height - py;
            double cap = left >= 4 ? 1 : left < 0 ? 0 : Math.sqrt(1 - Math.pow((4 - left) / 5, 2));
            return py > 0 && py <= height && Math.hypot(px, pz) <= cap * lobed(towerRadius(base, full, py), phase, px, pz);
        });
    }

    void floor(double base, double full, double phase, int y) {
        double r = towerRadius(base, full, y + 4) - 2;
        boolean[] own = new boolean[air.length];
        each(0, y + 2.5, 0, r * 1.1, 2, r * 1.1, own, (px, py, pz) ->
                py > y && py <= y + 4 && Math.hypot(px, pz) <= lobed(r, phase, px, pz));
        addRoom(0, y + 1, 0, r, own);
    }

    /** @param open false: ramp of a floor whose upper neighbour is not built yet */
    void ramp(double r, double from, int y, int rise, boolean open) {
        for (int i = 0; i <= 60; i++) {
            double t = i / 60.0;
            int top = (int) Math.round(y + 0.3 + t * rise);
            for (double d = r - 2.4; d <= r + 2.4; d += 0.4) {
                int px = (int) Math.round(d * Math.cos(from + t * 2.9)), pz = (int) Math.round(d * Math.sin(from + t * 2.9));
                for (int py = y + 1; py <= Math.min(top, y + 4); py++) {
                    if (Math.abs(d - r) < 1.5) {
                        steps.add(at(px, py, pz));
                    }
                }
                for (int py = top + 1; open && py <= top + 4; py++) {
                    air[at(px, py, pz)] = true;
                }
            }
        }
    }

    void layRamps() {
        for (int cell : steps) {
            air[cell] = false;
            raised[cell] = true;
        }
    }

    private static final double[][] FOAM = {{0, 0, 0}, {.5, .5, .5}, {.25, .5, 0}, {.75, .5, 0}, {0, .25, .5}, {0, .75, .5}, {.5, 0, .25}, {.5, 0, .75}};

    /** Voronoi cells of the A15 lattice: dodecahedra and 14-sided cells. */
    void foam(int stage, int stages, double period) {
        List<double[]> cells = new ArrayList<>();
        double shift = random(period);
        for (double[] b : FOAM) {
            for (int i = -3; i <= 3; i++) {
                for (int j = -4; j <= 2; j++) {
                    for (int k = -3; k <= 3; k++) {
                        cells.add(new double[]{(b[0] + i) * period, (b[1] + j) * period + shift * 0.25 + 4, (b[2] + k) * period});
                    }
                }
            }
        }
        double[][] all = cells.toArray(double[][]::new);
        int start = 0;
        for (int i = 1; i < all.length; i++) {
            if (norm(all[i], 0, 4, 0) < norm(all[start], 0, 4, 0)) {
                start = i;
            }
        }
        int[] chosen = new int[stage];
        chosen[0] = start;
        int[] parent = new int[stage];
        for (int n = 1; n < stage; n++) {
            double best = Double.MAX_VALUE;
            for (int c = 0; c < all.length; c++) {
                int cell = c;
                double[] p = all[c];
                if (p[1] > 1 || p[1] < LOW + 12 || Math.hypot(p[0], p[2]) > R - 9 || Arrays.stream(chosen, 0, n).anyMatch(o -> o == cell)) {
                    continue;
                }
                for (int o = 0; o < n; o++) {
                    double[] q = all[chosen[o]];
                    double d = norm(p, q[0], q[1], q[2]);
                    double cost = d + Math.hypot(p[0], p[2]) * 0.35 + p[1] * 0.45;
                    if (d < period * 0.62 && Math.hypot(p[0] - q[0], p[2] - q[2]) > period * 0.2 && cost < best) {
                        best = cost;
                        chosen[n] = c;
                        parent[n] = o;
                    }
                }
            }
        }
        boolean[] taken = new boolean[all.length];
        for (int c : chosen) {
            taken[c] = true;
        }
        for (int c : chosen) {
            double[] p = all[c];
            double[][] near = Arrays.stream(all).filter(q -> q != p && norm(q, p[0], p[1], p[2]) < period * 1.05).toArray(double[][]::new);
            each(p[0], p[1], p[2], period * .5, period * .5, period * .5, raised, (x, y, z) -> y > 0 && inCell(p, near, x, y, z, -0.4));
            boolean[] own = new boolean[air.length];
            each(p[0], p[1], p[2], period * .5, period * .5, period * .5, own, (x, y, z) -> y >= p[1] - period * .2 && inCell(p, near, x, y, z, 1.05));
            int cx = (int) Math.round(p[0]), cz = (int) Math.round(p[2]), y = (int) Math.round(p[1]);
            while (inside(cx, y - 1, cz) && own[at(cx, y - 1, cz)]) {
                y--;
            }
            addRoom(cx, y, cz, period * .24, own);
        }
        for (int n = 1; n < stage; n++) {
            double[] a = all[chosen[n]], b = all[chosen[parent[n]]];
            double[] v = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
            tunnel(a[0] + v[0] * .3, a[1] + v[1] * .3, a[2] + v[2] * .3, a[0] + v[0] * .7, a[1] + v[1] * .7, a[2] + v[2] * .7);
        }
        double[] top = all[start];
        double a = new SplittableRandom(seed ^ 0x5EED).nextDouble() * Math.PI * 2;
        double door = Math.max(2.6, top[1] - 1);
        tunnel(top[0], top[1], top[2], top[0] + Math.cos(a) * period * .4, door, top[2] + Math.sin(a) * period * .4);
        tunnel(top[0] + Math.cos(a) * period * .4, door, top[2] + Math.sin(a) * period * .4, top[0] + Math.cos(a) * period * .75, 3, top[2] + Math.sin(a) * period * .75);
    }

    private static double norm(double[] p, double x, double y, double z) {
        return Math.sqrt((p[0] - x) * (p[0] - x) + (p[1] - y) * (p[1] - y) + (p[2] - z) * (p[2] - z));
    }

    private static boolean inCell(double[] p, double[][] near, int x, int y, int z, double wall) {
        double own = (x - p[0]) * (x - p[0]) + (y - p[1]) * (y - p[1]) + (z - p[2]) * (z - p[2]);
        for (double[] q : near) {
            double other = (x - q[0]) * (x - q[0]) + (y - q[1]) * (y - q[1]) + (z - q[2]) * (z - q[2]);
            if (other - own < 2 * wall * norm(p, q[0], q[1], q[2])) {
                return false;
            }
        }
        return true;
    }
}
