package com.wf.wflib.world.gen;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;
import com.wf.wflib.world.api.Dj;

/** Go config.go bands + climate.go fields. Knot = (latitude 0 equator..1 pole, value). */
public final class Climate {

    private Climate() {}

    /** Vanilla buckets temperature into exactly these ranges. */
    public static final Map<String, double[]> TEMPERATURE_BANDS = new LinkedHashMap<>();
    /** Coldest to hottest; latitude neighbours must be neighbours here. */
    public static final List<String> BAND_ORDER = List.of("frozen", "cold", "temperate", "warm", "hot");

    static {
        TEMPERATURE_BANDS.put("frozen", new double[] { -1.00, -0.45 });
        TEMPERATURE_BANDS.put("cold", new double[] { -0.45, -0.15 });
        TEMPERATURE_BANDS.put("temperate", new double[] { -0.15, 0.20 });
        TEMPERATURE_BANDS.put("warm", new double[] { 0.20, 0.55 });
        TEMPERATURE_BANDS.put("hot", new double[] { 0.55, 1.00 });
    }

    static final double[][] VISUALS_PY_MOISTURE = { { 0.00, -0.75 }, { 0.20, -0.25 }, { 0.45, 0.90 },
            { 0.80, -0.25 }, { 1.00, -0.60 } };
    static final double[][] MONOTONIC_TEMPERATURE = { { 0.00, 0.95 }, { 0.18, 0.62 }, { 0.38, 0.30 },
            { 0.55, 0.00 }, { 0.72, -0.30 }, { 0.86, -0.60 }, { 1.00, -0.95 } };

    /** Equator warm, not hot: vanilla's hot row is all desert, jungle lives in warm. */
    static List<WfConfig.Band> defaultBands() {
        List<WfConfig.Band> b = new ArrayList<>();
        b.add(new WfConfig.Band("equatorial", 0.16, "warm", 0.75));
        b.add(new WfConfig.Band("desert", 0.14, "hot", -0.55));
        b.add(new WfConfig.Band("savanna", 0.16, "warm", -0.05));
        b.add(new WfConfig.Band("temperate", 0.20, "temperate", 0.45));
        b.add(new WfConfig.Band("boreal", 0.18, "cold", 0.15));
        b.add(new WfConfig.Band("polar", 0.16, "frozen", -0.45));
        return b;
    }

    /** Cumulative latitude, n+1 entries 0..1. */
    public static double[] bandEdges(List<WfConfig.Band> bands) {
        double total = 0.0;
        for (WfConfig.Band b : bands) {
            total += Math.max(1e-6, b.width);
        }
        double[] edges = new double[bands.size() + 1];
        double acc = 0.0;
        for (int i = 0; i < bands.size(); i++) {
            acc += Math.max(1e-6, bands.get(i).width) / total;
            edges[i + 1] = acc;
        }
        edges[bands.size()] = 1.0;
        return edges;
    }

    static int bandIndex(String name) {
        return BAND_ORDER.indexOf(name);
    }

    private static double[] bounds(WfConfig.Band b) {
        return TEMPERATURE_BANDS.get(b.temperature);
    }

    private static double mid(WfConfig.Band b) {
        double[] r = bounds(b);
        return (r[0] + r[1]) / 2.0;
    }

    private static double boundaryValue(WfConfig.Band a, WfConfig.Band b) {
        int ia = bandIndex(a.temperature), ib = bandIndex(b.temperature);
        if (ia == ib) {
            return mid(a);
        }
        if (ia - ib == 1 || ib - ia == 1) {
            return TEMPERATURE_BANDS.get(BAND_ORDER.get(Math.min(ia, ib)))[1];
        }
        return (mid(a) + mid(b)) / 2.0;
    }

    /** Knots at boundaries (bucket edges) and centres (range middles). */
    static List<double[]> bandsToTemperature(List<WfConfig.Band> bands) {
        double[] edges = bandEdges(bands);
        List<double[]> knots = new ArrayList<>();
        knots.add(new double[] { 0.0, mid(bands.getFirst()) });
        for (int i = 0; i < bands.size(); i++) {
            if (i > 0) {
                knots.add(new double[] { (edges[i] + edges[i + 1]) / 2.0, mid(bands.get(i)) });
            }
            if (i < bands.size() - 1) {
                knots.add(new double[] { edges[i + 1], boundaryValue(bands.get(i), bands.get(i + 1)) });
            }
        }
        knots.add(new double[] { 1.0, mid(bands.getLast()) });
        return knots;
    }

    /** Centres only: humidity varies inside a band. */
    static List<double[]> bandsToMoisture(List<WfConfig.Band> bands) {
        double[] edges = bandEdges(bands);
        List<double[]> knots = new ArrayList<>();
        knots.add(new double[] { 0.0, bands.getFirst().moisture });
        for (int i = 1; i < bands.size() - 1; i++) {
            knots.add(new double[] { (edges[i] + edges[i + 1]) / 2.0, bands.get(i).moisture });
        }
        knots.add(new double[] { 1.0, bands.getLast().moisture });
        return knots;
    }

    /** Blocks above sea level at which the orographic term saturates. */
    static final double OROGRAPHIC_SPAN = 150.0;

    /** 0 equator, 1 poles. z clamped first: a spline derives its range from its coordinate's bounds. */
    static JsonObject latitude(double zoneRadius) {
        JsonObject z = Dj.clamp(Dj.axis("z"), -zoneRadius * 8.0, zoneRadius * 8.0);
        return Dj.flatCache(Dj.cache2d(Dj.clamp(Dj.mul(Dj.abs(z), 1.0 / zoneRadius), 0.0, 1.0)));
    }

    /** Catmull-Rom central differences; flat ends keep MC's linear extrapolation sane. */
    static List<double[]> knotPoints(List<double[]> knots) {
        List<double[]> pts = new ArrayList<>();
        for (int i = 0; i < knots.size(); i++) {
            double der = 0.0;
            if (i > 0 && i < knots.size() - 1) {
                double span = knots.get(i + 1)[0] - knots.get(i - 1)[0];
                if (span > 1e-9) {
                    der = (knots.get(i + 1)[1] - knots.get(i - 1)[1]) / span;
                }
            }
            pts.add(new double[] { knots.get(i)[0], knots.get(i)[1], der });
        }
        return pts;
    }

    private static JsonObject dither(String id, double amount, double wavelength, ToIntFunction<String> octave) {
        return Dj.mul(Dj.noise(id, Fields.scaleForWavelength(octave.applyAsInt(id), wavelength)), amount);
    }

    static JsonObject temperatureField(WfConfig c, Object lat, ToIntFunction<String> octave) {
        JsonElement base = Dj.spline(lat, knotPoints(c.temperatureKnots()));
        if (c.tempDither > 0) {
            base = Dj.add(base, dither("minecraft:temperature", c.tempDither, c.ditherWavelength, octave));
        }
        return Dj.flatCache(Dj.cache2d(Dj.clamp(base, -1.0, 1.0)));
    }

    /** Hadley base plus clamped height-above-sea (added, not multiplied: lowlands stay wet). */
    static JsonObject moistureField(WfConfig c, Object lat, @Nullable Object elevation, ToIntFunction<String> octave) {
        JsonElement base = Dj.spline(lat, knotPoints(c.moistureKnots()));
        if (elevation != null && c.orographic > 0) {
            JsonObject aboveSea = Dj.mul(Dj.add(elevation, -Relief.SEA_TOPO), Relief.BLOCKS_PER_TOPO / OROGRAPHIC_SPAN);
            base = Dj.add(base, Dj.mul(Dj.clamp(aboveSea, 0.0, 1.0), c.orographic));
        }
        if (c.moistDither > 0) {
            base = Dj.add(base, dither("minecraft:vegetation", c.moistDither, c.ditherWavelength, octave));
        }
        return Dj.flatCache(Dj.cache2d(Dj.clamp(base, -1.0, 1.0)));
    }

    /** Knot table's spline (float32, as MC) at latitudes. */
    public static double[] sampleProfile(List<double[]> knots, double[] lats) {
        List<double[]> pts = knotPoints(knots);
        double[] out = new double[lats.length];
        for (int i = 0; i < lats.length; i++) {
            out[i] = evalSpline32((float) lats[i], pts);
        }
        return out;
    }

    private static float evalSpline32(float f, List<double[]> pts) {
        int n = pts.size();
        int idx = 0;
        while (idx < n && !(f < (float) pts.get(idx)[0])) {
            idx++;
        }
        int i = idx - 1;
        if (i < 0) {
            return ext(pts.get(0), f);
        }
        if (i == n - 1) {
            return ext(pts.get(n - 1), f);
        }
        float l0 = (float) pts.get(i)[0], l1 = (float) pts.get(i + 1)[0];
        float t = (f - l0) / (l1 - l0);
        float v0 = (float) pts.get(i)[1], v1 = (float) pts.get(i + 1)[1];
        float d0 = (float) pts.get(i)[2], d1 = (float) pts.get(i + 1)[2];
        float k = d0 * (l1 - l0) - (v1 - v0);
        float m = -d1 * (l1 - l0) + (v1 - v0);
        return lerp(t, v0, v1) + t * (1 - t) * lerp(t, k, m);
    }

    private static float ext(double[] p, float f) {
        float d = (float) p[2];
        return d == 0 ? (float) p[1] : (float) p[1] + d * (f - (float) p[0]);
    }

    private static float lerp(float t, float a, float b) {
        return a + t * (b - a);
    }
}
