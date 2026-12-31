package com.wf.wflib.colony.nest;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;

/** One nest as blocks to lay and a way out of it. Same seed, shape, tier and stage => same plan. Colony-relative. */
public final class NestPlan {

    public enum Room { GUARD, BROOD, QUEEN }

    public record Spot(int x, int y, int z) {
    }

    /**
     * One room. Its spots stay air on solid floor at every later stage.
     *
     * @param hatch room for the widest caste
     * @param floor the rest, clear of {@code hatch}
     * @param room QUEEN = deepest at this stage
     */
    public record Site(Spot hatch, List<Spot> floor, Room room) {
    }

    /** No nest reaches further from its centre. */
    public static final int MAX_RADIUS = NestDig.R;

    @FunctionalInterface
    public interface Cells {
        void accept(int x, int y, int z, boolean flesh);
    }

    private static final byte KEEP = 0;
    private static final byte AIR = 1;
    private static final byte FLESH = 2;
    private static final int W = NestDig.W;
    private static final int LAYER = W * W;

    private final byte[] cells = new byte[LAYER * NestDig.H];
    /** Steps to open sky, 0 = unknown. */
    private final short[] out = new short[cells.length];
    private final List<Site> sites = new ArrayList<>();
    private int radius;
    private int depth;

    public static NestPlan of(NestShape shape, long seed, int tier, int stage) {
        int stages = NestShape.stages(tier);
        if (stage < 1 || stage > stages) {
            throw new IllegalArgumentException(shape + " tier " + tier + ": stage " + stage + " of " + stages);
        }
        NestDig dig = dig(shape, seed, tier, stage);
        return new NestPlan(dig, stage == stages ? dig : dig(shape, seed, tier, stages));
    }

    private static NestDig dig(NestShape shape, long seed, int tier, int stage) {
        NestDig dig = new NestDig(seed);
        shape.dig(dig, tier, stage, NestShape.stages(tier));
        return dig;
    }

    private NestPlan(NestDig dig, NestDig full) {
        for (int y = NestDig.LOW + 1; y < NestDig.HIGH; y++) {
            for (int z = 1 - NestDig.R; z < NestDig.R; z++) {
                for (int x = 1 - NestDig.R; x < NestDig.R; x++) {
                    int i = NestDig.at(x, y, z);
                    boolean wall = dig.air[i - 1] || dig.air[i + 1] || dig.air[i - W] || dig.air[i + W]
                            || dig.air[i - LAYER] || dig.air[i + LAYER];
                    cells[i] = dig.air[i] ? AIR : dig.raised[i] || y <= 0 && wall ? FLESH : KEEP;
                    if (cells[i] != KEEP) {
                        radius = Math.max(radius, (int) Math.ceil(Math.hypot(x, z)));
                        depth = Math.max(depth, -y);
                    }
                }
            }
        }
        flood();
        List<NestDig.Room> rooms = new ArrayList<>(dig.rooms);
        rooms.sort(Comparator.comparingInt(r -> -r.y()));
        for (int i = 0; i < rooms.size(); i++) {
            Room kind = i == rooms.size() - 1 ? Room.QUEEN : i * 2 >= rooms.size() - 1 ? Room.BROOD : Room.GUARD;
            sites.add(site(rooms.get(i), full, kind));
        }
    }

    private static Site site(NestDig.Room room, NestDig full, Room kind) {
        BitSet own = new BitSet();
        for (int cell : room.cells()) {
            own.set(cell);
        }
        List<Spot> floor = new ArrayList<>();
        Spot hatch = null;
        double nearest = Double.MAX_VALUE;
        for (int i : room.cells()) {
            if (!full.air[i] || full.air[i - LAYER]) {
                continue;
            }
            Spot spot = new Spot(i % W - NestDig.R, i / LAYER + NestDig.LOW, i / W % W - NestDig.R);
            floor.add(spot);
            boolean clear = true;
            for (int d = 0; clear && d < 9; d++) {
                int j = i + d % 3 - 1 + (d / 3 - 1) * W;
                clear = own.get(j) && full.air[j] && own.get(j + LAYER) && full.air[j + LAYER];
            }
            double distance = Math.hypot(spot.x - room.x(), spot.z - room.z()) + Math.abs(spot.y - room.y()) * 0.5;
            if (clear && distance < nearest) {
                nearest = distance;
                hatch = spot;
            }
        }
        if (hatch == null) {
            throw new IllegalStateException("no hatching floor in the room at " + room.x() + " " + room.y() + " " + room.z());
        }
        Spot h = hatch;
        floor.removeIf(s -> Math.abs(s.x - h.x) <= 1 && Math.abs(s.z - h.z) <= 1);
        return new Site(hatch, List.copyOf(floor), kind);
    }

    private boolean open(int i, int y) {
        return cells[i] == AIR || cells[i] == KEEP && y > 0;
    }

    /** Room for the widest caste: 3 x 3, 2 high. */
    private boolean[] fits() {
        boolean[] fit = new boolean[cells.length];
        for (int y = NestDig.LOW + 1; y < NestDig.HIGH - 1; y++) {
            for (int z = 1 - NestDig.R; z < NestDig.R; z++) {
                for (int x = 1 - NestDig.R; x < NestDig.R; x++) {
                    int i = NestDig.at(x, y, z);
                    boolean ok = true;
                    for (int d = 0; ok && d < 9; d++) {
                        int j = i + d % 3 - 1 + (d / 3 - 1) * W;
                        ok = open(j, y) && open(j + LAYER, y + 1);
                    }
                    fit[i] = ok;
                }
            }
        }
        return fit;
    }

    /** Floor, wall or overhang within reach of the feet. */
    private boolean held(int i) {
        int y = i / LAYER + NestDig.LOW;
        for (int d = -2; d <= 2; d++) {
            for (int e = -2; e <= 2; e++) {
                int j = i + d * W + e;
                if (!open(j - LAYER, y - 1) || Math.abs(d) == 2 != (Math.abs(e) == 2) && !(open(j, y) && open(j + LAYER, y + 1))) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Along walls and floors first; across open air only to what those do not reach. */
    private void flood() {
        boolean[] fit = fits();
        int[] queue = new int[cells.length];
        int tail = 0;
        for (int i = 0; i < cells.length; i++) {
            if (fit[i] && i / LAYER + NestDig.LOW == 1 && cells[i] == KEEP) {
                out[i] = 1;
                queue[tail++] = i;
            }
        }
        tail = spread(fit, queue, 0, tail, true);
        spread(fit, queue, 0, tail, false);
    }

    private int spread(boolean[] fit, int[] queue, int head, int tail, boolean holding) {
        for (; head < tail; head++) {
            int i = queue[head];
            for (int step : new int[]{1, -1, W, -W, LAYER, -LAYER}) {
                int j = i + step;
                if (j >= 0 && j < cells.length && fit[j] && out[j] == 0 && (cells[j] == AIR || j / LAYER + NestDig.LOW <= 4)
                        && (!holding || held(j))) {
                    out[j] = (short) (out[i] + 1);
                    queue[tail++] = j;
                }
            }
        }
        return tail;
    }

    public List<Site> sites() {
        return List.copyOf(sites);
    }

    public int radius() {
        return radius;
    }

    public int depth() {
        return depth;
    }

    /** Every block that differs from {@code before}; null = the whole nest. Air first, bottom up. */
    public void changes(NestPlan before, Cells sink) {
        for (byte pass = AIR; pass <= FLESH; pass++) {
            for (int i = 0; i < cells.length; i++) {
                if (cells[i] == pass && (before == null || before.cells[i] != pass)) {
                    sink.accept(i % W - NestDig.R, i / LAYER + NestDig.LOW, i / W % W - NestDig.R, pass == FLESH);
                }
            }
        }
    }

    /** Dug out, tunnel or room. */
    public boolean dug(int x, int y, int z) {
        return NestDig.inside(x, y, z) && cells[NestDig.at(x, y, z)] == AIR;
    }

    /** Neither dug nor laid. */
    public boolean untouched(int x, int y, int z) {
        return !NestDig.inside(x, y, z) || cells[NestDig.at(x, y, z)] == KEEP;
    }

    /** Steps from here to daylight; 0 = not in this nest. */
    public int stepsOut(int x, int y, int z) {
        return NestDig.inside(x, y, z) ? out[NestDig.at(x, y, z)] : 0;
    }

    /** Next cell towards daylight, null when out or off the plan. A bug against a wall is first led off it. */
    public int[] wayOut(int x, int y, int z) {
        if (!NestDig.inside(x, y, z)) {
            return null;
        }
        int here = stepsOut(x, y, z);
        if (here == 1) {
            return null;
        }
        int best = here == 0 ? Short.MAX_VALUE : here;
        int[] to = null;
        int reach = here == 0 ? 2 : 1;
        for (int dy = -reach; dy <= reach; dy++) {
            for (int dz = -reach; dz <= reach; dz++) {
                for (int dx = -reach; dx <= reach; dx++) {
                    int steps = stepsOut(x + dx, y + dy, z + dz);
                    if (steps != 0 && steps < best && (here == 0 || Math.abs(dx) + Math.abs(dy) + Math.abs(dz) == 1)) {
                        best = steps;
                        to = new int[]{x + dx, y + dy, z + dz};
                    }
                }
            }
        }
        return to;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof NestPlan p && Arrays.equals(cells, p.cells);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(cells);
    }
}
