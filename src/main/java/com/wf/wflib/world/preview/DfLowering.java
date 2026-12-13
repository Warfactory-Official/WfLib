package com.wf.wflib.world.preview;

import com.wf.wflib.world.density.ContinentSkeleton;
import com.wf.wflib.world.density.Distance;
import com.wf.wflib.world.preview.DfGraph.Op;

import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.CubicSpline;
import net.minecraft.util.InclusiveRange;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.synth.BlendedNoise;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

import java.lang.reflect.InvocationTargetException;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Wired density function -> {@link DfGraph}. NoiseChunk semantics ({@code chunk}): interpolated -> INTERP,
 * flat_cache -> (snap4 x, 0, snap4 z); both only in the column's own context, else identity (NoiseChunk wrappers
 * fall through to the filler for foreign contexts). Unknown types -> {@link Op#JAVA} (CPU only).
 */
final class DfLowering {

    private record Ctx(int x, int y, int z, boolean chunk, boolean base) {}

    final DfGraph g;
    /** JAVA-lowered type -> count. */
    final Map<String, Integer> unsupported = new TreeMap<>();
    private final HashMap<Ctx, IdentityHashMap<Object, Integer>> memo = new HashMap<>();

    DfLowering(DfGraph g) {
        this.g = g;
    }

    int lower(DensityFunction df, boolean chunk) {
        return lower(df, new Ctx(g.bx, g.by, g.bz, chunk, true));
    }

    private int lower(DensityFunction df, Ctx c) {
        var m = memo.computeIfAbsent(c, k -> new IdentityHashMap<>());
        Integer hit = m.get(df);
        if (hit != null) {
            return hit;
        }
        int id = lowerNew(df, c);
        m.put(df, id);
        return id;
    }

    private int lowerNew(DensityFunction df, Ctx c) {
        if (df instanceof DensityFunctions.HolderHolder h) {
            return lower(h.function().value(), c);
        }
        if (df instanceof DensityFunctions.Marker marker) {
            DensityFunction child = marker.wrapped();
            return switch (marker.type()) {
                case Interpolated -> c.chunk && c.base ? g.unary(Op.INTERP, lower(child, c)) : lower(child, c);
                case FlatCache -> c.chunk && c.base
                        ? lower(child, new Ctx(g.unary(Op.SNAP4, c.x), g.zero, g.unary(Op.SNAP4, c.z), true, false))
                        : lower(child, c);
                default -> lower(child, c);
            };
        }
        if (df instanceof DensityFunctions.Constant k) {
            return g.constant(k.value());
        }
        if (df instanceof DensityFunctions.Ap2 ap) {
            int a = lower(ap.argument1(), c);
            int b = lower(ap.argument2(), c);
            return switch (ap.type()) {
                case ADD -> g.binary(Op.ADD, a, b);
                case MUL -> g.binary(Op.MUL, a, b);
                case MIN -> g.binary(Op.MIN, a, b, ap.argument2().minValue());
                case MAX -> g.binary(Op.MAX, a, b, ap.argument2().maxValue());
            };
        }
        if (df instanceof DensityFunctions.MulOrAdd m) {
            int a = lower(m.input(), c);
            return g.unary(m.specificType() == DensityFunctions.MulOrAdd.Type.MUL ? Op.MULK : Op.ADDK, a,
                    m.argument());
        }
        if (df instanceof DensityFunctions.Mapped m) {
            int a = lower(m.input(), c);
            return g.unary(switch (m.type()) {
                case ABS -> Op.ABS;
                case SQUARE -> Op.SQUARE;
                case CUBE -> Op.CUBE;
                case HALF_NEGATIVE -> Op.HALF_NEG;
                case QUARTER_NEGATIVE -> Op.QUARTER_NEG;
                case SQUEEZE -> Op.SQUEEZE;
            }, a);
        }
        if (df instanceof DensityFunctions.Clamp clamp) {
            return g.unary(Op.CLAMP, lower(clamp.input(), c), clamp.minValue(), clamp.maxValue());
        }
        if (df instanceof DensityFunctions.RangeChoice r) {
            return g.add(Op.RANGE, new int[] { lower(r.input(), c), lower(r.whenInRange(), c),
                    lower(r.whenOutOfRange(), c) }, new double[] { r.minInclusive(), r.maxExclusive() }, null);
        }
        if (df instanceof DensityFunctions.Noise n) {
            NormalNoise noise = n.noise().noise();
            if (noise == null) {
                return g.zero;
            }
            return g.add(Op.NOISE, new int[] { c.x, n.yScale() == 0.0 ? g.zero : c.y, c.z },
                    new double[] { n.xzScale(), n.yScale() }, noise);
        }
        if (df instanceof DensityFunctions.ShiftedNoise n) {
            NormalNoise noise = n.noise().noise();
            if (noise == null) {
                return g.zero;
            }
            return g.add(Op.SHIFTED, new int[] { c.x, n.yScale() == 0.0 ? g.zero : c.y, c.z, lower(n.shiftX(), c),
                    lower(n.shiftY(), c), lower(n.shiftZ(), c) }, new double[] { n.xzScale(), n.yScale() }, noise);
        }
        if (df instanceof DensityFunctions.ShiftA s) {
            return shift(s.offsetNoise().noise(), c.x, g.zero, c.z);
        }
        if (df instanceof DensityFunctions.ShiftB s) {
            return shift(s.offsetNoise().noise(), c.z, c.x, g.zero);
        }
        if (df instanceof DensityFunctions.Shift s) {
            return shift(s.offsetNoise().noise(), c.x, c.y, c.z);
        }
        if (df instanceof DensityFunctions.YClampedGradient y) {
            return g.add(Op.YGRAD, new int[] { c.y }, new double[] { y.fromY(), y.toY(), y.fromValue(), y.toValue() },
                    null);
        }
        if (df instanceof DensityFunctions.WeirdScaledSampler w) {
            NormalNoise noise = w.noise().noise();
            if (noise == null) {
                return g.zero;
            }
            int type = w.rarityValueMapper() == DensityFunctions.WeirdScaledSampler.RarityValueMapper.TYPE1 ? 1 : 2;
            return g.add(Op.WEIRD, new int[] { c.x, c.y, c.z, lower(w.input(), c) }, new double[] { type }, noise);
        }
        if (df instanceof BlendedNoise b) {
            return g.add(Op.BLENDED, new int[] { c.x, c.y, c.z }, null, b);
        }
        if (df instanceof DensityFunctions.BlendAlpha) {
            return g.constant(1.0);
        }
        if (df instanceof DensityFunctions.BlendOffset || df instanceof DensityFunctions.BeardifierMarker) {
            return g.zero;
        }
        if (df instanceof DensityFunctions.BlendDensity b) {
            return lower(b.input(), c);
        }
        if (df instanceof DensityFunctions.Spline s) {
            return spline(s.spline(), c);
        }
        if (df instanceof ContinentSkeleton s) {
            return g.add(Op.SKELETON, new int[] { c.x, c.z }, null, s);
        }
        if (df instanceof Distance d) {
            return g.add(Op.DISTANCE, new int[] { c.x, c.z },
                    new double[] { d.x(), d.z(), d.scale(), d.chebyshev() ? 1.0 : 0.0 }, null);
        }
        if (df instanceof DensityFunctions.EndIslandDensityFunction) {
            return java(df, c.x, g.zero, c.z);
        }
        int litho = lithostitched(df, c);
        return litho >= 0 ? litho : java(df, c.x, c.y, c.z);
    }

    private int shift(NormalNoise noise, int a, int b, int c) {
        return noise == null ? g.zero : g.add(Op.SHIFT3, new int[] { a, b, c }, null, noise);
    }

    private int java(DensityFunction df, int x, int y, int z) {
        unsupported.merge(typeName(df), 1, Integer::sum);
        return g.add(Op.JAVA, new int[] { x, y, z }, null, df);
    }

    static String typeName(DensityFunction df) {
        ResourceLocation key = BuiltInRegistries.DENSITY_FUNCTION_TYPE.getKey(df.codec().codec());
        return key != null ? key.toString() : df.getClass().getName();
    }

    private int spline(CubicSpline<DensityFunctions.Spline.Point, DensityFunctions.Spline.Coordinate> s, Ctx c) {
        var m = memo.computeIfAbsent(c, k -> new IdentityHashMap<>());
        Integer hit = m.get(s);
        if (hit != null) {
            return hit;
        }
        int id;
        if (s instanceof CubicSpline.Constant<?, ?> k) {
            id = g.constant(k.value());
        } else {
            var mp = (CubicSpline.Multipoint<DensityFunctions.Spline.Point, DensityFunctions.Spline.Coordinate>) s;
            int n = mp.locations().length;
            int[] in = new int[n + 1];
            in[0] = lower(mp.coordinate().function().value(), c);
            double[] k = new double[2 * n];
            for (int i = 0; i < n; i++) {
                in[i + 1] = spline(mp.values().get(i), c);
                k[i] = mp.locations()[i];
                k[n + i] = mp.derivatives()[i];
            }
            id = g.add(Op.SPLINE, in, k, null);
        }
        m.put(s, id);
        return id;
    }

    /** Lithostitched types by registry key + public accessors: no compile dependency, 1.7.13 == 1.8 names. */
    private int lithostitched(DensityFunction df, Ctx c) {
        if (df.getClass().getSimpleName().equals("MergedDensityFunction")) {
            return lower((DensityFunction) call(df, "full"), c);
        }
        ResourceLocation key = BuiltInRegistries.DENSITY_FUNCTION_TYPE.getKey(df.codec().codec());
        if (key == null || !key.getNamespace().equals("lithostitched")) {
            return -1;
        }
        return switch (key.getPath()) {
            case "axis" -> switch ((Direction.Axis) call(df, "axis")) {
                case X -> c.x;
                case Y -> c.y;
                case Z -> c.z;
            };
            case "sqrt" -> g.unary(Op.SQRT_S, arg(df, "argument", c));
            case "floor" -> g.unary(Op.FLOOR, arg(df, "argument", c));
            case "ceil" -> g.unary(Op.CEIL, arg(df, "argument", c));
            case "sin" -> g.unary(Op.SIN, arg(df, "argument", c));
            case "cos" -> g.unary(Op.COS, arg(df, "argument", c));
            case "mix" -> g.add(Op.MIX, new int[] { arg(df, "input", c), arg(df, "argument1", c),
                    arg(df, "argument2", c) }, null, null);
            case "select" -> {
                List<?> selections = (List<?>) call(df, "selections");
                int[] in = new int[selections.size() + 2];
                double[] k = new double[selections.size() * 2];
                in[0] = arg(df, "input", c);
                in[1] = arg(df, "fallback", c);
                for (int i = 0; i < selections.size(); i++) {
                    Object s = selections.get(i);
                    InclusiveRange<?> range = (InclusiveRange<?>) call(s, "range");
                    k[2 * i] = (Double) range.minInclusive();
                    k[2 * i + 1] = (Double) range.maxInclusive();
                    in[i + 2] = lower((DensityFunction) call(s, "function"), c);
                }
                yield g.add(Op.SELECT, in, k, null);
            }
            case "shift" -> {
                int x = g.unary(Op.TRUNC, g.binary(Op.ADD, c.x, arg(df, "shiftX", c)));
                int y = g.unary(Op.TRUNC, g.binary(Op.ADD, c.y, arg(df, "shiftY", c)));
                int z = g.unary(Op.TRUNC, g.binary(Op.ADD, c.z, arg(df, "shiftZ", c)));
                yield lower((DensityFunction) call(df, "input"), new Ctx(x, y, z, c.chunk, false));
            }
            default -> -1;
        };
    }

    private int arg(Object df, String accessor, Ctx c) {
        return lower((DensityFunction) call(df, accessor), c);
    }

    private static Object call(Object target, String accessor) {
        try {
            return target.getClass().getMethod(accessor).invoke(target);
        } catch (NoSuchMethodException | IllegalAccessException e) {
            throw new IllegalStateException(target.getClass().getName() + "." + accessor + ": " + e, e);
        } catch (InvocationTargetException e) {
            throw new IllegalStateException(target.getClass().getName() + "." + accessor, e.getCause());
        }
    }
}
