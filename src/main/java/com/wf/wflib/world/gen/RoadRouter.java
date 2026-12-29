package com.wf.wflib.world.gen;

import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import com.wf.wflib.world.api.Dj;
import com.wf.wflib.world.api.GoFmt;

/** Go roads.go: network over an evaluated terrain grid (row-major, x along columns, z along rows). */
public final class RoadRouter {

    private RoadRouter() {}

    /** Routing lattice cap per axis; A* is the one expensive step. */
    static final int ROUTE_GRID = 128;

    public record Node(int index, double x, double z, int landmass) {}

    public static final class Link {
        public int a, b;
        public double[][] points;
        public double length, waterLength, longestBridge, maxGrade, climb;
        public boolean inTree, passage;
        public String kind;
        /** Planet: {@link com.wf.wflib.world.road.RoadNetwork.Seam} of a piece over a cube edge. */
        public int[] seam;
        /** Planet: length of the road this piece was cut from; 0 = a whole road. */
        double routeLength;
    }

    public static final class Network {
        public final List<Node> nodes;
        public final List<Link> links;
        public final int components;
        public final int landmasses;
        /** Whole roads with their figures; == {@link #links} unless those are pieces cut at cube edges. */
        final List<Link> routes;

        Network(List<Node> nodes, List<Link> links, int components, int landmasses) {
            this.nodes = nodes;
            this.links = links;
            this.components = components;
            this.landmasses = landmasses;
            this.routes = links;
        }

        Network(List<Node> nodes, List<Link> pieces, List<Link> routes, int components, int landmasses) {
            this.nodes = nodes;
            this.links = pieces;
            this.components = components;
            this.landmasses = landmasses;
            this.routes = routes;
        }

        static Network empty() {
            return new Network(List.of(), List.of(), 1, 1);
        }

        private double sum(String kind) {
            double t = 0.0;
            for (Link l : routes) {
                if (kind == null || l.kind.equals(kind)) {
                    t += l.length;
                }
            }
            return t;
        }

        double waterLength() {
            double t = 0.0;
            for (Link l : routes) {
                t += l.waterLength;
            }
            return t;
        }

        double longestBridge() {
            double m = 0.0;
            for (Link l : routes) {
                m = Math.max(m, l.longestBridge);
            }
            return m;
        }

        double maxGrade() {
            double m = 0.0;
            for (Link l : routes) {
                m = Math.max(m, l.maxGrade);
            }
            return m;
        }

        List<Link> of(String kind) {
            return routes.stream().filter(l -> l.kind.equals(kind)).toList();
        }

        List<Link> crossings() {
            return routes.stream().filter(l -> l.passage).toList();
        }

        /** "a-b" (a < b) -> passages; sorted. */
        Map<String, Integer> crossingsByPair() {
            TreeMap<Long, Integer> out = new TreeMap<>();
            for (Link l : crossings()) {
                if (l.b < 0) {
                    continue;
                }
                int a = nodes.get(l.a).landmass, b = nodes.get(l.b).landmass;
                out.merge(((long) Math.min(a, b) << 32) | Math.max(a, b), 1, Integer::sum);
            }
            Map<String, Integer> m = new java.util.LinkedHashMap<>();
            out.forEach((k, v) -> m.put((k >> 32) + "-" + (int) (long) k, v));
            return m;
        }

        public List<String> summary() {
            List<Link> paved = of("paved"), tracks = of("track");
            int loops = 0;
            for (Link l : paved) {
                if (!l.inTree) {
                    loops++;
                }
            }
            Map<String, Integer> pairs = crossingsByPair();
            String passages = pairs.isEmpty() ? "none" : String.join(", ", pairs.entrySet().stream()
                    .map(e -> e.getKey() + ": " + e.getValue()).toList());
            String conn = "connected components " + components + (components != 1 ? "  <- SHOULD BE 1" : "");
            return List.of(
                    String.format("%d junctions across %d landmass(es), %d paved links (%d of them redundancy loops)",
                            nodes.size(), landmasses, paved.size(), loops),
                    String.format("%d unpaved tracks", tracks.size()),
                    String.format("%s blocks paved + %s blocks track, %s over water", comma(sum("paved")),
                            comma(sum("track")), comma(waterLength())),
                    String.format("%d sea passages (longest span %s blocks) — per landmass pair: %s",
                            crossings().size(), comma(longestBridge()), passages),
                    "steepest grade on the network " + ratio(maxGrade()),
                    conn);
        }

        /** roads.json: full record, measured on the routing grid. */
        public JsonObject json(int seaLevel) {
            JsonArray junctions = new JsonArray(), ls = new JsonArray();
            for (Node nd : nodes) {
                junctions.add(Dj.obj("index", nd.index, "x", round(nd.x), "z", round(nd.z), "landmass", nd.landmass));
            }
            for (Link l : links) {
                JsonArray pts = new JsonArray();
                for (double[] p : l.points) {
                    JsonArray xy = new JsonArray();
                    xy.add(round(p[0]));
                    xy.add(round(p[1]));
                    pts.add(xy);
                }
                JsonObject e = Dj.obj("from", l.a, "kind", l.kind, "loop", !l.inTree, "sea_passage", l.passage,
                        "length", round(l.length), "water_length", round(l.waterLength), "longest_bridge",
                        round(l.longestBridge), "max_grade", round4(l.maxGrade), "climb", round(l.climb), "points",
                        pts);
                e.add("to", l.b >= 0 ? new com.google.gson.JsonPrimitive(l.b) : JsonNull.INSTANCE);
                ls.add(e);
            }
            JsonObject pairs = new JsonObject();
            crossingsByPair().forEach(pairs::addProperty);
            JsonObject stats = Dj.obj("landmasses", landmasses, "junctions", nodes.size(), "paved_links",
                    of("paved").size(), "tracks", of("track").size(), "paved_length", round(sum("paved")),
                    "track_length", round(sum("track")), "total_length", round(sum(null)), "water_length",
                    round(waterLength()), "longest_bridge", round(longestBridge()), "sea_passages",
                    crossings().size(), "passages_by_landmass_pair", pairs, "max_grade", round4(maxGrade()),
                    "components", components);
            return Dj.obj("sea_level", seaLevel, "junctions", junctions, "links", ls, "stats", stats);
        }

        /** wflib road_network entry: XZ geometry only; from/to on paved links only; points flattened. */
        public JsonObject datapackJson(String dimension, int seaLevel) {
            JsonArray junctions = new JsonArray(), ls = new JsonArray();
            for (Node nd : nodes) {
                junctions.add(Dj.obj("x", round(nd.x), "z", round(nd.z), "landmass", nd.landmass));
            }
            for (Link l : links) {
                JsonObject e = Dj.obj("kind", l.kind);
                if (l.kind.equals("paved") || l.routeLength > 0) {
                    if (l.a >= 0) {
                        e.addProperty("from", l.a);
                    }
                    if (l.b >= 0) {
                        e.addProperty("to", l.b);
                    }
                }
                e.addProperty("loop", !l.inTree);
                e.addProperty("sea_passage", l.passage);
                if (l.routeLength > 0) {
                    e.addProperty("route_length", round(l.routeLength));
                }
                if (l.seam != null) {
                    JsonArray seam = new JsonArray();
                    for (int v : l.seam) {
                        seam.add(v);
                    }
                    e.add("seam", seam);
                }
                JsonArray flat = new JsonArray();
                for (double[] p : l.points) {
                    flat.add(round(p[0]));
                    flat.add(round(p[1]));
                }
                e.add("points", flat);
                ls.add(e);
            }
            return Dj.obj("dimension", dimension, "sea_level", seaLevel, "junctions", junctions, "links", ls);
        }
    }

    static long round(double v) {
        return (long) Math.rint(v);
    }

    static double round4(double v) {
        return Math.rint(v * 1e4) / 1e4;
    }

    static String ratio(double g) {
        return g < 1e-4 ? "flat" : "1:" + GoFmt.f(1.0 / g, 0);
    }

    /** roads.go comma: on |v|, sign re-added unless "0". */
    static String comma(double v) {
        String s = GoFmt.f(Math.abs(v), 0);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            if (i > 0 && (s.length() - i) % 3 == 0) {
                out.append(',');
            }
            out.append(s.charAt(i));
        }
        return v < 0 && !s.equals("0") ? "-" + out : out.toString();
    }

    private record Grid(int rows, int cols, double[] v) {
        double at(int r, int c) {
            return v[r * cols + c];
        }
    }

    private record BGrid(int rows, int cols, boolean[] v) {
        boolean at(int r, int c) {
            return v[r * cols + c];
        }
    }

    private record Cell(int r, int c) {}

    private static double grad(int n, int i, java.util.function.IntToDoubleFunction get, double spacing) {
        if (n < 2) {
            return 0;
        }
        if (i == 0) {
            return (get.applyAsDouble(1) - get.applyAsDouble(0)) / spacing;
        }
        if (i == n - 1) {
            return (get.applyAsDouble(n - 1) - get.applyAsDouble(n - 2)) / spacing;
        }
        return (get.applyAsDouble(i + 1) - get.applyAsDouble(i - 1)) / (2 * spacing);
    }

    /** |numpy.gradient(height, spacing)|. */
    private static double[] slope(Grid h, double spacing) {
        double[] out = new double[h.v.length];
        for (int r = 0; r < h.rows; r++) {
            for (int c = 0; c < h.cols; c++) {
                final int rr = r, cc = c;
                double gz = grad(h.rows, r, k -> h.at(k, cc), spacing);
                double gx = grad(h.cols, c, k -> h.at(rr, k), spacing);
                out[r * h.cols + c] = GoMath.hypot(gx, gz);
            }
        }
        return out;
    }

    /** Bilinear resize: coarse random grid -> smooth field. */
    private static double[] upsample(double[][] a, int rows, int cols) {
        int ar = a.length, ac = a[0].length;
        double[] out = new double[rows * cols];
        for (int r = 0; r < rows; r++) {
            double fr = rows == 1 ? 0 : (double) r * (ar - 1) / (rows - 1);
            int r0 = (int) Math.floor(fr);
            int r1 = Math.min(r0 + 1, ar - 1);
            double tr = fr - r0;
            for (int c = 0; c < cols; c++) {
                double fc = cols == 1 ? 0 : (double) c * (ac - 1) / (cols - 1);
                int c0 = (int) Math.floor(fc);
                int c1 = Math.min(c0 + 1, ac - 1);
                double tc = fc - c0;
                double top = a[r0][c0] * (1 - tc) + a[r0][c1] * tc;
                double bot = a[r1][c0] * (1 - tc) + a[r1][c1] * tc;
                out[r * cols + c] = top * (1 - tr) + bot * tr;
            }
        }
        return out;
    }

    /** Perturbs cost, not geometry: routes stay least-cost over real terrain. */
    private static double[] wander(WfConfig c, int rows, int cols) {
        if (c.roadWander <= 0) {
            return new double[rows * cols];
        }
        GoRand rng = GoRand.of(c.roadSeed, 0x5EED);
        int coarse = Math.max(4, Math.min(rows, cols) / 10);
        double[][] f = new double[coarse][coarse];
        for (int i = 0; i < coarse; i++) {
            for (int j = 0; j < coarse; j++) {
                f[i][j] = rng.float64() * 2 - 1;
            }
        }
        double[] out = upsample(f, rows, cols);
        for (int i = 0; i < out.length; i++) {
            out[i] *= c.roadWander;
        }
        return out;
    }

    private static Grid costField(WfConfig c, Grid h, BGrid land, double spacing) {
        double[] s = slope(h, spacing);
        double[] w = wander(c, h.rows, h.cols);
        double[] out = new double[s.length];
        for (int i = 0; i < s.length; i++) {
            double v = 1 + c.roadGradeWeight * s[i];
            // Past the design grade: detour hard, but finite so a route always exists.
            if (s[i] > c.roadMaxGrade) {
                v *= 6;
            }
            if (!land.v[i]) {
                v += c.roadWaterCost;
            }
            out[i] = Math.max(v + w[i], 0.05);
        }
        return new Grid(h.rows, h.cols, out);
    }

    private static void shuffle(GoRand rng, List<Cell> cells) {
        for (int i = cells.size() - 1; i > 0; i--) {
            int j = rng.intN(i + 1);
            Cell t = cells.get(i);
            cells.set(i, cells.get(j));
            cells.set(j, t);
        }
    }

    private static List<Cell> landCells(BGrid land) {
        List<Cell> out = new ArrayList<>();
        for (int r = 0; r < land.rows; r++) {
            for (int c = 0; c < land.cols; c++) {
                if (land.at(r, c)) {
                    out.add(new Cell(r, c));
                }
            }
        }
        return out;
    }

    /** numpy linear-interpolation quantile. */
    static double quantile(double[] v, double q) {
        double[] s = v.clone();
        Arrays.sort(s);
        double pos = q * (s.length - 1);
        int lo = (int) Math.floor(pos);
        int hi = Math.min(lo + 1, s.length - 1);
        return s[lo] + (s[hi] - s[lo]) * (pos - lo);
    }

    /** Dart-throwing on land, then settle onto the cheapest nearby land cell. */
    private static List<Cell> placeNodes(WfConfig c, double[] gx, double[] gz, Grid cost, BGrid land) {
        List<Cell> cands = landCells(land);
        if (cands.isEmpty()) {
            return List.of();
        }
        shuffle(GoRand.of(c.roadSeed, 0), cands);
        double[] landCost = new double[cands.size()];
        int k = 0;
        for (int i = 0; i < land.v.length; i++) {
            if (land.v[i]) {
                landCost[k++] = cost.v[i];
            }
        }
        double ceiling = quantile(landCost, 0.65);
        double spacing = Math.max(c.roadSpacing, 1);
        List<Cell> chosen = new ArrayList<>();
        List<double[]> picked = new ArrayList<>();
        for (double pass : new double[] { ceiling, Double.POSITIVE_INFINITY }) {
            for (Cell cd : cands) {
                if (cost.at(cd.r, cd.c) > pass) {
                    continue;
                }
                double x = gx[cd.c], z = gz[cd.r];
                boolean near = false;
                for (double[] p : picked) {
                    if ((x - p[0]) * (x - p[0]) + (z - p[1]) * (z - p[1]) < spacing * spacing) {
                        near = true;
                        break;
                    }
                }
                if (near) {
                    continue;
                }
                Cell s = settle(cost, land, cd, 2);
                chosen.add(s);
                picked.add(new double[] { gx[s.c], gz[s.r] });
            }
            if (!chosen.isEmpty()) {
                break;
            }
        }
        return chosen;
    }

    private static Cell settle(Grid cost, BGrid land, Cell at, int radius) {
        Cell best = at;
        double bestV = Double.POSITIVE_INFINITY;
        for (int r = Math.max(0, at.r - radius); r < Math.min(cost.rows, at.r + radius + 1); r++) {
            for (int c = Math.max(0, at.c - radius); c < Math.min(cost.cols, at.c + radius + 1); c++) {
                if (land.at(r, c) && cost.at(r, c) < bestV) {
                    best = new Cell(r, c);
                    bestV = cost.at(r, c);
                }
            }
        }
        return best;
    }

    /** Mean cost along the straight line times its length; ranks candidates only. */
    private static double straightCost(Grid cost, Cell a, Cell b, double spacing) {
        final int samples = 24;
        double sum = 0.0;
        for (int i = 0; i < samples; i++) {
            double t = (double) i / (samples - 1);
            int r = (int) (a.r + ((double) b.r - a.r) * t);
            int c = (int) (a.c + ((double) b.c - a.c) * t);
            sum += cost.at(r, c);
        }
        double dist = GoMath.hypot(b.r - a.r, b.c - a.c) * spacing;
        return sum / samples * Math.max(dist, 1);
    }

    private static final int[][] NEIGHBOURS;
    private static final double[] STEPS;

    static {
        List<int[]> n = new ArrayList<>();
        for (int dr = -1; dr <= 1; dr++) {
            for (int dc = -1; dc <= 1; dc++) {
                if (dr != 0 || dc != 0) {
                    n.add(new int[] { dr, dc });
                }
            }
        }
        NEIGHBOURS = n.toArray(int[][]::new);
        STEPS = new double[NEIGHBOURS.length];
        for (int i = 0; i < STEPS.length; i++) {
            STEPS[i] = GoMath.hypot(NEIGHBOURS[i][0], NEIGHBOURS[i][1]);
        }
    }

    /** Least-cost 8-connected path, trapezoidal step cost. */
    private static List<Cell> astar(Grid cost, Cell start, Cell goal, double spacing) {
        int rows = cost.rows, cols = cost.cols;
        int s = start.r * cols + start.c, g = goal.r * cols + goal.c;
        if (s == g) {
            return List.of(start);
        }
        double cheapest = Double.POSITIVE_INFINITY;
        for (double v : cost.v) {
            cheapest = Math.min(cheapest, v);
        }
        int n = rows * cols;
        double[] gs = new double[n];
        Arrays.fill(gs, Double.POSITIVE_INFINITY);
        int[] came = new int[n];
        Arrays.fill(came, -1);
        boolean[] done = new boolean[n];
        gs[s] = 0;
        PriorityQueue<double[]> q = new PriorityQueue<>((x, y) -> x[0] != y[0] ? Double.compare(x[0], y[0]) :
                Double.compare(x[1], y[1]));
        q.add(new double[] { 0, s });
        while (!q.isEmpty()) {
            int cur = (int) q.poll()[1];
            if (done[cur]) {
                continue;
            }
            if (cur == g) {
                break;
            }
            done[cur] = true;
            int r = cur / cols, c = cur % cols;
            double base = cost.v[cur];
            for (int k = 0; k < NEIGHBOURS.length; k++) {
                int nr = r + NEIGHBOURS[k][0], nc = c + NEIGHBOURS[k][1];
                if (nr < 0 || nr >= rows || nc < 0 || nc >= cols) {
                    continue;
                }
                int nx = nr * cols + nc;
                if (done[nx]) {
                    continue;
                }
                double t = gs[cur] + 0.5 * (base + cost.v[nx]) * STEPS[k] * spacing;
                if (t < gs[nx]) {
                    gs[nx] = t;
                    came[nx] = cur;
                    double h = GoMath.hypot(goal.r - nr, goal.c - nc) * spacing * cheapest;
                    q.add(new double[] { t + h, nx });
                }
            }
        }
        if (Double.isInfinite(gs[g])) {
            return List.of();
        }
        List<Cell> path = new ArrayList<>();
        for (int cur = g; cur != -1; cur = came[cur]) {
            path.add(new Cell(cur / cols, cur % cols));
        }
        java.util.Collections.reverse(path);
        return path;
    }

    /** Corners -> quadratic Bezier, cut clamped to 45% of each arm so the curve stays in the corridor. */
    static List<double[]> fillet(List<double[]> pts, double radius, int quality) {
        if (radius <= 0 || quality < 2 || pts.size() < 3) {
            return new ArrayList<>(pts);
        }
        List<double[]> out = new ArrayList<>();
        out.add(pts.getFirst());
        for (int i = 1; i < pts.size() - 1; i++) {
            double[] p = pts.get(i - 1), v = pts.get(i), n = pts.get(i + 1);
            double d1x = p[0] - v[0], d1z = p[1] - v[1];
            double d2x = n[0] - v[0], d2z = n[1] - v[1];
            double l1 = GoMath.hypot(d1x, d1z), l2 = GoMath.hypot(d2x, d2z);
            if (l1 < 1e-6 || l2 < 1e-6) {
                continue;
            }
            if ((d1x * d2x + d1z * d2z) / (l1 * l2) < -0.99) {
                out.add(v);
                continue;
            }
            double t = Math.min(radius, Math.min(0.45 * l1, 0.45 * l2));
            double ax = v[0] + d1x / l1 * t, az = v[1] + d1z / l1 * t;
            double bx = v[0] + d2x / l2 * t, bz = v[1] + d2z / l2 * t;
            for (int k = 0; k <= quality; k++) {
                double s = (double) k / quality;
                double u = 1 - s;
                out.add(new double[] { u * u * ax + 2 * u * s * v[0] + s * s * bx,
                        u * u * az + 2 * u * s * v[1] + s * s * bz });
            }
        }
        out.add(pts.getLast());
        return out;
    }

    static double polylineLength(double[][] pts) {
        double t = 0.0;
        for (int i = 1; i < pts.length; i++) {
            t += GoMath.hypot(pts[i][0] - pts[i - 1][0], pts[i][1] - pts[i - 1][1]);
        }
        return t;
    }

    /** Douglas-Peucker. */
    static List<double[]> simplify(List<double[]> pts, double eps) {
        if (pts.size() < 3) {
            return new ArrayList<>(pts);
        }
        boolean[] keep = new boolean[pts.size()];
        keep[0] = keep[pts.size() - 1] = true;
        List<int[]> stack = new ArrayList<>();
        stack.add(new int[] { 0, pts.size() - 1 });
        while (!stack.isEmpty()) {
            int[] top = stack.removeLast();
            int lo = top[0], hi = top[1];
            if (hi <= lo + 1) {
                continue;
            }
            double[] a = pts.get(lo), b = pts.get(hi);
            double dx = b[0] - a[0], dz = b[1] - a[1];
            double norm = GoMath.hypot(dx, dz);
            double worst = -1.0;
            int wi = -1;
            for (int i = lo + 1; i < hi; i++) {
                double[] p = pts.get(i);
                double d = norm < 1e-9 ? GoMath.hypot(p[0] - a[0], p[1] - a[1])
                        : Math.abs(dz * p[0] - dx * p[1] + b[0] * a[1] - b[1] * a[0]) / norm;
                if (d > worst) {
                    worst = d;
                    wi = i;
                }
            }
            if (worst > eps) {
                keep[wi] = true;
                stack.add(new int[] { lo, wi });
                stack.add(new int[] { wi, hi });
            }
        }
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i < keep.length; i++) {
            if (keep[i]) {
                out.add(pts.get(i));
            }
        }
        return out;
    }

    /** 8-connected flood fill (diagonal isthmus counts as joined); -1 water. */
    private static int[] labelLandmasses(BGrid land) {
        int[] labels = new int[land.v.length];
        Arrays.fill(labels, -1);
        int next = 0;
        for (int r0 = 0; r0 < land.rows; r0++) {
            for (int c0 = 0; c0 < land.cols; c0++) {
                if (!land.at(r0, c0) || labels[r0 * land.cols + c0] != -1) {
                    continue;
                }
                labels[r0 * land.cols + c0] = next;
                java.util.ArrayDeque<Cell> queue = new java.util.ArrayDeque<>();
                queue.add(new Cell(r0, c0));
                while (!queue.isEmpty()) {
                    Cell cur = queue.poll();
                    for (int[] nb : NEIGHBOURS) {
                        int nr = cur.r + nb[0], nc = cur.c + nb[1];
                        if (nr >= 0 && nr < land.rows && nc >= 0 && nc < land.cols && land.at(nr, nc) &&
                                labels[nr * land.cols + nc] == -1) {
                            labels[nr * land.cols + nc] = next;
                            queue.add(new Cell(nr, nc));
                        }
                    }
                }
                next++;
            }
        }
        return labels;
    }

    static final class Dsu {
        final int[] d;

        Dsu(int n) {
            d = new int[n];
            for (int i = 0; i < n; i++) {
                d[i] = i;
            }
        }

        int find(int a) {
            while (d[a] != a) {
                d[a] = d[d[a]];
                a = d[a];
            }
            return a;
        }

        boolean union(int a, int b) {
            int ra = find(a), rb = find(b);
            if (ra == rb) {
                return false;
            }
            d[ra] = rb;
            return true;
        }
    }

    record Edge(double w, int i, int j) {}

    static void sortEdges(List<Edge> e) {
        e.sort((a, b) -> a.w != b.w ? Double.compare(a.w, b.w) : a.i != b.i ? Integer.compare(a.i, b.i) :
                Integer.compare(a.j, b.j));
    }

    record Planned(int i, int j, boolean inTree, boolean passage) {}

    /** axis: grid x (== z) coordinates; height, land row-major n^2. */
    public static Network build(WfConfig c, double[] axis, double[] height, boolean[] land) {
        if (!c.roads) {
            return Network.empty();
        }
        int n = axis.length;
        int step = Math.max(1, (int) Math.ceil((double) n / ROUTE_GRID));
        List<Double> axl = new ArrayList<>();
        for (int i = 0; i < n; i += step) {
            axl.add(axis[i]);
        }
        int m = axl.size();
        double[] ax = axl.stream().mapToDouble(Double::doubleValue).toArray();
        Grid gh = new Grid(m, m, new double[m * m]);
        BGrid gl = new BGrid(m, m, new boolean[m * m]);
        boolean any = false;
        for (int r = 0; r < m; r++) {
            for (int col = 0; col < m; col++) {
                gh.v[r * m + col] = height[r * step * n + col * step];
                gl.v[r * m + col] = land[r * step * n + col * step];
                any |= gl.v[r * m + col];
            }
        }
        if (m < 4 || !any) {
            return Network.empty();
        }
        double[] gx = ax, gz = ax;
        double spacing = Math.abs(gx[1] - gx[0]);
        Grid cost = costField(c, gh, gl, spacing);
        List<Cell> cells = placeNodes(c, gx, gz, cost, gl);
        if (cells.size() < 2) {
            List<Node> nodes = new ArrayList<>();
            for (int i = 0; i < cells.size(); i++) {
                nodes.add(new Node(i, gx[cells.get(i).c], gz[cells.get(i).r], 0));
            }
            return new Network(nodes, List.of(), Math.max(1, cells.size()), 1);
        }
        int[] labels = labelLandmasses(gl);
        TreeSet<Integer> raw = new TreeSet<>();
        for (Cell cl : cells) {
            raw.add(labels[cl.r * m + cl.c]);
        }
        Map<Integer, Integer> compact = new HashMap<>();
        for (int k : raw) {
            compact.put(k, compact.size());
        }
        List<Node> nodes = new ArrayList<>();
        for (int i = 0; i < cells.size(); i++) {
            Cell cl = cells.get(i);
            nodes.add(new Node(i, gx[cl.c], gz[cl.r], compact.get(labels[cl.r * m + cl.c])));
        }
        int masses = raw.size();
        List<Planned> chosen = new ArrayList<>();
        // Per landmass: the tree cannot "solve" a continent by hanging it off one sea crossing.
        for (int mass = 0; mass < masses; mass++) {
            List<Integer> members = new ArrayList<>();
            for (Node nd : nodes) {
                if (nd.landmass == mass) {
                    members.add(nd.index);
                }
            }
            if (members.size() < 2) {
                continue;
            }
            List<Edge> edges = new ArrayList<>();
            for (int a = 0; a < members.size(); a++) {
                for (int b = a + 1; b < members.size(); b++) {
                    int i = members.get(a), j = members.get(b);
                    edges.add(new Edge(straightCost(cost, cells.get(i), cells.get(j), spacing), i, j));
                }
            }
            sortEdges(edges);
            Dsu d = new Dsu(cells.size());
            List<Edge> tree = new ArrayList<>(), rest = new ArrayList<>();
            for (Edge e : edges) {
                (d.union(e.i, e.j) ? tree : rest).add(e);
            }
            for (Edge e : tree) {
                chosen.add(new Planned(e.i, e.j, true, false));
            }
            int extra = (int) Math.rint(tree.size() * Math.max(0, c.roadLoops));
            for (Edge e : rest.subList(0, Math.min(extra, rest.size()))) {
                chosen.add(new Planned(e.i, e.j, false, false));
            }
        }
        chosen.addAll(planCrossings(c, nodes, masses, (i, j) -> straightCost(cost, cells.get(i), cells.get(j),
                spacing), (i, j) -> straightWaterSpan(gl, cells.get(i), cells.get(j), spacing)));

        Router r = new Router(c, cost, cells, gx, gz, gh, gl, spacing);
        List<Link> links = new ArrayList<>();
        for (Planned p : chosen) {
            Link l = r.route(r.cost, p.i, p.j, p.inTree, "paved", null, null, null);
            if (l != null) {
                l.passage = p.passage;
                links.add(l);
            }
        }
        links.addAll(r.tracks(nodes, links, labels));
        // Tracks connect nothing: only paved links count.
        Dsu d = new Dsu(nodes.size());
        for (Link l : links) {
            if (l.a >= 0 && l.a < nodes.size() && l.b >= 0 && l.b < nodes.size()) {
                d.union(l.a, l.b);
            }
        }
        Set<Integer> roots = new HashSet<>();
        for (int i = 0; i < nodes.size(); i++) {
            roots.add(d.find(i));
        }
        return new Network(nodes, links, roots.size(), masses);
    }

    /** Longest unbroken water run on the straight line; errs toward keeping candidates. */
    private static double straightWaterSpan(BGrid land, Cell a, Cell b, double spacing) {
        final int samples = 64;
        double step = GoMath.hypot(b.r - a.r, b.c - a.c) * spacing / (samples - 1);
        double longest = 0.0, run = 0.0;
        for (int i = 0; i < samples; i++) {
            double t = (double) i / (samples - 1);
            int r = (int) (a.r + ((double) b.r - a.r) * t);
            int c = (int) (a.c + ((double) b.c - a.c) * t);
            run = !land.at(r, c) ? run + step : 0;
            longest = Math.max(longest, run);
        }
        return longest;
    }

    interface PairCost {
        double at(int i, int j);
    }

    /** Spanning tree over landmasses, then road_crossings disjoint passages per linked pair. */
    static List<Planned> planCrossings(WfConfig c, List<Node> nodes, int masses, PairCost straight,
            PairCost water) {
        return planCrossings(c, nodes, masses, straight, water, (a, b) -> {
            Node ai = nodes.get(a.i), aj = nodes.get(a.j), bi = nodes.get(b.i), bj = nodes.get(b.j);
            double x = (ai.x + aj.x) / 2 - (bi.x + bj.x) / 2, z = (ai.z + aj.z) / 2 - (bi.z + bj.z) / 2;
            return x * x + z * z < c.roadSpacing * c.roadSpacing;
        });
    }

    /** Whether two passages land in the same place. */
    interface Near {
        boolean test(Edge a, Edge b);
    }

    static List<Planned> planCrossings(WfConfig c, List<Node> nodes, int masses, PairCost straight,
            PairCost water, Near nearby) {
        if (masses < 2) {
            return List.of();
        }
        Map<Integer, List<Integer>> byMass = new HashMap<>();
        for (Node nd : nodes) {
            byMass.computeIfAbsent(nd.landmass, k -> new ArrayList<>()).add(nd.index);
        }
        double cap = c.roadMaxBridge;
        Map<Long, List<Edge>> options = new HashMap<>();
        List<int[]> pairs = new ArrayList<>();
        for (int ma = 0; ma < masses; ma++) {
            for (int mb = ma + 1; mb < masses; mb++) {
                List<Edge> opts = new ArrayList<>();
                for (int i : byMass.getOrDefault(ma, List.of())) {
                    for (int j : byMass.getOrDefault(mb, List.of())) {
                        opts.add(new Edge(straight.at(i, j), i, j));
                    }
                }
                sortEdges(opts);
                if (cap > 0) {
                    List<Edge> shortList = new ArrayList<>();
                    for (Edge o : opts) {
                        if (water.at(o.i, o.j) <= cap) {
                            shortList.add(o);
                        }
                    }
                    // Keep the cheapest regardless: an over-long bridge beats a stranded landmass.
                    if (shortList.isEmpty() && !opts.isEmpty()) {
                        shortList = opts.subList(0, 1);
                    }
                    opts = shortList;
                }
                if (!opts.isEmpty()) {
                    options.put(key(ma, mb), opts);
                    pairs.add(new int[] { ma, mb });
                }
            }
        }
        pairs.sort((x, y) -> Double.compare(options.get(key(x[0], x[1])).getFirst().w,
                options.get(key(y[0], y[1])).getFirst().w));
        Dsu d = new Dsu(masses);
        List<int[]> linked = new ArrayList<>();
        for (int[] p : pairs) {
            if (d.union(p[0], p[1])) {
                linked.add(p);
            }
        }
        int want = Math.max(1, c.roadCrossings);
        List<Planned> out = new ArrayList<>();
        for (int[] p : linked) {
            List<Edge> opts = options.get(key(p[0], p[1]));
            double cheapest = opts.getFirst().w;
            Set<Integer> used = new HashSet<>();
            Map<Integer, Integer> left = new HashMap<>();
            left.put(p[0], byMass.get(p[0]).size());
            left.put(p[1], byMass.get(p[1]).size());
            // Reuse only once a landmass has no fresh junction: a one-junction island still gets redundant passages.
            java.util.function.IntPredicate blocked = i -> used.contains(i) && left.get(nodes.get(i).landmass) > 0;
            List<Edge> mids = new ArrayList<>();
            int taken = 0;
            for (Edge o : opts) {
                if (blocked.test(o.i) || blocked.test(o.j)) {
                    continue;
                }
                // A second passage must land elsewhere, not reach the same strait by a long detour.
                boolean near = false;
                for (Edge q : mids) {
                    if (nearby.test(o, q)) {
                        near = true;
                        break;
                    }
                }
                if (near) {
                    continue;
                }
                if (taken > 0 && o.w > cheapest * 3) {
                    break;
                }
                out.add(new Planned(o.i, o.j, taken == 0, true));
                for (int k : new int[] { o.i, o.j }) {
                    if (used.add(k)) {
                        left.merge(nodes.get(k).landmass, -1, Integer::sum);
                    }
                }
                mids.add(o);
                taken++;
                if (taken >= want) {
                    break;
                }
            }
        }
        return out;
    }

    private static long key(int a, int b) {
        return ((long) a << 32) | b;
    }

    private record Router(WfConfig c, Grid cost, List<Cell> cells, double[] gx, double[] gz, Grid gh, BGrid gl,
            double spacing) {

        /** startAt != null => first point = startAt, not the start cell centre: tracks begin on their road. */
        Link route(Grid cost, int i, int j, boolean inTree, String kind, Cell start, Cell goal, double[] startAt) {
            Cell a = start != null ? start : cells.get(i);
            Cell b = goal != null ? goal : cells.get(j);
            List<Cell> path = astar(cost, a, b, spacing);
            if (path.size() < 2) {
                return null;
            }
            // Tracks corner harder; simplification scales with radius or the 45% clamp saturates it.
            double radius = c.roadCornerRadius;
            if (kind.equals("track")) {
                radius *= 0.45;
            }
            List<double[]> pts = new ArrayList<>();
            for (Cell p : path) {
                pts.add(new double[] { gx[p.c], gz[p.r] });
            }
            if (startAt != null) {
                pts.set(0, startAt);
            }
            pts = fillet(simplify(pts, Math.max(spacing * 0.45, radius * 0.55)), radius, c.roadCurveQuality);
            Link l = new Link();
            l.a = i;
            l.b = j;
            l.points = pts.toArray(double[][]::new);
            l.inTree = inTree;
            l.kind = kind;
            measure(l, path);
            // Drawn length: the staircase overstates diagonals, filleting shortens corners.
            l.length = polylineLength(l.points);
            return l;
        }

        /** Grade and water from the full A* path, per cell. */
        private void measure(Link l, List<Cell> path) {
            double total = 0, water = 0, bridge = 0, run = 0, climb = 0, worst = 0;
            for (int k = 1; k < path.size(); k++) {
                Cell p0 = path.get(k - 1), p1 = path.get(k);
                double seg = GoMath.hypot(p1.r - p0.r, p1.c - p0.c) * spacing;
                total += seg;
                double dh = gh.at(p1.r, p1.c) - gh.at(p0.r, p0.c);
                if (dh > 0) {
                    climb += dh;
                }
                worst = Math.max(worst, Math.abs(dh) / Math.max(seg, 1e-9));
                if (!gl.at(p1.r, p1.c)) {
                    water += seg;
                    run += seg;
                    bridge = Math.max(bridge, run);
                } else {
                    run = 0;
                }
            }
            l.length = total;
            l.waterLength = water;
            l.longestBridge = bridge;
            l.maxGrade = worst;
            l.climb = climb;
        }

        private Cell nearest(double x, double z) {
            return new Cell(best(gz, z), best(gx, x));
        }

        private static int best(double[] axis, double v) {
            int bi = 0;
            double bd = Double.POSITIVE_INFINITY;
            for (int i = 0; i < axis.length; i++) {
                double d = Math.abs(axis[i] - v);
                if (d < bd) {
                    bi = i;
                    bd = d;
                }
            }
            return bi;
        }

        /** Nearest-first off the network as it stands, tracks included. Own cost: water 1000 (no bridges). */
        List<Link> tracks(List<Node> nodes, List<Link> links, int[] labels) {
            if (c.roadTrackSpacing <= 0 || links.isEmpty()) {
                return List.of();
            }
            double[] s = slope(gh, spacing);
            Grid tc = new Grid(gh.rows, gh.cols, new double[s.length]);
            for (int i = 0; i < s.length; i++) {
                tc.v[i] = 1 + c.roadTrackGradeWeight * s[i];
                if (!gl.v[i]) {
                    tc.v[i] += 1000;
                }
            }
            List<Cell> cands = landCells(gl);
            if (cands.isEmpty()) {
                return List.of();
            }
            shuffle(GoRand.of(c.roadSeed, 0x7A6B), cands);
            List<Cell> anchors = new ArrayList<>();
            List<Integer> anchorNode = new ArrayList<>();
            List<double[]> anchorXY = new ArrayList<>(), anchorAt = new ArrayList<>();
            for (Link l : links) {
                for (double[] p : l.points) {
                    Cell cl = nearest(p[0], p[1]);
                    anchors.add(cl);
                    anchorNode.add(l.a);
                    anchorXY.add(new double[] { gx[cl.c], gz[cl.r] });
                    anchorAt.add(p);
                }
            }
            double sp2 = c.roadTrackSpacing * c.roadTrackSpacing;
            List<double[]> picks = new ArrayList<>();
            for (Cell cd : cands) {
                double x = gx[cd.c], z = gz[cd.r];
                double d = Double.POSITIVE_INFINITY;
                for (double[] a : anchorXY) {
                    d = Math.min(d, (a[0] - x) * (a[0] - x) + (a[1] - z) * (a[1] - z));
                }
                if (d < sp2) {
                    continue; // already served by a road
                }
                picks.add(new double[] { d, cd.r, cd.c });
            }
            picks.sort((p, q) -> p[0] != q[0] ? Double.compare(p[0], q[0]) : p[1] != q[1] ?
                    Double.compare(p[1], q[1]) : Double.compare(p[2], q[2]));
            List<double[]> placed = new ArrayList<>();
            for (Node nd : nodes) {
                placed.add(new double[] { nd.x, nd.z });
            }
            List<Link> out = new ArrayList<>();
            int m = gl.cols;
            for (double[] pk : picks) {
                int pr = (int) pk[1], pc = (int) pk[2];
                double x = gx[pc], z = gz[pr];
                boolean near = false;
                for (double[] p : placed) {
                    if ((x - p[0]) * (x - p[0]) + (z - p[1]) * (z - p[1]) < sp2) {
                        near = true;
                        break;
                    }
                }
                if (near) {
                    continue;
                }
                // Nearest anchor on the same landmass: no bridges.
                int best = -1;
                double bestD = Double.POSITIVE_INFINITY;
                for (int k = 0; k < anchors.size(); k++) {
                    Cell a = anchors.get(k);
                    if (labels[a.r * m + a.c] != labels[pr * m + pc]) {
                        continue;
                    }
                    double ax = gx[a.c], az = gz[a.r];
                    double d = (ax - x) * (ax - x) + (az - z) * (az - z);
                    if (d < bestD) {
                        best = k;
                        bestD = d;
                    }
                }
                if (best < 0) {
                    continue;
                }
                Link l = route(tc, anchorNode.get(best), -1, false, "track", anchors.get(best), new Cell(pr, pc),
                        anchorAt.get(best));
                if (l == null || (c.roadTrackMaxLength > 0 && l.length > c.roadTrackMaxLength)) {
                    continue; // a spur this long is a road, not a track
                }
                out.add(l);
                placed.add(new double[] { x, z });
                for (double[] p : l.points) {
                    anchors.add(nearest(p[0], p[1]));
                    anchorNode.add(l.a);
                    anchorXY.add(p);
                    anchorAt.add(p);
                }
            }
            return out;
        }
    }
}
