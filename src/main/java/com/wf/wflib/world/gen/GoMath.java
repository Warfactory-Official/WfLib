package com.wf.wflib.world.gen;

import java.math.BigDecimal;
import java.math.MathContext;

/** Go 1.27 linux/amd64 {@code math}: asm Hypot/Log, Cephes Sin/Cos/Atan. StrictMath differs by ulps => layout drifts. */
final class GoMath {

    private GoMath() {}

    private static final BigDecimal PI_EXACT = new BigDecimal(
            "3.14159265358979323846264338327950288419716939937510582097494459");
    /** Go constant {@code 4/Pi}: exact, then rounded once. */
    static final double FOUR_OVER_PI = new BigDecimal(4).divide(PI_EXACT, MathContext.DECIMAL128).doubleValue();

    static double hypot(double p, double q) {
        p = Math.abs(p);
        q = Math.abs(q);
        if (Double.isNaN(p) || Double.isNaN(q) || Double.isInfinite(p) || Double.isInfinite(q)) {
            return Double.isInfinite(p) || Double.isInfinite(q) ? Double.POSITIVE_INFINITY : Double.NaN;
        }
        if (p == 0 && q == 0) {
            return 0;
        }
        double hi = Math.max(p, q);
        double lo = Math.min(p, q);
        lo /= hi;
        return hi * Math.sqrt(1.0 + lo * lo);
    }

    private static final double LN2_HI = 6.93147180369123816490e-01;
    private static final double LN2_LO = 1.90821492927058770002e-10;
    private static final double L1 = 6.666666666666735130e-01;
    private static final double L2 = 3.999999999940941908e-01;
    private static final double L3 = 2.857142874366239149e-01;
    private static final double L4 = 2.222219843214978396e-01;
    private static final double L5 = 1.818357216161805012e-01;
    private static final double L6 = 1.531383769920937332e-01;
    private static final double L7 = 1.479819860511658591e-01;
    private static final double H_SQRT2 = 7.07106781186547524401e-01;

    /** log_amd64.s; subnormals take the asm's bit path too. */
    static double log(double x) {
        long bits = Double.doubleToRawLongBits(x);
        if ((bits & ~(1L << 63)) == 0) {
            return Double.NEGATIVE_INFINITY;
        }
        if (bits < 0) {
            return Double.NaN;
        }
        if (bits >= 0x7FF0000000000000L) {
            return x;
        }
        double f1 = Double.longBitsToDouble((bits & 0x000FFFFFFFFFFFFFL) | 0x3FE0000000000000L);
        double k = (int) ((bits >>> 52) & 0x7FF) - 0x3FE;
        double t = f1 <= H_SQRT2 ? 1.0 : 0.0; // asm cmpnlt: <=, not Go source <
        k -= t;
        f1 *= t + 1.0;
        double f = f1 - 1.0;
        double s = f / (2.0 + f);
        double s2 = s * s;
        double s4 = s2 * s2;
        double t1 = s2 * (((L7 * s4 + L5) * s4 + L3) * s4 + L1);
        double t2 = s4 * ((L6 * s4 + L4) * s4 + L2);
        double r = t1 + t2;
        double hfsq = 0.5 * f * f;
        return k * LN2_HI - ((hfsq - (s * (hfsq + r) + k * LN2_LO)) - f);
    }

    private static final double[] SIN = { 1.58962301576546568060e-10, -2.50507477628578072866e-8,
            2.75573136213857245213e-6, -1.98412698295895385996e-4, 8.33333333332211858878e-3,
            -1.66666666666666307295e-1 };
    private static final double[] COS = { -1.13585365213876817300e-11, 2.08757008419747316778e-9,
            -2.75573141792967388112e-7, 2.48015872888517045348e-5, -1.38888888888730564116e-3,
            4.16666666666665929218e-2 };
    private static final double PI4A = 7.85398125648498535156e-1;
    private static final double PI4B = 3.77489470793079817668e-8;
    private static final double PI4C = 2.69515142907905952645e-15;
    private static final double REDUCE_THRESHOLD = 1 << 29;

    static double cos(double x) {
        if (Double.isNaN(x) || Double.isInfinite(x)) {
            return Double.NaN;
        }
        boolean sign = false;
        x = Math.abs(x);
        if (x >= REDUCE_THRESHOLD) {
            throw new ArithmeticException("cos argument beyond Go trigReduce range: " + x);
        }
        long j = (long) (x * FOUR_OVER_PI);
        double y = j;
        if ((j & 1) == 1) {
            j++;
            y++;
        }
        j &= 7;
        double z = ((x - y * PI4A) - y * PI4B) - y * PI4C;
        if (j > 3) {
            j -= 4;
            sign = !sign;
        }
        if (j > 1) {
            sign = !sign;
        }
        double zz = z * z;
        y = j == 1 || j == 2 ? z + z * zz * sinPoly(zz) : 1.0 - 0.5 * zz + zz * zz * cosPoly(zz);
        return sign ? -y : y;
    }

    static double sin(double x) {
        if (x == 0 || Double.isNaN(x)) {
            return x;
        }
        if (Double.isInfinite(x)) {
            return Double.NaN;
        }
        boolean sign = false;
        if (x < 0) {
            x = -x;
            sign = true;
        }
        if (x >= REDUCE_THRESHOLD) {
            throw new ArithmeticException("sin argument beyond Go trigReduce range: " + x);
        }
        long j = (long) (x * FOUR_OVER_PI);
        double y = j;
        if ((j & 1) == 1) {
            j++;
            y++;
        }
        j &= 7;
        if (j > 3) {
            sign = !sign;
            j -= 4;
        }
        double z = ((x - y * PI4A) - y * PI4B) - y * PI4C;
        double zz = z * z;
        y = j == 1 || j == 2 ? 1.0 - 0.5 * zz + zz * zz * cosPoly(zz) : z + z * zz * sinPoly(zz);
        return sign ? -y : y;
    }

    private static double sinPoly(double zz) {
        return (((((SIN[0] * zz) + SIN[1]) * zz + SIN[2]) * zz + SIN[3]) * zz + SIN[4]) * zz + SIN[5];
    }

    private static double cosPoly(double zz) {
        return (((((COS[0] * zz) + COS[1]) * zz + COS[2]) * zz + COS[3]) * zz + COS[4]) * zz + COS[5];
    }

    private static double xatan(double x) {
        final double p0 = -8.750608600031904122785e-01, p1 = -1.615753718733365076637e+01,
                p2 = -7.500855792314704667340e+01, p3 = -1.228866684490136173410e+02,
                p4 = -6.485021904942025371773e+01, q0 = +2.485846490142306297962e+01,
                q1 = +1.650270098316988542046e+02, q2 = +4.328810604912902668951e+02,
                q3 = +4.853903996359136964868e+02, q4 = +1.945506571482613964425e+02;
        double z = x * x;
        z = z * ((((p0 * z + p1) * z + p2) * z + p3) * z + p4) / (((((z + q0) * z + q1) * z + q2) * z + q3) * z + q4);
        return x * z + x;
    }

    private static double satan(double x) {
        final double morebits = 6.123233995736765886130e-17, tan3pio8 = 2.41421356237309504880;
        if (x <= 0.66) {
            return xatan(x);
        }
        if (x > tan3pio8) {
            return Math.PI / 2 - xatan(1 / x) + morebits;
        }
        return Math.PI / 4 + xatan((x - 1) / (x + 1)) + 0.5 * morebits;
    }

    static double atan(double x) {
        if (x == 0) {
            return x;
        }
        return x > 0 ? satan(x) : -satan(-x);
    }

    static double atan2(double y, double x) {
        if (Double.isNaN(y) || Double.isNaN(x)) {
            return Double.NaN;
        }
        if (y == 0) {
            return x >= 0 && !signbit(x) ? Math.copySign(0.0, y) : Math.copySign(Math.PI, y);
        }
        if (x == 0) {
            return Math.copySign(Math.PI / 2, y);
        }
        if (Double.isInfinite(x) || Double.isInfinite(y)) {
            throw new ArithmeticException("atan2 infinite argument");
        }
        double q = atan(y / x);
        if (x < 0) {
            return q <= 0 ? q + Math.PI : q - Math.PI;
        }
        return q;
    }

    private static boolean signbit(double x) {
        return Double.doubleToRawLongBits(x) < 0;
    }

    /** {@code math.RoundToEven}. */
    static double roundToEven(double v) {
        return Math.rint(v);
    }
}
