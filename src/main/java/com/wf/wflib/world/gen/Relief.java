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
                    c -> Dj.clamp(Dj.add(Dj.marker(), (c.mountainCoverage - 1.0) * OROGENY_BIAS_SPAN), 0.0,
                            OROGENY_MAX),
                    c -> Math.abs(c.mountainCoverage - 1.0) < 1e-9, 200),
            new Wrap("cliffs", "lithosphere:coastal_cliffs", c -> Dj.mul(Dj.marker(), c.cliffAmplitude),
                    c -> Math.abs(c.cliffAmplitude - 1.0) < 1e-9, 300),
            // topography_mountains = basic_topography + term: subtracting basic isolates the term.
            new Wrap("mountains", "lithosphere:topography_mountains", c -> {
                String basic = "lithosphere:basic_topography";
                return Dj.add(basic, Dj.mul(Dj.add(Dj.marker(), Dj.mul(basic, -1.0)), c.mountainAmplitude));
            }, c -> Math.abs(c.mountainAmplitude - 1.0) < 1e-9, 400),
            new Wrap("topography", "lithosphere:topography_final", Relief::topographyWrapper,
                    c -> Math.abs(c.landRelief - 1.0) < 1e-9 && Math.abs(c.landHeight) < 1e-9 && c.oceanDepth == 0,
                    500),
            new Wrap("ceiling", "lithosphere:topography_final",
                    c -> Dj.add(Dj.marker(), Dj.spline(Dj.marker(), ceilingSpline(c))), c -> false, 600));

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
