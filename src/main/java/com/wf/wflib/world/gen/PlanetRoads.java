package com.wf.wflib.world.gen;

import com.wf.wflib.world.api.PlanetShape;
import com.wf.wflib.world.gen.RoadRouter.Dsu;
import com.wf.wflib.world.gen.RoadRouter.Edge;
import com.wf.wflib.world.gen.RoadRouter.Link;
import com.wf.wflib.world.gen.RoadRouter.Network;
import com.wf.wflib.world.gen.RoadRouter.Node;
import com.wf.wflib.world.gen.RoadRouter.Planned;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.TreeSet;

/**
 * {@link RoadRouter} on a planet: the same plan over a lattice of six faces whose cells know their neighbours over cube
 * edges. A finished route is cut at each edge it passes: ordinary roads on the faces, and between them straight
 * {@link Link#seam} pieces square to the edge, which both faces lay down alike.
 */
public final class PlanetRoads {

    /** Blocks between cells, about: the flat router's lattice. */
    private static final double CELL = 400.0;
    /** Blocks a seam piece reaches past the edge on each face; room for a junction's pad clear of it. */
    static final double SEAM_REACH = 120.0;
    /** Blocks before its end from which a road heads straight for a seam piece. */
    private static final double APPROACH = 90.0;
    /** Two routes over the same edge nearer than this share one piece. */
    private static final double SHARED = 300.0;
    /** Cells from a cube corner in which no road passes an edge. */
    private static final int CORNER_CELLS = 3;

    private static final int[][] AROUND = { { -1, -1 }, { -1, 0 }, { -1, 1 }, { 0, -1 }, { 0, 1 }, { 1, -1 }, { 1, 0 },
            { 1, 1 } };

    /** Cell centres of the lattice, face after face, rows along z. */
    public static final class Lattice {

        final PlanetShape planet;
        /** Cells per face edge. */
        final int n;
        final double spacing;
        public final double[] x, z;
        final double[][] at;
        /** Eight per cell, {@link #AROUND}'s order, -1 none. */
        final int[] next;

        public Lattice(PlanetShape planet) {
            this.planet = planet;
            n = Math.max(12, (int) Math.round(planet.faceSize() / CELL));
            spacing = (double) planet.faceSize() / n;
            int all = 6 * n * n;
            x = new double[all];
            z = new double[all];
            at = new double[all][];
            next = new int[all * 8];
            for (int i = 0; i < all; i++) {
                int[] o = planet.faceOrigin(i / (n * n));
                x[i] = o[0] + (i % n + 0.5) * spacing;
                z[i] = o[1] + (i / n % n + 0.5) * spacing;
                at[i] = planet.direction(x[i], z[i]);
            }
            for (int i = 0; i < all; i++) {
                for (int k = 0; k < 8; k++) {
                    next[i * 8 + k] = neighbour(i, AROUND[k][1], AROUND[k][0]);
                }
            }
        }

        private int neighbour(int cell, int dx, int dz) {
            int c = cell % n + dx, r = cell / n % n + dz;
            if (c >= 0 && c < n && r >= 0 && r < n) {
                return cell + dx + dz * n;
            }
            int cc = Math.min(cell % n, n - 1 - cell % n), rr = Math.min(cell / n % n, n - 1 - cell / n % n);
            double[] real = Math.max(cc, rr) < CORNER_CELLS ? null
                    : planet.real(x[cell] + dx * spacing, z[cell] + dz * spacing);
            return real == null ? -1 : cell(real[0], real[1]);
        }

        int face(int cell) {
            return cell / (n * n);
        }

        /** The cell of a column on a face. */
        int cell(double px, double pz) {
            for (int f = 0; f < 6; f++) {
                int[] o = planet.faceOrigin(f);
                if (px >= o[0] && pz >= o[1] && px < o[0] + planet.faceSize() && pz < o[1] + planet.faceSize()) {
                    int c = Math.clamp((int) ((px - o[0]) / spacing), 0, n - 1);
                    int r = Math.clamp((int) ((pz - o[1]) / spacing), 0, n - 1);
                    return (f * n + r) * n + c;
                }
            }
            throw new IllegalArgumentException("no ground at " + px + ", " + pz);
        }

        int cell(double[] direction) {
            double[] p = planet.column(direction);
            return cell(p[0], p[1]);
        }

        double distance(int a, int b) {
            return planet.distance(at[a], at[b]);
        }
    }

    /** One piece over an edge: its junctions on either face and where it passes. */
    private record Seam(int here, int there, int faceHere, int faceThere, double[] at) {}

    private final WfConfig c;
    private final Lattice g;
    private final double[] height;
    private final boolean[] land;
    private final double[] slope;
    private final List<Node> nodes = new ArrayList<>();
    private final List<Link> pieces = new ArrayList<>();
    private final List<Link> routes = new ArrayList<>();
    private final List<Seam> seams = new ArrayList<>();

    private PlanetRoads(WfConfig c, Lattice g, double[] height, boolean[] land) {
        this.c = c;
        this.g = g;
        this.height = height;
        this.land = land;
        this.slope = slope();
    }

    public static Network build(WfConfig c, Lattice g, double[] height, boolean[] land) {
        return c.roads ? new PlanetRoads(c, g, height, land).run() : Network.empty();
    }

    private Network run() {
        double[] cost = cost();
        int[] cells = place(cost);
        if (cells.length == 0) {
            return Network.empty();
        }
        int[] labels = landmasses();
        Map<Integer, Integer> compact = new HashMap<>();
        for (int k : new TreeSet<>(Arrays.stream(cells).map(i -> labels[i]).boxed().toList())) {
            compact.put(k, compact.size());
        }
        for (int i = 0; i < cells.length; i++) {
            nodes.add(new Node(i, g.x[cells[i]], g.z[cells[i]], compact.get(labels[cells[i]])));
        }
        int masses = compact.size();
        List<Node> junctions = List.copyOf(nodes);
        List<Planned> chosen = plan(cost, cells, junctions, masses);
        double[] trackCost = new double[slope.length];
        for (int i = 0; i < slope.length; i++) {
            trackCost[i] = 1 + c.roadTrackGradeWeight * slope[i] + (land[i] ? 0 : 1000);
        }
        Search search = new Search(cost), tracks = new Search(trackCost);
        Dsu joined = new Dsu(cells.length);
        for (Planned p : chosen) {
            int[] path = search.path(cells[p.i()], cells[p.j()]);
            if (path.length >= 2) {
                lay(path, p.i(), p.j(), p.inTree(), p.passage(), "paved", null);
                joined.union(p.i(), p.j());
            }
        }
        tracks(tracks, labels, junctions);
        TreeSet<Integer> roots = new TreeSet<>();
        for (int i = 0; i < cells.length; i++) {
            roots.add(joined.find(i));
        }
        return new Network(nodes, pieces, routes, roots.size(), masses);
    }

    // ---------- terrain ----------

    private double[] slope() {
        double[] out = new double[height.length];
        for (int i = 0; i < out.length; i++) {
            out[i] = GoMath.hypot(gradient(i, 3, 4), gradient(i, 1, 6));
        }
        return out;
    }

    private double gradient(int i, int low, int high) {
        int a = g.next[i * 8 + low], b = g.next[i * 8 + high];
        return ((b < 0 ? height[i] : height[b]) - (a < 0 ? height[i] : height[a]))
                / (g.spacing * (a < 0 || b < 0 ? 1 : 2));
    }

    private double[] cost() {
        double[] out = new double[slope.length];
        // Smooth random detours: waves over the ball, seamless.
        GoRand rng = GoRand.of(c.roadSeed, 0x5EED);
        int waves = 24;
        double[][] w = new double[waves][];
        for (int k = 0; k < waves; k++) {
            double up = rng.float64() * 2 - 1, turn = rng.float64() * 2 * Math.PI, flat = Math.sqrt(1 - up * up);
            double f = g.planet.radius() * 2 * Math.PI / (CELL * (12 + 18 * rng.float64()));
            w[k] = new double[] { up * f, flat * Math.cos(turn) * f, flat * Math.sin(turn) * f,
                    rng.float64() * 2 * Math.PI };
        }
        for (int i = 0; i < out.length; i++) {
            double v = 1 + c.roadGradeWeight * slope[i];
            if (slope[i] > c.roadMaxGrade) {
                v *= 6;
            }
            if (!land[i]) {
                v += c.roadWaterCost;
            }
            double wander = 0;
            for (double[] k : w) {
                wander += Math.sin(g.at[i][0] * k[0] + g.at[i][1] * k[1] + g.at[i][2] * k[2] + k[3]);
            }
            out[i] = Math.max(v + c.roadWander * Math.clamp(wander / Math.sqrt(waves), -1, 1), 0.05);
        }
        return out;
    }

    private int[] landmasses() {
        int[] labels = new int[land.length];
        Arrays.fill(labels, -1);
        int next = 0;
        for (int i = 0; i < land.length; i++) {
            if (!land[i] || labels[i] >= 0) {
                continue;
            }
            labels[i] = next;
            ArrayDeque<Integer> queue = new ArrayDeque<>(List.of(i));
            while (!queue.isEmpty()) {
                int cur = queue.poll();
                for (int k = 0; k < 8; k++) {
                    int nb = g.next[cur * 8 + k];
                    if (nb >= 0 && land[nb] && labels[nb] < 0) {
                        labels[nb] = next;
                        queue.add(nb);
                    }
                }
            }
            next++;
        }
        return labels;
    }

    // ---------- plan ----------

    private int[] landCells(long stream) {
        int[] out = java.util.stream.IntStream.range(0, land.length).filter(i -> land[i]).toArray();
        GoRand rng = GoRand.of(c.roadSeed, stream);
        for (int i = out.length - 1; i > 0; i--) {
            int j = rng.intN(i + 1);
            int t = out[i];
            out[i] = out[j];
            out[j] = t;
        }
        return out;
    }

    private int[] place(double[] cost) {
        int[] cands = landCells(0);
        if (cands.length == 0) {
            return cands;
        }
        double ceiling = RoadRouter.quantile(Arrays.stream(cands).mapToDouble(i -> cost[i]).toArray(), 0.65);
        List<Integer> chosen = new ArrayList<>();
        for (double pass : new double[] { ceiling, Double.POSITIVE_INFINITY }) {
            for (int cand : cands) {
                if (cost[cand] > pass || nearer(cand, chosen, c.roadSpacing)) {
                    continue;
                }
                int best = cand;
                for (int a = 0; a < 8; a++) {
                    int one = g.next[cand * 8 + a];
                    for (int b = 0; b < 8 && one >= 0; b++) {
                        int two = g.next[one * 8 + b];
                        best = land[one] && cost[one] < cost[best] ? one : best;
                        best = two >= 0 && land[two] && cost[two] < cost[best] ? two : best;
                    }
                }
                chosen.add(best);
            }
            if (!chosen.isEmpty()) {
                break;
            }
        }
        return chosen.stream().mapToInt(Integer::intValue).toArray();
    }

    private boolean nearer(int cell, List<Integer> than, double blocks) {
        for (int o : than) {
            if (g.distance(cell, o) < blocks) {
                return true;
            }
        }
        return false;
    }

    /** Cells along the great circle, ends included. */
    private int[] straight(int a, int b, int samples) {
        int[] out = new int[samples];
        double[] p = g.at[a], q = g.at[b];
        for (int i = 0; i < samples; i++) {
            double t = (double) i / (samples - 1);
            double x = p[0] + (q[0] - p[0]) * t, y = p[1] + (q[1] - p[1]) * t, z = p[2] + (q[2] - p[2]) * t;
            double l = Math.sqrt(x * x + y * y + z * z);
            out[i] = l < 1e-9 ? a : g.cell(new double[] { x / l, y / l, z / l });
        }
        return out;
    }

    private double straightCost(double[] cost, int a, int b) {
        double sum = 0;
        int[] on = straight(a, b, 24);
        for (int i : on) {
            sum += cost[i];
        }
        return sum / on.length * Math.max(g.distance(a, b), 1);
    }

    private double straightWater(int a, int b) {
        int[] on = straight(a, b, 64);
        double step = g.distance(a, b) / (on.length - 1), run = 0, longest = 0;
        for (int i : on) {
            run = land[i] ? 0 : run + step;
            longest = Math.max(longest, run);
        }
        return longest;
    }

    private List<Planned> plan(double[] cost, int[] cells, List<Node> junctions, int masses) {
        List<Planned> out = new ArrayList<>();
        for (int mass = 0; mass < masses; mass++) {
            List<Edge> edges = new ArrayList<>();
            for (Node a : junctions) {
                for (Node b : junctions) {
                    if (a.landmass() == mass && b.landmass() == mass && a.index() < b.index()) {
                        edges.add(new Edge(straightCost(cost, cells[a.index()], cells[b.index()]), a.index(), b.index()));
                    }
                }
            }
            RoadRouter.sortEdges(edges);
            Dsu d = new Dsu(cells.length);
            List<Edge> rest = new ArrayList<>();
            int tree = 0;
            for (Edge e : edges) {
                if (d.union(e.i(), e.j())) {
                    out.add(new Planned(e.i(), e.j(), true, false));
                    tree++;
                } else {
                    rest.add(e);
                }
            }
            int extra = (int) Math.rint(tree * Math.max(0, c.roadLoops));
            rest.stream().limit(extra).forEach(e -> out.add(new Planned(e.i(), e.j(), false, false)));
        }
        out.addAll(RoadRouter.planCrossings(c, junctions, masses, (i, j) -> straightCost(cost, cells[i], cells[j]),
                (i, j) -> straightWater(cells[i], cells[j]), (a, b) -> g.planet.distance(middle(cells, a),
                        middle(cells, b)) < c.roadSpacing));
        return out;
    }

    private double[] middle(int[] cells, Edge e) {
        double[] p = g.at[cells[e.i()]], q = g.at[cells[e.j()]];
        double x = p[0] + q[0], y = p[1] + q[1], z = p[2] + q[2], l = Math.max(1e-9, Math.sqrt(x * x + y * y + z * z));
        return new double[] { x / l, y / l, z / l };
    }

    // ---------- routes ----------

    /** Least-cost paths over one cost field; arrays kept between searches. */
    private final class Search {

        private final double[] cost, best;
        private final int[] came, seen, done;
        private final double cheapest;
        private int run;

        Search(double[] cost) {
            this.cost = cost;
            best = new double[cost.length];
            came = new int[cost.length];
            seen = new int[cost.length];
            done = new int[cost.length];
            // Straight-line blocks against lattice steps: faces are stretched by up to a third towards their corners.
            cheapest = Arrays.stream(cost).min().orElse(0) * 0.7;
        }

        private record Entry(double f, int cell) implements Comparable<Entry> {
            @Override
            public int compareTo(Entry o) {
                return f != o.f ? Double.compare(f, o.f) : Integer.compare(cell, o.cell);
            }
        }

        int[] path(int from, int to) {
            run++;
            PriorityQueue<Entry> q = new PriorityQueue<>();
            best[from] = 0;
            came[from] = -1;
            seen[from] = run;
            q.add(new Entry(0, from));
            while (!q.isEmpty()) {
                int cur = q.poll().cell;
                if (done[cur] == run) {
                    continue;
                }
                done[cur] = run;
                if (cur == to) {
                    List<Integer> path = new ArrayList<>();
                    for (int i = to; i >= 0; i = came[i]) {
                        path.add(i);
                    }
                    Collections.reverse(path);
                    return path.stream().mapToInt(Integer::intValue).toArray();
                }
                for (int k = 0; k < 8; k++) {
                    int nb = g.next[cur * 8 + k];
                    if (nb < 0 || done[nb] == run) {
                        continue;
                    }
                    double step = AROUND[k][0] != 0 && AROUND[k][1] != 0 ? Math.sqrt(2) : 1;
                    double t = best[cur] + 0.5 * (cost[cur] + cost[nb]) * step * g.spacing;
                    if (seen[nb] != run || t < best[nb]) {
                        seen[nb] = run;
                        best[nb] = t;
                        came[nb] = cur;
                        q.add(new Entry(t + g.distance(nb, to) * cheapest, nb));
                    }
                }
            }
            return new int[0];
        }
    }

    /**
     * Cuts a path at cube edges and draws its pieces.
     *
     * @param startAt where a track leaves its road, null = first cell
     * @return the whole road's figures, {@link Link#points} = none
     */
    private Link lay(int[] path, int from, int to, boolean inTree, boolean passage, String kind,
            double @Nullable [] startAt) {
        Link route = measure(path);
        route.a = from;
        route.b = to;
        route.inTree = inTree;
        route.passage = passage;
        route.kind = kind;
        route.points = new double[0][];
        routes.add(route);
        List<double[]> run = new ArrayList<>();
        run.add(startAt != null ? startAt : new double[] { g.x[path[0]], g.z[path[0]] });
        int start = from;
        boolean[] straight = { false, false };
        for (int i = 1; i < path.length; i++) {
            int a = path[i - 1], b = path[i];
            if (g.face(a) == g.face(b)) {
                run.add(new double[] { g.x[b], g.z[b] });
                continue;
            }
            // Nearer to the edge than the piece over it reaches: that takes the cell's place.
            if (run.size() > 1) {
                run.removeLast();
            }
            boolean[] forth = { false };
            Seam s = seam(a, b, route, forth);
            int here = forth[0] ? s.here : s.there, there = forth[0] ? s.there : s.here;
            straight[1] = true;
            draw(run, start, here, route, straight);
            run = new ArrayList<>();
            run.add(new double[] { nodes.get(there).x(), nodes.get(there).z() });
            start = there;
            straight = new boolean[] { true, false };
        }
        if (run.size() == 1) {
            int end = path[path.length - 1];
            run.add(new double[] { g.x[end], g.z[end] });
        }
        draw(run, start, to, route, straight);
        return route;
    }

    /** One run on a face; {@code straight}: whether its start / end is at a piece over an edge. */
    private void draw(List<double[]> run, int from, int to, Link route, boolean[] straight) {
        double radius = c.roadCornerRadius * (route.kind.equals("track") ? 0.45 : 1);
        List<double[]> pts = new ArrayList<>(run);
        if (straight[1]) {
            pts.add(new double[] { nodes.get(to).x(), nodes.get(to).z() });
        }
        if (pts.size() < 2 || pts.size() == 2 && Arrays.equals(pts.get(0), pts.get(1))) {
            return;
        }
        pts = RoadRouter.simplify(pts, Math.max(g.spacing * 0.45, radius * 0.55));
        if (straight[0]) {
            pts.add(1, approach(pts.getFirst(), pts.get(1)));
        }
        if (straight[1]) {
            pts.add(pts.size() - 1, approach(pts.getLast(), pts.get(pts.size() - 2)));
        }
        piece(RoadRouter.fillet(pts, radius, c.roadCurveQuality), from, to, route);
    }

    /** A little inwards of a seam piece's end, square to the edge it stands at; half way at most to the next point. */
    private double[] approach(double[] end, double[] next) {
        int f = g.face(g.cell(end[0], end[1]));
        int[] o = g.planet.faceOrigin(f);
        double n = g.planet.faceSize(), x = end[0] - o[0], z = end[1] - o[1];
        double by = Math.min(APPROACH, GoMath.hypot(next[0] - end[0], next[1] - end[1]) / 2);
        double least = Math.min(Math.min(x, n - x), Math.min(z, n - z));
        return least == x ? new double[] { end[0] + by, end[1] } : least == n - x ? new double[] { end[0] - by, end[1] }
                : least == z ? new double[] { end[0], end[1] + by } : new double[] { end[0], end[1] - by };
    }

    private Link piece(List<double[]> pts, int from, int to, Link route) {
        Link l = new Link();
        l.a = from;
        l.b = to;
        l.points = pts.toArray(double[][]::new);
        l.length = RoadRouter.polylineLength(l.points);
        l.inTree = route.inTree;
        l.passage = route.passage;
        l.kind = route.kind;
        l.routeLength = Math.max(1, route.length);
        pieces.add(l);
        return l;
    }

    /** The piece that takes a route from cell {@code a} over the edge to {@code b}; {@code forth}: a lies on its near face. */
    private Seam seam(int a, int b, Link route, boolean[] forth) {
        PlanetShape p = g.planet;
        int[] o = p.faceOrigin(g.face(a));
        double n = p.faceSize(), x = g.x[a] - o[0], z = g.z[a] - o[1], half = g.spacing / 2;
        // The edge cell a stands at whose far side is b's face; next to a corner it stands at two.
        double[] m = null, out = null;
        for (int[] d : new int[][] { { 1, 0 }, { -1, 0 }, { 0, 1 }, { 0, -1 } }) {
            double[] real = p.real(g.x[a] + d[0] * g.spacing, g.z[a] + d[1] * g.spacing);
            if (real != null && g.face(g.cell(real[0], real[1])) == g.face(b)) {
                m = new double[] { Math.rint(g.x[a] + d[0] * half), Math.rint(g.z[a] + d[1] * half) };
                out = new double[] { d[0], d[1] };
            }
        }
        if (m == null) {
            throw new IllegalStateException("cells " + a + " and " + b + " share no edge: " + x + ", " + z + " of " + n);
        }
        double[] at = p.direction(m[0] - out[0], m[1] - out[1]);
        for (Seam s : seams) {
            boolean same = s.faceHere == g.face(a) && s.faceThere == g.face(b);
            if ((same || s.faceHere == g.face(b) && s.faceThere == g.face(a)) && p.distance(s.at, at) < SHARED) {
                forth[0] = same;
                return s;
            }
        }
        double[] in = { m[0] - out[0] * SEAM_REACH, m[1] - out[1] * SEAM_REACH };
        double[] past = { m[0] + out[0] * SEAM_REACH, m[1] + out[1] * SEAM_REACH };
        // Quarter turn and shift, from three points past the edge.
        double[] p0 = p.real(past[0], past[1]), px = p.real(past[0] + Math.abs(out[1]) + out[0], past[1]);
        double[] pz = p.real(past[0], past[1] + Math.abs(out[0]) + out[1]);
        double sx = Math.abs(out[1]) + out[0], sz = Math.abs(out[0]) + out[1];
        int[] t = { (int) Math.rint((px[0] - p0[0]) / sx), (int) Math.rint((pz[0] - p0[0]) / sz),
                (int) Math.rint((px[1] - p0[1]) / sx), (int) Math.rint((pz[1] - p0[1]) / sz), 0, 0 };
        t[4] = (int) Math.rint(p0[0] - t[0] * past[0] - t[1] * past[1]);
        t[5] = (int) Math.rint(p0[1] - t[2] * past[0] - t[3] * past[1]);
        int here = nodes.size(), there = here + 1;
        nodes.add(new Node(here, in[0], in[1], -1));
        nodes.add(new Node(there, Math.rint(p0[0]), Math.rint(p0[1]), -1));
        piece(List.of(in, past), here, there, route).seam = t;
        Seam s = new Seam(here, there, g.face(a), g.face(b), at);
        seams.add(s);
        forth[0] = true;
        return s;
    }

    private Link measure(int[] path) {
        Link l = new Link();
        double run = 0;
        for (int k = 1; k < path.length; k++) {
            int a = path[k - 1], b = path[k];
            double seg = g.distance(a, b), dh = height[b] - height[a];
            l.length += seg;
            l.climb += Math.max(0, dh);
            l.maxGrade = Math.max(l.maxGrade, Math.abs(dh) / Math.max(seg, 1e-9));
            run = land[b] ? 0 : run + seg;
            l.waterLength += land[b] ? 0 : seg;
            l.longestBridge = Math.max(l.longestBridge, run);
        }
        return l;
    }

    /** As the flat router's: nearest first, off the network as it stands, never over water. */
    private void tracks(Search search, int[] labels, List<Node> junctions) {
        double spacing = c.roadTrackSpacing;
        if (spacing <= 0 || pieces.isEmpty()) {
            return;
        }
        // Cells a road passes, and a point of it there.
        Map<Integer, double[]> anchors = new HashMap<>();
        int counted = anchor(anchors, 0);
        List<Integer> placed = new ArrayList<>();
        for (Node nd : junctions) {
            placed.add(g.cell(nd.x(), nd.z()));
        }
        record Pick(double far, int cell) {}
        List<Pick> picks = new ArrayList<>();
        for (int cell : landCells(0x7A6B)) {
            double far = Double.POSITIVE_INFINITY;
            for (int a : anchors.keySet()) {
                far = Math.min(far, g.distance(cell, a));
            }
            if (far >= spacing) {
                picks.add(new Pick(far, cell));
            }
        }
        picks.sort((p, q) -> p.far != q.far ? Double.compare(p.far, q.far) : Integer.compare(p.cell, q.cell));
        for (Pick p : picks) {
            if (nearer(p.cell, placed, spacing)) {
                continue;
            }
            int from = -1;
            double far = Double.POSITIVE_INFINITY;
            for (int a : anchors.keySet()) {
                double d = labels[a] == labels[p.cell] ? g.distance(a, p.cell) : Double.POSITIVE_INFINITY;
                if (d < far || d == far && d < Double.POSITIVE_INFINITY && a < from) {
                    far = d;
                    from = a;
                }
            }
            // The way there is no shorter than the straight line.
            if (from < 0 || c.roadTrackMaxLength > 0 && far > c.roadTrackMaxLength) {
                continue;
            }
            int[] path = search.path(from, p.cell);
            if (path.length < 2 || c.roadTrackMaxLength > 0 && measure(path).length > c.roadTrackMaxLength) {
                continue;
            }
            lay(path, -1, -1, false, false, "track", anchors.get(from));
            placed.add(p.cell);
            counted = anchor(anchors, counted);
        }
    }

    /** Adds the pieces from {@code first} on; those over edges have no place to leave from. */
    private int anchor(Map<Integer, double[]> anchors, int first) {
        for (int i = first; i < pieces.size(); i++) {
            Link l = pieces.get(i);
            for (int k = 1; k < l.points.length && l.seam == null; k++) {
                double[] a = l.points[k - 1], b = l.points[k];
                int steps = Math.max(1, (int) (GoMath.hypot(b[0] - a[0], b[1] - a[1]) / (g.spacing / 2)));
                for (int s = 0; s <= steps; s++) {
                    double[] at = { a[0] + (b[0] - a[0]) * s / steps, a[1] + (b[1] - a[1]) * s / steps };
                    anchors.putIfAbsent(g.cell(at[0], at[1]), at);
                }
            }
        }
        return pieces.size();
    }
}
