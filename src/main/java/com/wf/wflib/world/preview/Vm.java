package com.wf.wflib.world.preview;

import net.minecraft.util.Mth;

/**
 * Preview VM opcodes + MC-exact arithmetic. Layout {@code op dst operands...}; {@code K} = constant pool index,
 * {@code @} = absolute pc. Mirrored by {@code assets/wflib/shaders/preview/vm.comp}: renumbering => edit both.
 */
final class Vm {

    static final int CONST = 1;          // dst K
    static final int ADD = 2;            // dst a b
    static final int MUL = 3;            // dst a b              a == 0 ? 0 : a*b
    static final int MIN = 4;            // dst a b K            a < K ? a : min(a, b)
    static final int MAX = 5;            // dst a b K
    static final int ADDK = 6;           // dst a K
    static final int MULK = 7;           // dst a K
    static final int ABS = 8;            // dst a   (ABS..TRUNC unary)
    static final int SQUARE = 9;
    static final int CUBE = 10;
    static final int HALF_NEG = 11;
    static final int QUARTER_NEG = 12;
    static final int SQUEEZE = 13;
    static final int CLAMP = 14;         // dst a K(min, max)
    static final int SQRT_S = 15;
    static final int FLOOR = 16;
    static final int CEIL = 17;
    static final int SIN = 18;
    static final int COS = 19;
    static final int SNAP4 = 20;
    static final int TRUNC = 21;
    static final int YGRAD = 22;         // dst y K(fromY, toY, fromV, toV)
    static final int NOISE = 23;         // dst x y z noise K(xzScale, yScale)
    static final int SHIFTED = 24;       // dst x y z sx sy sz noise K(xzScale, yScale)
    static final int SHIFT3 = 25;        // dst a b c noise      noise(a/4, b/4, c/4)*4
    static final int WEIRD = 26;         // dst x y z in noise type(1|2)
    static final int BLENDED = 27;       // dst x y z blended
    static final int SKELETON = 28;      // dst x z K(skeleton table)
    static final int DISTANCE = 29;      // dst x z K(x, z, scale, chebyshev)
    static final int JAVA = 30;          // dst x y z obj        CPU only
    static final int SPLINE_LEAF = 31;   // dst coord K(spline)
    static final int SPLINE_SEG = 32;    // dst coord K(spline)  dst = interval start, -1..n-1
    static final int SKIP_UNLESS = 33;   // idx n point @
    static final int SPLINE_MIX = 34;    // dst coord idx K(spline) n r0..r(n-1)    r < 0 => K value
    static final int JMP = 35;           // @
    static final int JNR = 36;           // a K @                !(K0 <= a < K1)
    static final int JNIR = 37;          // a K @                !(K0 <= a <= K1)
    static final int JNLE = 38;          // a K @                !(a <= K)
    static final int JNGE = 39;          // a K @                !(a >= K)
    static final int MIXLERP = 40;       // dst in a b
    static final int JZ_SET = 41;        // dst a @              a == 0 => dst = 0
    static final int JLT_MOV = 42;       // dst a K @            a < K => dst = a
    static final int JGT_MOV = 43;       // dst a K @
    static final int MOV = 44;           // dst a
    static final int INTERP = 45;        // dst slot             lerp(t, lo[slot], hi[slot])
    static final int OUT = 46;           // slot a

    /** Spline pool layout: {@code n, locations[n], derivatives[n], values[n]}. */
    static final int SPLINE_LOC = 1;

    private Vm() {}

    private static final int[] LENGTH = new int[OUT + 1];

    static {
        for (int op = ABS; op <= TRUNC; op++) {
            LENGTH[op] = 3;
        }
        int[][] fixed = { { CONST, 3 }, { ADD, 4 }, { MUL, 4 }, { MIN, 5 }, { MAX, 5 }, { ADDK, 4 }, { MULK, 4 },
                { CLAMP, 4 }, { YGRAD, 4 }, { NOISE, 7 }, { SHIFTED, 10 }, { SHIFT3, 6 }, { WEIRD, 8 },
                { BLENDED, 6 }, { SKELETON, 5 }, { DISTANCE, 5 }, { JAVA, 6 }, { SPLINE_LEAF, 4 },
                { SPLINE_SEG, 4 }, { SKIP_UNLESS, 5 }, { JMP, 2 }, { JNR, 4 }, { JNIR, 4 }, { JNLE, 4 }, { JNGE, 4 },
                { MIXLERP, 5 }, { JZ_SET, 4 }, { JLT_MOV, 5 }, { JGT_MOV, 5 }, { MOV, 3 }, { INTERP, 3 },
                { OUT, 3 } };
        for (int[] f : fixed) {
            LENGTH[f[0]] = f[1];
        }
    }

    static int length(int[] code, int pc) {
        int op = code[pc];
        if (op == SPLINE_MIX) {
            return 6 + code[pc + 5];
        }
        if (op <= 0 || op >= LENGTH.length || LENGTH[op] == 0) {
            throw new IllegalStateException("bad opcode " + op + " at " + pc);
        }
        return LENGTH[op];
    }

    static double arith(DfGraph.Op op, double a, double b, double[] k) {
        return switch (op) {
            case ADD -> a + b;
            case MUL -> a == 0.0 ? 0.0 : a * b;
            case MIN -> a < k[0] ? a : Math.min(a, b);
            case MAX -> a > k[0] ? a : Math.max(a, b);
            case ADDK -> a + k[0];
            case MULK -> a * k[0];
            case ABS -> Math.abs(a);
            case SQUARE -> a * a;
            case CUBE -> a * a * a;
            case HALF_NEG -> a > 0.0 ? a : a * 0.5;
            case QUARTER_NEG -> a > 0.0 ? a : a * 0.25;
            case SQUEEZE -> squeeze(a);
            case CLAMP -> Mth.clamp(a, k[0], k[1]);
            case SQRT_S -> sqrtSigned(a);
            case FLOOR -> Math.floor(a);
            case CEIL -> Math.ceil(a);
            case SIN -> Math.sin(a);
            case COS -> Math.cos(a);
            case SNAP4 -> (double) (((int) a) & ~3);
            case TRUNC -> (double) (int) a;
            default -> throw new IllegalArgumentException(op.name());
        };
    }

    static double squeeze(double v) {
        double d = Mth.clamp(v, -1.0, 1.0);
        return d / 2.0 - d * d * d / 24.0;
    }

    static double sqrtSigned(double v) {
        if (v == 0) {
            return 0;
        }
        return v > 0 ? Math.sqrt(v) : -Math.sqrt(-v);
    }

    static double yGradient(double y, double fromY, double toY, double fromV, double toV) {
        return Mth.clampedMap(y, fromY, toY, fromV, toV);
    }

    /** {@code NoiseRouterData.QuantizedSpaghettiRarity}: type 1 = 3D, type 2 = 2D. */
    static double rarity(int type, double v) {
        if (type == 1) {
            if (v < -0.5) {
                return 0.75;
            } else if (v < 0.0) {
                return 1.0;
            } else {
                return v < 0.5 ? 1.5 : 2.0;
            }
        }
        if (v < -0.75) {
            return 0.5;
        } else if (v < -0.5) {
            return 0.75;
        } else if (v < 0.5) {
            return 1.0;
        } else {
            return v < 0.75 ? 2.0 : 3.0;
        }
    }

    static double distance(double x, double z, double cx, double cz, double scale, boolean chebyshev) {
        double dx = x + -cx;
        double dz = z + -cz;
        if (chebyshev) {
            return Math.max(Math.abs(dx), Math.abs(dz)) * scale;
        }
        return Math.sqrt(dx * dx + dz * dz) * scale;
    }

    /** {@code CubicSpline.Multipoint.findIntervalStart}: -1..n-1. */
    static int interval(double[] pool, int base, float c) {
        int n = (int) pool[base];
        int lo = 0;
        int len = n;
        while (len > 0) {
            int half = len / 2;
            int mid = lo + half;
            if (c < (float) pool[base + SPLINE_LOC + mid]) {
                len = half;
            } else {
                lo = mid + 1;
                len -= half + 1;
            }
        }
        return lo - 1;
    }

    static boolean needs(int idx, int n, int point) {
        if (idx < 0) {
            return point == 0;
        }
        if (idx >= n - 1) {
            return point == n - 1;
        }
        return point == idx || point == idx + 1;
    }

    /** Spline value given its interval and the (float) values of the points it reads. */
    static float splineFinish(double[] pool, int base, float c, int i, float vi, float vi1) {
        int n = (int) pool[base];
        int loc = base + SPLINE_LOC;
        int der = loc + n;
        if (i < 0) {
            return extend(c, (float) pool[loc], vi, (float) pool[der]);
        }
        if (i == n - 1) {
            return extend(c, (float) pool[loc + i], vi, (float) pool[der + i]);
        }
        float f1 = (float) pool[loc + i];
        float f2 = (float) pool[loc + i + 1];
        float f3 = (c - f1) / (f2 - f1);
        float f4 = (float) pool[der + i];
        float f5 = (float) pool[der + i + 1];
        float f8 = f4 * (f2 - f1) - (vi1 - vi);
        float f9 = -f5 * (f2 - f1) + (vi1 - vi);
        return Mth.lerp(f3, vi, vi1) + f3 * (1.0F - f3) * Mth.lerp(f3, f8, f9);
    }

    private static float extend(float c, float location, float value, float derivative) {
        return derivative == 0.0F ? value : value + derivative * (c - location);
    }

    /** All-constant spline over {@link DfGraph} layout {@code k = locations[n], derivatives[n]}. */
    static double splineConst(float c, double[] k, float[] values) {
        int n = values.length;
        double[] pool = new double[1 + 3 * n];
        pool[0] = n;
        System.arraycopy(k, 0, pool, 1, 2 * n);
        for (int i = 0; i < n; i++) {
            pool[1 + 2 * n + i] = values[i];
        }
        return splineLeaf(pool, 0, c);
    }

    static float splineLeaf(double[] pool, int base, float c) {
        int n = (int) pool[base];
        int i = interval(pool, base, c);
        int val = base + SPLINE_LOC + 2 * n;
        float vi = (float) pool[val + Math.max(i, 0)];
        float vi1 = i >= 0 && i < n - 1 ? (float) pool[val + i + 1] : 0.0F;
        return splineFinish(pool, base, c, i, vi, vi1);
    }
}
