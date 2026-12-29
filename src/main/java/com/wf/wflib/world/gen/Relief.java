package com.wf.wflib.world.gen;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import com.wf.wflib.world.api.Dj;

/**
 * Go relief.go. sloped_cheese = y_clamped_gradient(-64->512, 1.5->-2.5) + topography_final - 0.11; surface at zero:
 * y = 144 * topography + 136.16 + lift (3D cheese ignored).
 */
public final class Relief {

    private Relief() {}

    public static final double BLOCKS_PER_TOPO = 144.0;
    public static final double TOPO_Y0 = 136.16;
    public static final double STOCK_SEA_LEVEL_Y = 63.0;
    /** Go constant (63 - 136.16) / 144: exact rational, rounded once. */
    static final double SEA_TOPO = new BigDecimal("-73.16").divide(new BigDecimal(144), MathContext.DECIMAL128)
            .doubleValue();
    static final double OROGENY_BIAS_SPAN = 0.6;
    static final double OROGENY_MAX = 2.6;
    static final String INLAND = "inland";
    private static final double RANGE_WAVELENGTH = 9_000.0;
    private static final double SPUR_WAVELENGTH = 1_500.0;
    private static final double RANGE_UPLIFT = 225.0;
    /** Summit ceiling (absolute y): excess e above KNEE_Y -> e/(1+e/(CEILING_Y-KNEE_Y)); top slide y500..520. */
    public static final double KNEE_Y = 320.0;
    public static final double CEILING_Y = 480.0;
    /** Spline knots, blocks above KNEE_Y; last derivative flattens at CEILING_Y. */
    private static final double[] CEILING_EXCESS = { 0, 16, 40, 80, 140, 220, 340, 520, 800, 1250, 2000 };

    public static double surfaceY(double topo) {
        return topo * BLOCKS_PER_TOPO + TOPO_Y0;
    }

    /** Topography correction, exactly 0 below the knee. */
    static List<double[]> ceilingSpline(WfConfig c) {
        double knee = (KNEE_Y - c.lift() - TOPO_Y0) / BLOCKS_PER_TOPO;
        double d = CEILING_Y - KNEE_Y;
        List<double[]> pts = new ArrayList<>();
        for (double e : CEILING_EXCESS) {
            double r = 1 + e / d;
            pts.add(new double[] { knee + e / BLOCKS_PER_TOPO, (e / r - e) / BLOCKS_PER_TOPO, 1 / (r * r) - 1 });
        }
        pts.getLast()[2] = -1;
        return pts;
    }

    private record Wrap(String name, String target, Function<WfConfig, JsonElement> build,
            Predicate<WfConfig> isDefault, int priority) {}

    /** Priorities order lithostitched's wraps: continents (100) before any wrapper referencing it. */
    private static final List<Wrap> WRAPS = List.of(
            new Wrap("orogeny", "lithosphere:orogeny",
                    c -> Dj.clamp(Dj.add(orogeny(c), (c.mountainCoverage - 1.0) * OROGENY_BIAS_SPAN), 0.0,
                            OROGENY_MAX),
                    c -> Math.abs(c.mountainCoverage - 1.0) < 1e-9 && c.naturalRelief == 0, 200),
            new Wrap("valleys", "lithosphere:river_valleys", Relief::valleyWrapper, c -> c.naturalRelief == 0, 250),
            new Wrap("karst", "lithosphere:karst", c -> Dj.mul(Dj.marker(), 1 - 0.7 * c.naturalRelief),
                    c -> c.naturalRelief == 0, 260),
            new Wrap("cliffs", "lithosphere:coastal_cliffs",
                    c -> Dj.mul(Dj.marker(), c.cliffAmplitude * (1 - 0.7 * c.naturalRelief)),
                    c -> Math.abs(c.cliffAmplitude - 1.0) < 1e-9 && c.naturalRelief == 0, 300),
            // topography_mountains = basic_topography + term: subtracting basic isolates the term.
            new Wrap("mountains", "lithosphere:topography_mountains", c -> {
                String basic = "lithosphere:basic_topography";
                JsonElement term = Dj.add(Dj.marker(), Dj.mul(basic, -1.0));
                if (c.naturalRelief > 0) {
                    term = Dj.mul(term, 1 - 0.35 * c.naturalRelief);
                }
                return Dj.add(basic, Dj.mul(term, c.mountainAmplitude));
            }, c -> Math.abs(c.mountainAmplitude - 1.0) < 1e-9 && c.naturalRelief == 0, 400),
            // After lakes and karst: both scale the height they are given.
            new Wrap("ranges", "lithosphere:topography_rivers",
                    c -> Dj.add(Dj.marker(), Dj.mul(uplift(c), c.naturalRelief * c.mountainAmplitude)),
                    c -> c.naturalRelief == 0, 450),
            new Wrap("topography", "lithosphere:topography_final", Relief::topographyWrapper,
                    c -> Math.abs(c.landRelief - 1.0) < 1e-9 && Math.abs(c.landHeight) < 1e-9 && c.oceanDepth == 0,
                    500),
            new Wrap("ceiling", "lithosphere:topography_final",
                    c -> Dj.add(Dj.marker(), Dj.spline(Dj.marker(), ceilingSpline(c))), c -> false, 600));

    private static JsonElement orogeny(WfConfig c) {
        if (c.naturalRelief == 0) {
            return Dj.marker();
        }
        JsonElement natural = Dj.add(1.0, Dj.mul(ranges(c), 1.1));
        return c.naturalRelief == 1 ? natural
                : Dj.add(Dj.mul(Dj.marker(), 1 - c.naturalRelief), Dj.mul(natural, c.naturalRelief));
    }

    private static JsonElement riverDistance() {
        return Dj.abs(Dj.noise("lithosphere:rivers", 0.7));
    }

    /** |noise| in standard deviations, 0 on the crest line. */
    private static JsonElement ridge(WfConfig c, String name, double wavelength) {
        Fields.NoiseDef def = Fields.packNoises().get(name);
        return Dj.abs(Dj.mul(Dj.noise(c.namespace + ":" + name,
                Fields.scaleForWavelength(def.firstOctave(), wavelength)), 1 / def.std()));
    }

    /** 1 on a crest line, 0 on plains; crests = zero lines of one broad noise => unbroken. */
    private static JsonElement ranges(WfConfig c) {
        JsonElement crest = Dj.spline(ridge(c, "ranges", RANGE_WAVELENGTH), Dj.pts(new double[] { 0, 1, 0 },
                new double[] { 0.25, 0.76, -1.4 }, new double[] { 0.6, 0.32, -0.9 },
                new double[] { 1.1, 0.07, -0.15 }, new double[] { 1.7, 0, 0 }));
        JsonElement along = Dj.spline(Dj.noise("lithosphere:orogeny_variation", 0.1),
                Dj.pts(new double[] { -0.6, 0.6, 0 }, new double[] { 0.4, 1, 0 }));
        return Dj.mul(crest, along);
    }

    private static JsonElement uplift(WfConfig c) {
        // INLAND carries no coast noise: gating on continents alone stamps that noise into the ranges.
        JsonElement coast = Dj.mul(
                Dj.spline(c.namespace + ":" + INLAND, Dj.pts(new double[] { 0.4, 1, 0 },
                        new double[] { 0.65, 0.5, -2 }, new double[] { 0.9, 0.06, -0.5 }, new double[] { 1, 0, 0 })),
                Dj.spline(Fields.LITHO_CONTINENTS, Dj.pts(new double[] { 0.142, 0, 0 },
                        new double[] { 0.35, 1, 0 })));
        JsonElement river = Dj.spline(riverDistance(), Dj.pts(new double[] { 0.03, 0, 0 },
                new double[] { 0.25, 0.4, 1.4 }, new double[] { 0.7, 1, 0 }));
        JsonElement spurs = Dj.spline(ridge(c, "spurs", SPUR_WAVELENGTH), Dj.pts(new double[] { 0, 1, -0.35 },
                new double[] { 0.8, 0.6, -0.45 }, new double[] { 2, 0.35, 0 }));
        return Dj.mul(Dj.mul(Dj.mul(ranges(c), spurs), Dj.mul(coast, river)), RANGE_UPLIFT / BLOCKS_PER_TOPO);
    }

    /** Stock valley walls are terraces (>45 degrees); slopes replace them outside the channel. */
    private static JsonElement valleyWrapper(WfConfig c) {
        JsonElement slope = Dj.spline(riverDistance(), Dj.pts(new double[] { 0.04, -0.505, 0.4 },
                new double[] { 0.1, -0.46, 0.9 }, new double[] { 0.2, -0.36, 1.1 }, new double[] { 0.4, -0.1, 1.5 },
                new double[] { 0.7, 0.5, 2.4 }, new double[] { 1, 1.4, 3.5 }));
        JsonElement weight = Dj.mul(Dj.spline(riverDistance(),
                Dj.pts(new double[] { 0.04, 0, 0 }, new double[] { 0.09, 1, 0 })), c.naturalRelief);
        return Dj.flatCache(Dj.cache2d(Dj.add(Dj.marker(),
                Dj.mul(weight, Dj.add(slope, Dj.mul(Dj.marker(), -1.0))))));
    }

    /** land_relief scales height above sea; land_height lifts interior (gated on continents); ocean_depth sinks floor. */
    private static JsonElement topographyWrapper(WfConfig c) {
        JsonElement node = Dj.marker();
        if (Math.abs(c.landRelief - 1.0) > 1e-9) {
            JsonObject aboveSea = Dj.max(Dj.add(node, -SEA_TOPO), 0.0);
            node = Dj.add(node, Dj.mul(aboveSea, c.landRelief - 1.0));
        }
        if (Math.abs(c.landHeight) > 1e-9) {
            JsonObject gate = Dj.spline(Fields.LITHO_CONTINENTS, Dj.pts(new double[] { 0.142, 0.0, 0.0 },
                    new double[] { 0.300, 1.0, 0.0 }, new double[] { 1.2, 1.0, 0.0 }));
            node = Dj.add(node, Dj.mul(gate, c.landHeight / BLOCKS_PER_TOPO));
        }
        if (c.oceanDepth != 0) {
            JsonObject gate = Dj.spline(Fields.LITHO_CONTINENTS, Dj.pts(new double[] { Fields.DEEP_OCEAN, 1.0, 0.0 },
                    new double[] { Fields.SHELF_EDGE, 0.0, 0.0 }));
            node = Dj.add(node, Dj.mul(gate, -c.oceanDepth / BLOCKS_PER_TOPO));
        }
        return node;
    }

    /** lithostitched worldgen_modifier entries; defaults emit nothing. */
    static Map<String, JsonElement> modifiers(WfConfig c) {
        Map<String, JsonElement> out = new LinkedHashMap<>();
        for (Wrap w : WRAPS) {
            if (w.isDefault.test(c)) {
                continue;
            }
            out.put("relief_" + w.name, Dj.obj("type", "lithostitched:wrap_density_function", "priority", w.priority,
                    "target_function", w.target, "wrapper_function", w.build.apply(c)));
        }
        return out;
    }
}
