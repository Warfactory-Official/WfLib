package com.wf.wflib.world.gen;

import com.wf.wflib.world.api.PlanetShape;
import com.wf.wflib.world.gen.Layout.Continent;
import com.wf.wflib.world.gen.Layout.Disc;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/**
 * {@link Layout}'s growth on a sphere: same steps and shares, bearings and great circles in place of plane geometry, no
 * zone edge. Output discs: centre = level column, radius = blocks along the ground.
 */
final class PlanetLayout {

    /** Evenly strewn points that areas are counted with; +-1% on a continent of 1/40 of the planet. */
    private static final int POINTS = 120_000;

    private record Cap(double[] at, double r) {}

    private static final class Grower {
        int index;
        double[] centre, head;
        double radius;
        final List<Cap> lobes = new ArrayList<>(), islands = new ArrayList<>();
        List<Cap> bites = new ArrayList<>();
        final BitSet land = new BitSet(POINTS);
        boolean done;
    }

    private final WfConfig c;
    private final PlanetShape planet;
    private final PyRandom rng;
    private final double[][] points = new double[POINTS][];
    private final List<Grower> all = new ArrayList<>();
    private double gap;

    private PlanetLayout(WfConfig c, PlanetShape planet) {
        this.c = c;
        this.planet = planet;
        this.rng = new PyRandom(c.layoutSeed);
        for (int i = 0; i < POINTS; i++) {
            double up = 1 - 2 * (i + 0.5) / POINTS, flat = Math.sqrt(1 - up * up);
            double turn = i * Math.PI * (3 - Math.sqrt(5));
            points[i] = new double[] { up, flat * Math.cos(turn), flat * Math.sin(turn) };
        }
    }

    static Layout place(WfConfig c, PlanetShape planet) {
        return new PlanetLayout(c, planet).run();
    }

    private Layout run() {
        int n = c.continents;
        double[] r = Layout.radii(n, c.continentRadius(), c.radiusJitter, rng);
        double sep = c.minSeparation;
        List<double[]> centres = null;
        int attempts = 0;
        for (; centres == null; sep -= 0.04) {
            if (sep < 0.5) {
                throw new IllegalArgumentException(n + " continents of " + Math.round(c.continentRadius())
                        + " blocks do not fit on this planet");
            }
            for (int k = 0; k < 40 && centres == null; k++) {
                attempts++;
                centres = tryPlace(r, sep);
            }
            if (centres != null) {
                break;
            }
        }
        double reach = 0.5 * (c.warpAmplitude + c.warp2Amplitude + c.coastRoughness);
        gap = Math.max(0, sep - 1.0) * 2.0 * c.continentRadius() + reach;
        double total = 0.0;
        for (int i = 0; i < n; i++) {
            Grower g = new Grower();
            g.index = i;
            g.centre = centres.get(i);
            g.radius = r[i];
            g.head = turned(g.centre, anyTangent(g.centre), rng.uniform(0, 2 * Math.PI));
            total += Math.PI * r[i] * r[i];
            all.add(g);
        }
        boolean discs = c.shapeLobes <= 0;
        for (Grower g : all) {
            addLobe(g, new Cap(g.centre, discs ? g.radius : g.radius * rng.uniform(0.4, 0.55)));
        }
        if (!discs) {
            grow(1.0, Double.POSITIVE_INFINITY);
            for (Grower g : all) {
                growBites(g, (int) GoMath.roundToEven(c.shapeGulfs * 4));
            }
            grow(1.0, Double.POSITIVE_INFINITY);
            grow(1.6, total);
            for (Grower g : all) {
                g.bites = g.bites.stream().filter(b -> openToSea(b, g.lobes)).toList();
                recount(g);
            }
            for (Grower g : all) {
                growIslands(g, (int) GoMath.roundToEven(c.shapeIslands * 30));
            }
        }
        List<Continent> out = new ArrayList<>();
        long land = 0;
        for (Grower g : all) {
            land += g.land.cardinality();
            double[] at = planet.column(g.centre);
            out.add(new Continent(g.index, at[0], at[1], g.radius, discs ? List.of() : discs(g.lobes), discs(g.bites),
                    discs(g.islands)));
        }
        return new Layout(out, sep, attempts, (double) land / POINTS);
    }

    private List<Disc> discs(List<Cap> caps) {
        return caps.stream().map(k -> {
            double[] at = planet.column(k.at);
            return new Disc(at[0], at[1], k.r);
        }).toList();
    }

    @Nullable
    private List<double[]> tryPlace(double[] r, double sep) {
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i < r.length; i++) {
            boolean placed = false;
            for (int t = 0; t < 4000 && !placed; t++) {
                double up = rng.uniform(-1, 1), turn = rng.uniform(0, 2 * Math.PI), flat = Math.sqrt(1 - up * up);
                double[] at = { up, flat * Math.cos(turn), flat * Math.sin(turn) };
                placed = true;
                for (int j = 0; j < out.size() && placed; j++) {
                    placed = planet.distance(at, out.get(j)) >= sep * (r[i] + r[j]);
                }
                if (placed) {
                    out.add(at);
                }
            }
            if (!placed) {
                return null;
            }
        }
        return out;
    }

    // ---------- area ----------

    private boolean in(double[] p, Cap k) {
        // Chord test: no arc sine per point.
        double x = p[0] - k.at[0], y = p[1] - k.at[1], z = p[2] - k.at[2];
        double chord = 2 * Math.sin(Math.min(Math.PI, k.r / planet.radius()) / 2);
        return x * x + y * y + z * z <= chord * chord;
    }

    private void addLobe(Grower g, Cap lobe) {
        g.lobes.add(lobe);
        for (int i = 0; i < POINTS; i++) {
            if (!g.land.get(i) && in(points[i], lobe)) {
                boolean bitten = false;
                for (Cap b : g.bites) {
                    bitten |= in(points[i], b);
                }
                if (!bitten) {
                    g.land.set(i);
                }
            }
        }
    }

    private void recount(Grower g) {
        List<Cap> lobes = List.copyOf(g.lobes);
        g.lobes.clear();
        g.land.clear();
        lobes.forEach(l -> addLobe(g, l));
    }

    private double area(Grower g) {
        return g.land.cardinality() * (4 * Math.PI * planet.radius() * planet.radius() / POINTS);
    }

    // ---------- growth ----------

    private void grow(double share, double total) {
        all.forEach(g -> g.done = false);
        while (all.stream().anyMatch(g -> !g.done)) {
            if (all.stream().mapToDouble(this::area).sum() >= total) {
                return;
            }
            for (Grower g : all) {
                if (g.done) {
                    continue;
                }
                Cap d = g.lobes.size() >= c.shapeLobes || area(g) >= Math.PI * g.radius * g.radius * share ? null
                        : growLobe(g);
                if (d == null) {
                    g.done = true;
                } else {
                    addLobe(g, d);
                }
            }
        }
    }

    @Nullable
    private Cap growLobe(Grower g) {
        for (int k = 0; k < 24; k++) {
            int last = g.lobes.size() - 1;
            int pi = rng.random() < c.shapeElongation ? last : rng.below(g.lobes.size());
            Cap parent = g.lobes.get(pi);
            double[] base = pi == last && last > 0 ? away(parent.at, g.lobes.get(last - 1).at)
                    : pi == 0 ? g.head : away(parent.at, g.centre);
            double[] way = turned(parent.at, base, rng.gauss(0, 0.9));
            double r = g.radius * rng.uniform(0.25, 0.55);
            Cap d = new Cap(moved(parent.at, way, (parent.r + r) * rng.uniform(0.65, 0.9)), r);
            if (fits(d, g)) {
                return d;
            }
        }
        return null;
    }

    private boolean fits(Cap d, Grower owner) {
        for (Grower g : all) {
            if (g == owner) {
                for (Cap b : g.bites) {
                    if (planet.distance(d.at, b.at) < d.r + 0.6 * b.r) {
                        return false;
                    }
                }
                continue;
            }
            if (planet.distance(d.at, g.centre) < d.r + 0.5 * g.radius + gap || rim(d.at, g.lobes) < d.r + gap
                    || rim(d.at, g.islands) < d.r + gap) {
                return false;
            }
        }
        return true;
    }

    private void growBites(Grower g, int count) {
        Cap core = g.lobes.getFirst();
        for (int k = 0; k < count * 30 && g.bites.size() < count; k++) {
            Cap parent = g.lobes.get(rng.below(g.lobes.size()));
            double[] way = turned(parent.at, anyTangent(parent.at), rng.uniform(0, 2 * Math.PI));
            double rim = parent.r * rng.uniform(0.5, 1.2);
            double r = g.radius * rng.uniform(0.12, 0.3);
            Cap d = new Cap(moved(parent.at, way, rim), r);
            if (planet.distance(d.at, core.at) < r + 0.6 * core.r) {
                continue;
            }
            double s = rim(d.at, g.lobes);
            if (-0.5 * r < s && s < 0.2 * r) {
                g.bites.add(d);
            }
        }
        recount(g);
    }

    private boolean openToSea(Cap b, List<Cap> lobes) {
        int n = 0;
        double[] way = anyTangent(b.at);
        for (int i = 0; i < 32; i++) {
            if (rim(moved(b.at, turned(b.at, way, i * Math.PI / 16), 1.05 * b.r), lobes) > 0) {
                n++;
            }
        }
        return n >= 4;
    }

    private void growIslands(Grower g, int count) {
        int placed = 0;
        for (int k = 0; k < count * 6 && placed < count; k++) {
            Cap parent = g.lobes.get(rng.below(g.lobes.size()));
            double[] base = parent.at == g.centre ? g.head : away(parent.at, g.centre);
            double[] way = turned(parent.at, base, rng.gauss(0, 1.2));
            double dist = parent.r * rng.uniform(1.05, 1.35);
            double[] at = moved(parent.at, way, dist);
            double[] drift = turned(at, away(at, parent.at), (rng.below(2) == 0 ? -1 : 1) * rng.uniform(0.6, 1.4));
            int chain = rng.randInt(1, 5);
            for (int s = 0; s < chain; s++) {
                double r = g.radius * rng.uniform(0.03, 0.10);
                Cap d = new Cap(at, r);
                if (rim(at, g.lobes) < r * 0.5 || !fits(d, g)) {
                    break;
                }
                g.islands.add(d);
                placed++;
                double[] next = moved(at, drift, r * rng.uniform(2.0, 3.5));
                drift = turned(next, away(next, at), rng.gauss(0, 0.4));
                at = next;
            }
        }
    }

    // ---------- the sphere ----------

    /** Blocks to the nearest rim, inside negative. */
    private double rim(double[] p, List<Cap> caps) {
        double best = Double.POSITIVE_INFINITY;
        for (Cap k : caps) {
            best = Math.min(best, planet.distance(p, k.at) - k.r);
        }
        return best;
    }

    private static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[] { a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0] };
    }

    private static double[] unit(double[] v) {
        double n = 1 / Math.sqrt(dot(v, v));
        return new double[] { v[0] * n, v[1] * n, v[2] * n };
    }

    private static double[] anyTangent(double[] p) {
        return unit(cross(p, Math.abs(p[0]) < 0.8 ? new double[] { 1, 0, 0 } : new double[] { 0, 1, 0 }));
    }

    /** Tangent at p pointing away from q. */
    private static double[] away(double[] p, double[] q) {
        double k = dot(p, q);
        double[] t = { p[0] * k - q[0], p[1] * k - q[1], p[2] * k - q[2] };
        return dot(t, t) < 1e-18 ? anyTangent(p) : unit(t);
    }

    private static double[] turned(double[] p, double[] tangent, double angle) {
        double[] side = cross(p, tangent);
        double cos = Math.cos(angle), sin = Math.sin(angle);
        return new double[] { tangent[0] * cos + side[0] * sin, tangent[1] * cos + side[1] * sin,
                tangent[2] * cos + side[2] * sin };
    }

    private double[] moved(double[] p, double[] tangent, double blocks) {
        double a = blocks / planet.radius(), cos = Math.cos(a), sin = Math.sin(a);
        return unit(new double[] { p[0] * cos + tangent[0] * sin, p[1] * cos + tangent[1] * sin,
                p[2] * cos + tangent[2] * sin });
    }
}
