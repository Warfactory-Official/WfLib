package com.wf.wflib.world.gen;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import com.wf.wflib.world.api.GoFmt;

/** Go layout.go; RNG call order is the Python layout's: same layout_seed => same continents. */
public final class Layout {

    public record Disc(double x, double z, double r) {}

    public record Continent(int index, double x, double z, double radius, List<Disc> lobes, List<Disc> bites,
            List<Disc> islands) {

        public List<Disc> solids() {
            List<Disc> out = new ArrayList<>(lobes);
            out.addAll(islands);
            return out;
        }

        private double[] extentZ() {
            List<Disc> ds = solids();
            if (ds.isEmpty()) {
                ds = List.of(new Disc(x, z, radius));
            }
            double lo = Double.POSITIVE_INFINITY, hi = Double.NEGATIVE_INFINITY;
            for (Disc d : ds) {
                lo = Math.min(lo, d.z - d.r);
                hi = Math.max(hi, d.z + d.r);
            }
            return new double[] { lo, hi };
        }

        /** Lowest/highest latitude reached, 0 = equator. */
        public double[] latitudeSpan(double zoneRadius) {
            double[] e = extentZ();
            double lo = Math.min(Math.abs(e[0]), Math.abs(e[1]));
            if (e[0] <= 0 && 0 <= e[1]) {
                lo = 0;
            }
            double hi = Math.max(Math.abs(e[0]), Math.abs(e[1]));
            return new double[] { Math.min(1, lo / zoneRadius), Math.min(1, hi / zoneRadius) };
        }

        private String climateNote(double zoneRadius) {
            double[] s = latitudeSpan(zoneRadius);
            if (s[1] - s[0] > 0.55) {
                return "full gradient";
            }
            if (s[0] > 0.6) {
                return "polar only";
            }
            if (s[1] < 0.3) {
                return "tropical only";
            }
            return "partial gradient";
        }

        public String summary(double zoneRadius) {
            double[] s = latitudeSpan(zoneRadius);
            return String.format(Locale.ROOT, "#%d  centre=(%8s, %8s)  r=%7s  %d lobes %d bites %d islands  " +
                    "latitude %s-%s  (%s)", index, GoFmt.f(x, 0), GoFmt.f(z, 0), GoFmt.f(radius, 0), lobes.size(),
                    bites.size(), islands.size(), GoFmt.f(s[0], 2), GoFmt.f(s[1], 2), climateNote(zoneRadius));
        }
    }

    public final List<Continent> continents;
    /** Separation achieved; < min_separation => packing forced it down. */
    public final double relaxed;
    public final int attempts;
    /** Skeleton land / zone area, before warp and coast noise. */
    public final double landFraction;

    Layout(List<Continent> continents, double relaxed, int attempts, double landFraction) {
        this.continents = continents;
        this.relaxed = relaxed;
        this.attempts = attempts;
        this.landFraction = landFraction;
    }

    static double[] radii(int n, double base, double jitter, PyRandom rng) {
        double[] out = new double[n];
        if (n == 1 || jitter <= 0) {
            java.util.Arrays.fill(out, base);
            return out;
        }
        double sum = 0.0;
        for (int i = 0; i < n; i++) {
            out[i] = base * (1.0 + rng.uniform(-jitter, jitter));
            sum += out[i] * out[i];
        }
        double scale = Math.sqrt(sum / (n * base * base));
        for (int i = 0; i < n; i++) {
            out[i] /= scale;
        }
        return out;
    }

    private static final class Pt {
        double x, z;

        Pt(double x, double z) {
            this.x = x;
            this.z = z;
        }
    }

    private static List<Pt> tryPlace(int n, double[] r, double usable, double sep, boolean square, PyRandom rng,
            int tries) {
        List<Pt> pts = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double limit = Math.max(0, usable - r[i]);
            boolean placed = false;
            for (int t = 0; t < tries; t++) {
                double cx, cz;
                if (square) {
                    cx = rng.uniform(-limit, limit);
                    cz = rng.uniform(-limit, limit);
                } else {
                    double rr = limit * Math.sqrt(rng.random());
                    double a = rng.uniform(0, 2.0 * Math.PI);
                    cx = rr * GoMath.cos(a);
                    cz = rr * GoMath.sin(a);
                }
                boolean ok = true;
                for (int j = 0; j < pts.size(); j++) {
                    Pt p = pts.get(j);
                    if (GoMath.hypot(cx - p.x, cz - p.z) < sep * (r[i] + r[j])) {
                        ok = false;
                        break;
                    }
                }
                if (ok) {
                    pts.add(new Pt(cx, cz));
                    placed = true;
                    break;
                }
            }
            if (!placed) {
                return null;
            }
        }
        return pts;
    }

    private static List<Pt> relax(List<Pt> pts, double[] r, double usable, double sep, boolean square) {
        List<Pt> cur = new ArrayList<>();
        for (Pt p : pts) {
            cur.add(new Pt(p.x, p.z));
        }
        int n = cur.size();
        for (int it = 0; it < 60; it++) {
            boolean moved = false;
            for (int i = 0; i < n; i++) {
                for (int j = i + 1; j < n; j++) {
                    Pt a = cur.get(i), b = cur.get(j);
                    double dx = b.x - a.x, dz = b.z - a.z;
                    double d = GoMath.hypot(dx, dz);
                    double want = sep * (r[i] + r[j]);
                    if (d < want && d > 1e-9) {
                        double push = (want - d) * 0.5;
                        double ux = dx / d, uz = dz / d;
                        a.x -= ux * push;
                        a.z -= uz * push;
                        b.x += ux * push;
                        b.z += uz * push;
                        moved = true;
                    }
                }
            }
            for (int i = 0; i < n; i++) {
                double limit = Math.max(0, usable - r[i]);
                Pt p = cur.get(i);
                if (square) {
                    double x = Math.max(-limit, Math.min(limit, p.x)), z = Math.max(-limit, Math.min(limit, p.z));
                    if (x != p.x || z != p.z) {
                        p.x = x;
                        p.z = z;
                        moved = true;
                    }
                    continue;
                }
                double d = GoMath.hypot(p.x, p.z);
                if (d > limit && d > 1e-9) {
                    double s = limit / d;
                    p.x *= s;
                    p.z *= s;
                    moved = true;
                }
            }
            if (!moved) {
                break;
            }
        }
        return cur;
    }

    private record Centres(List<Pt> pts, double sep, int attempts) {}

    private static Centres centres(int n, double[] r, double usable, double minSep, boolean square, PyRandom rng) {
        if (n == 1) {
            return new Centres(List.of(new Pt(0, 0)), minSep, 1);
        }
        int attempts = 0;
        for (double sep = minSep; sep >= 1.0; sep -= 0.04) {
            for (int k = 0; k < 40; k++) {
                attempts++;
                List<Pt> pts = tryPlace(n, r, usable, sep, square, rng, 4000);
                if (pts != null) {
                    return new Centres(relax(pts, r, usable, sep, square), sep, attempts);
                }
            }
        }
        double maxR = 0.0;
        for (double v : r) {
            maxR = Math.max(maxR, v);
        }
        double ring = usable - maxR;
        List<Pt> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * i / n;
            out.add(new Pt(ring * GoMath.cos(a), ring * GoMath.sin(a)));
        }
        if (!square) {
            return new Centres(out, 1.0, attempts);
        }
        // Ring inscribed in the square wastes the corners: push apart, clamped per axis.
        out = relax(out, r, usable, minSep, true);
        double got = Double.POSITIVE_INFINITY;
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                got = Math.min(got, GoMath.hypot(out.get(i).x - out.get(j).x, out.get(i).z - out.get(j).z) /
                        (r[i] + r[j]));
            }
        }
        return new Centres(out, Math.min(minSep, got), attempts);
    }

    private static final class Grower {
        int index;
        double cx, cz, radius, head;
        List<Disc> lobes = new ArrayList<>(), bites = new ArrayList<>(), islands = new ArrayList<>();
        boolean done;
    }

    /** 320^2 cells over the zone for area bookkeeping (numpy linspace + meshgrid). */
    private static final class Raster {
        final double[] axis;
        final double cellArea;

        Raster(double zoneRadius) {
            axis = linspace(-zoneRadius, zoneRadius, 320);
            double d = axis[1] - axis[0];
            cellArea = d * d;
        }

        double area(Grower g) {
            int count = 0;
            for (double z : axis) {
                for (double x : axis) {
                    boolean in = false;
                    for (Disc d : g.lobes) {
                        if ((x - d.x) * (x - d.x) + (z - d.z) * (z - d.z) <= d.r * d.r) {
                            in = true;
                            break;
                        }
                    }
                    if (!in) {
                        continue;
                    }
                    for (Disc d : g.bites) {
                        if ((x - d.x) * (x - d.x) + (z - d.z) * (z - d.z) <= d.r * d.r) {
                            in = false;
                            break;
                        }
                    }
                    if (in) {
                        count++;
                    }
                }
            }
            return count * cellArea;
        }
    }

    /** numpy.linspace: start + i*step, last forced to stop. */
    static double[] linspace(double start, double stop, int num) {
        double[] out = new double[num];
        double step = (stop - start) / (num - 1);
        for (int i = 0; i < num; i++) {
            out[i] = i * step + start;
        }
        out[num - 1] = stop;
        return out;
    }

    private static boolean fits(Disc d, int owner, List<Grower> gs, WfConfig c, double usable, double gap) {
        if (c.zoneNorm(d.x, d.z) + d.r > usable) {
            return false;
        }
        for (Grower g : gs) {
            if (g.index == owner) {
                for (Disc b : g.bites) {
                    if (GoMath.hypot(d.x - b.x, d.z - b.z) < d.r + 0.6 * b.r) {
                        return false;
                    }
                }
                continue;
            }
            if (GoMath.hypot(d.x - g.cx, d.z - g.cz) < d.r + 0.5 * g.radius + gap) {
                return false;
            }
            List<Disc> others = new ArrayList<>(g.lobes);
            others.addAll(g.islands);
            for (Disc o : others) {
                if (GoMath.hypot(d.x - o.x, d.z - o.z) < d.r + o.r + gap) {
                    return false;
                }
            }
        }
        return true;
    }

    private static Disc growLobe(Grower g, WfConfig c, List<Grower> gs, double usable, double gap, PyRandom rng) {
        for (int k = 0; k < 24; k++) {
            int last = g.lobes.size() - 1;
            int pi = last;
            if (!(rng.random() < c.shapeElongation)) {
                pi = rng.below(g.lobes.size());
            }
            Disc parent = g.lobes.get(pi);
            double base;
            if (pi == last && g.lobes.size() > 1) {
                Disc prev = g.lobes.get(last - 1);
                base = GoMath.atan2(parent.z - prev.z, parent.x - prev.x);
            } else if (pi == 0) {
                base = g.head;
            } else {
                base = GoMath.atan2(parent.z - g.cz, parent.x - g.cx);
            }
            double ang = base + rng.gauss(0, 0.9);
            double r = g.radius * rng.uniform(0.25, 0.55);
            double step = (parent.r + r) * rng.uniform(0.65, 0.9);
            Disc d = new Disc(parent.x + step * GoMath.cos(ang), parent.z + step * GoMath.sin(ang), r);
            if (fits(d, g.index, gs, c, usable, gap)) {
                return d;
            }
        }
        return null;
    }

    private static void growIslands(Grower g, int count, List<Grower> gs, WfConfig c, double usable, double gap,
            PyRandom rng) {
        int placed = 0;
        for (int k = 0; k < count * 6; k++) {
            if (placed >= count) {
                break;
            }
            Disc parent = g.lobes.get(rng.below(g.lobes.size()));
            double ang = GoMath.atan2(parent.z - g.cz, parent.x - g.cx) + rng.gauss(0, 1.2);
            double dist = parent.r * rng.uniform(1.05, 1.35);
            double x = parent.x + dist * GoMath.cos(ang), z = parent.z + dist * GoMath.sin(ang);
            double sign = rng.below(2) == 0 ? -1 : 1;
            double drift = ang + sign * rng.uniform(0.6, 1.4);
            int chain = rng.randInt(1, 5);
            for (int s = 0; s < chain; s++) {
                double r = g.radius * rng.uniform(0.03, 0.10);
                Disc d = new Disc(x, z, r);
                boolean inside = false;
                for (Disc l : g.lobes) {
                    if (GoMath.hypot(x - l.x, z - l.z) < l.r + r * 0.5) {
                        inside = true;
                        break;
                    }
                }
                if (inside || !fits(d, g.index, gs, c, usable, gap)) {
                    break;
                }
                g.islands.add(d);
                placed++;
                double step = r * rng.uniform(2.0, 3.5);
                x = x + step * GoMath.cos(drift);
                z = z + step * GoMath.sin(drift);
                drift += rng.gauss(0, 0.4);
            }
        }
    }

    private static double sdf(double x, double z, List<Disc> ds) {
        double best = Double.POSITIVE_INFINITY;
        for (Disc d : ds) {
            best = Math.min(best, GoMath.hypot(x - d.x, z - d.z) - d.r);
        }
        return best;
    }

    private static void growBites(Grower g, int count, PyRandom rng) {
        Disc core = g.lobes.getFirst();
        for (int k = 0; k < count * 30; k++) {
            if (g.bites.size() >= count) {
                break;
            }
            Disc parent = g.lobes.get(rng.below(g.lobes.size()));
            double ang = rng.uniform(0, 2 * Math.PI);
            double rim = parent.r * rng.uniform(0.5, 1.2);
            double r = g.radius * rng.uniform(0.12, 0.3);
            Disc d = new Disc(parent.x + rim * GoMath.cos(ang), parent.z + rim * GoMath.sin(ang), r);
            if (GoMath.hypot(d.x - core.x, d.z - core.z) < r + 0.6 * core.r) {
                continue;
            }
            // Centre up to half a radius inland: mouth narrower than the bite.
            double s = sdf(d.x, d.z, g.lobes);
            if (-0.5 * r < s && s < 0.2 * r) {
                g.bites.add(d);
            }
        }
    }

    /** >= 1/8 of the rim outside every lobe. */
    private static boolean openToSea(Disc b, List<Disc> lobes) {
        int n = 0;
        for (int i = 0; i < 32; i++) {
            double t = i * Math.PI / 16;
            if (sdf(b.x + 1.05 * b.r * GoMath.cos(t), b.z + 1.05 * b.r * GoMath.sin(t), lobes) > 0) {
                n++;
            }
        }
        return n >= 4;
    }

    public static Layout place(WfConfig c) {
        int count = c.continents;
        if (count < 1) {
            throw new IllegalArgumentException("continents must be >= 1");
        }
        if (c.isPlanet()) {
            return PlanetLayout.place(c, c.planet());
        }
        PyRandom rng = new PyRandom(c.layoutSeed);
        // Warp + roughness push coast outward; keep it off the zone falloff.
        double reach = 0.5 * (c.warpAmplitude + c.warp2Amplitude + c.coastRoughness);
        double usable = c.zoneRadius() * (1.0 - c.edgeMargin) - reach;
        double[] r = radii(count, c.continentRadius(), c.radiusJitter, rng);
        Centres cs = centres(count, r, usable, c.minSeparation, c.square(), rng);
        List<Pt> pts = cs.pts;
        double sep = cs.sep;

        if (c.shapeLobes <= 0) {
            List<Continent> out = new ArrayList<>();
            double sum = 0.0;
            for (int i = 0; i < pts.size(); i++) {
                out.add(new Continent(i, pts.get(i).x, pts.get(i).z, r[i], List.of(), List.of(), List.of()));
                sum += r[i] * r[i];
            }
            double lf = sum / (c.zoneRadius() * c.zoneRadius());
            if (c.square()) {
                lf *= Math.PI / 4.0;
            }
            return new Layout(out, sep, cs.attempts, lf);
        }

        // Half the warp reach: channels mostly survive; some close into isthmuses.
        double gap = (sep - 1.0) * 2.0 * c.continentRadius() + reach;
        List<Grower> gs = new ArrayList<>();
        for (int i = 0; i < pts.size(); i++) {
            Grower g = new Grower();
            g.index = i;
            g.cx = pts.get(i).x;
            g.cz = pts.get(i).z;
            g.radius = r[i];
            g.head = rng.uniform(0, 2 * Math.PI);
            gs.add(g);
        }
        for (Grower g : gs) {
            g.lobes.add(new Disc(g.cx, g.cz, g.radius * rng.uniform(0.4, 0.55)));
        }
        Raster ras = new Raster(c.zoneRadius());

        // Grow, carve gulfs, regrow: bites cannot be refilled. Fill pass hands boxed-in shortfall to roomier ones.
        grow(gs, c, ras, rng, usable, gap, 1.0, 0, false);
        for (Grower g : gs) {
            growBites(g, (int) GoMath.roundToEven(c.shapeGulfs * 4), rng);
        }
        grow(gs, c, ras, rng, usable, gap, 1.0, 0, false);
        double total = 0.0;
        for (Grower g : gs) {
            total += Math.PI * g.radius * g.radius;
        }
        grow(gs, c, ras, rng, usable, gap, 1.6, total, true);
        for (Grower g : gs) {
            List<Disc> keep = new ArrayList<>();
            for (Disc b : g.bites) {
                if (openToSea(b, g.lobes)) {
                    keep.add(b);
                }
            }
            g.bites = keep;
        }
        for (Grower g : gs) {
            growIslands(g, (int) GoMath.roundToEven(c.shapeIslands * 30), gs, c, usable, gap, rng);
        }
        List<Continent> out = new ArrayList<>();
        double area = 0.0;
        for (Grower g : gs) {
            area += ras.area(g);
            out.add(new Continent(g.index, g.cx, g.cz, g.radius, List.copyOf(g.lobes), List.copyOf(g.bites),
                    List.copyOf(g.islands)));
        }
        return new Layout(out, sep, cs.attempts, area / c.zoneArea(c.zoneRadius()));
    }

    private static void grow(List<Grower> gs, WfConfig c, Raster ras, PyRandom rng, double usable, double gap,
            double share, double total, boolean useTotal) {
        for (Grower g : gs) {
            g.done = false;
        }
        while (true) {
            boolean all = true;
            for (Grower g : gs) {
                all = all && g.done;
            }
            if (all) {
                return;
            }
            if (useTotal) {
                double sum = 0.0;
                for (Grower g : gs) {
                    sum += ras.area(g);
                }
                if (sum >= total) {
                    return;
                }
            }
            for (Grower g : gs) {
                if (g.done) {
                    continue;
                }
                if (g.lobes.size() >= c.shapeLobes || ras.area(g) >= Math.PI * g.radius * g.radius * share) {
                    g.done = true;
                    continue;
                }
                Disc d = growLobe(g, c, gs, usable, gap, rng);
                if (d != null) {
                    g.lobes.add(d);
                } else {
                    g.done = true;
                }
            }
        }
    }
}
