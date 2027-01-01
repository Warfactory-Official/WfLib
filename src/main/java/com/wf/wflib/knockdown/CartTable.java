package com.wf.wflib.knockdown;

/**
 * Centre of mass at constant height driven by the pressure point under the feet, preview control (Kajita et al. 2003).
 * Metres, seconds; axes 0 = x, 1 = z.
 */
final class CartTable {

    static final double HEIGHT = 0.9, DT = 0.025;
    static final int PREVIEW = 64;
    static final double OMEGA = Math.sqrt(9.81 / HEIGHT);

    private static final double TRACKING = 1.0, JERK = 1.0e-6;
    private static final int RICCATI = 500;
    private static final double PRESSURE_PER_JERK = DT * DT * DT / 6 - DT / (OMEGA * OMEGA);
    private static final double SUM_GAIN;
    private static final double[] STATE_GAIN = new double[3], PREVIEW_GAIN = new double[PREVIEW];

    static {
        double c = -1.0 / (OMEGA * OMEGA);
        double[][] a = {{1, DT, DT * DT / 2}, {0, 1, DT}, {0, 0, 1}};
        double[] b = {DT * DT * DT / 6, DT * DT / 2, DT};
        double[][] f = new double[4][4];
        double[] g = new double[4];
        f[0][0] = 1;
        g[0] = PRESSURE_PER_JERK;
        for (int i = 0; i < 3; i++) {
            f[0][i + 1] = a[0][i] + c * a[2][i];
            g[i + 1] = b[i];
            System.arraycopy(a[i], 0, f[i + 1], 1, 3);
        }
        double[][] p = new double[4][4];
        double[] k = new double[4];
        double s = 0;
        for (int n = 0; n < RICCATI; n++) {
            double[] gp = left(g, p);
            s = JERK + dot(gp, g);
            k = left(gp, f);
            for (int i = 0; i < 4; i++) {
                k[i] /= s;
            }
            double[][] next = new double[4][];
            for (int i = 0; i < 4; i++) {
                double[] column = {f[0][i], f[1][i], f[2][i], f[3][i]};
                next[i] = left(left(column, p), f);
                double gain = dot(left(column, p), g);
                for (int j = 0; j < 4; j++) {
                    next[i][j] -= gain * k[j];
                }
            }
            next[0][0] += TRACKING;
            p = next;
        }
        SUM_GAIN = k[0];
        System.arraycopy(k, 1, STATE_GAIN, 0, 3);
        double[][] closed = new double[4][4];
        for (int i = 0; i < 4; i++) {
            for (int j = 0; j < 4; j++) {
                closed[i][j] = f[i][j] - g[i] * k[j];
            }
        }
        // First sample: its error enters the sum directly.
        double[] ahead = left(p[0], closed);
        PREVIEW_GAIN[0] = SUM_GAIN;
        for (int n = 1; n < PREVIEW; n++) {
            PREVIEW_GAIN[n] = dot(ahead, g) / s;
            ahead = left(ahead, closed);
        }
    }

    final double[] x = new double[2], v = new double[2], a = new double[2];
    private final double[] sum = new double[2];

    double capture(int axis) {
        return x[axis] + v[axis] / OMEGA;
    }

    double pressure(int axis) {
        return x[axis] - a[axis] / (OMEGA * OMEGA);
    }

    /**
     * @param ref   wanted pressure point, {@code [axis][sample]}, {@code from} = the coming step
     * @param feet  support: segment {@code x0, z0, x1, z1}
     * @param reach of the pressure point around that segment
     */
    void step(double[][] ref, int from, double[] feet, double reach) {
        double[] p = new double[2], e = new double[2], coast = new double[2];
        for (int i = 0; i < 2; i++) {
            e[i] = pressure(i) - ref[i][from - 1];
            double u = -SUM_GAIN * (sum[i] + e[i]) - STATE_GAIN[0] * x[i] - STATE_GAIN[1] * v[i] - STATE_GAIN[2] * a[i];
            for (int n = 0; n < PREVIEW; n++) {
                u += PREVIEW_GAIN[n] * ref[i][from + n];
            }
            x[i] += DT * v[i] + DT * DT / 2 * a[i];
            v[i] += DT * a[i];
            coast[i] = pressure(i);
            p[i] = coast[i] + PRESSURE_PER_JERK * u;
        }
        double lx = feet[2] - feet[0], lz = feet[3] - feet[1], len = lx * lx + lz * lz;
        double t = len < 1.0e-9 ? 0 : Math.clamp(((p[0] - feet[0]) * lx + (p[1] - feet[1]) * lz) / len, 0.0, 1.0);
        double cx = feet[0] + lx * t, cz = feet[1] + lz * t, off = Math.hypot(p[0] - cx, p[1] - cz);
        if (off > reach) {
            p[0] = cx + (p[0] - cx) * reach / off;
            p[1] = cz + (p[1] - cz) * reach / off;
        } else {
            sum[0] += e[0];
            sum[1] += e[1];
        }
        for (int i = 0; i < 2; i++) {
            double u = (p[i] - coast[i]) / PRESSURE_PER_JERK;
            x[i] += DT * DT * DT / 6 * u;
            v[i] += DT * DT / 2 * u;
            a[i] += DT * u;
        }
    }

    void stop(int axis) {
        v[axis] = 0;
        a[axis] = 0;
    }

    private static double[] left(double[] row, double[][] m) {
        double[] out = new double[m[0].length];
        for (int i = 0; i < row.length; i++) {
            for (int j = 0; j < out.length; j++) {
                out[j] += row[i] * m[i][j];
            }
        }
        return out;
    }

    private static double dot(double[] p, double[] q) {
        double d = 0;
        for (int i = 0; i < p.length; i++) {
            d += p[i] * q[i];
        }
        return d;
    }
}
