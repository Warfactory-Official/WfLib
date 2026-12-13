package com.wf.wflib.world.gen;

/** CPython {@code random.Random} (MT19937) for int seeds, as wfworld pyrand; libm calls via {@link GoMath}. */
final class PyRandom {

    private static final int N = 624, M = 397;

    private final int[] mt = new int[N];
    private int i;
    private double gaussNext;
    private boolean hasGauss;

    PyRandom(long seed) {
        long u = seed < 0 ? -seed : seed;
        int[] key = (u >>> 32) != 0 ? new int[] { (int) u, (int) (u >>> 32) } : new int[] { (int) u };
        initGenrand(19650218);
        int a = 1, b = 0;
        for (int k = Math.max(N, key.length); k > 0; k--) {
            mt[a] = (mt[a] ^ ((mt[a - 1] ^ (mt[a - 1] >>> 30)) * 1664525)) + key[b] + b;
            a++;
            b++;
            if (a >= N) {
                mt[0] = mt[N - 1];
                a = 1;
            }
            if (b >= key.length) {
                b = 0;
            }
        }
        for (int k = N - 1; k > 0; k--) {
            mt[a] = (mt[a] ^ ((mt[a - 1] ^ (mt[a - 1] >>> 30)) * 1566083941)) - a;
            a++;
            if (a >= N) {
                mt[0] = mt[N - 1];
                a = 1;
            }
        }
        mt[0] = 0x80000000;
    }

    private void initGenrand(int s) {
        mt[0] = s;
        for (int k = 1; k < N; k++) {
            mt[k] = 1812433253 * (mt[k - 1] ^ (mt[k - 1] >>> 30)) + k;
        }
        i = N;
    }

    private int next32() {
        if (i >= N) {
            for (int k = 0; k < N; k++) {
                int y = (mt[k] & 0x80000000) | (mt[(k + 1) % N] & 0x7fffffff);
                int v = mt[(k + M) % N] ^ (y >>> 1);
                if ((y & 1) != 0) {
                    v ^= 0x9908b0df;
                }
                mt[k] = v;
            }
            i = 0;
        }
        int y = mt[i++];
        y ^= y >>> 11;
        y ^= (y << 7) & 0x9d2c5680;
        y ^= (y << 15) & 0xefc60000;
        return y ^ (y >>> 18);
    }

    double random() {
        long a = (next32() & 0xFFFFFFFFL) >>> 5;
        long b = (next32() & 0xFFFFFFFFL) >>> 6;
        return (a * 67108864.0 + b) * (1.0 / 9007199254740992.0);
    }

    double uniform(double a, double b) {
        return a + (b - a) * random();
    }

    double gauss(double mu, double sigma) {
        double z;
        if (hasGauss) {
            z = gaussNext;
            hasGauss = false;
        } else {
            double x2pi = random() * (2.0 * Math.PI);
            double g2rad = Math.sqrt(-2.0 * GoMath.log(1.0 - random()));
            z = GoMath.cos(x2pi) * g2rad;
            gaussNext = GoMath.sin(x2pi) * g2rad;
            hasGauss = true;
        }
        return mu + z * sigma;
    }

    /** {@code _randbelow_with_getrandbits}, n < 2^31. */
    int below(int n) {
        int k = 32 - Integer.numberOfLeadingZeros(n);
        while (true) {
            int v = (int) ((next32() & 0xFFFFFFFFL) >>> (32 - k));
            if (v < n) {
                return v;
            }
        }
    }

    int randInt(int a, int b) {
        return a + below(b - a + 1);
    }
}
