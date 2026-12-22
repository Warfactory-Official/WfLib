package com.wf.wflib.world.gen;

/** Go {@code math/rand/v2}: PCG-DXSM source, Float64, IntN. */
final class GoRand {

    private long hi;
    private long lo;

    GoRand(long seed1, long seed2) {
        hi = seed1;
        lo = seed2;
    }

    /** roads.go newRand. */
    static GoRand of(long seed, long salt) {
        return new GoRand(seed ^ salt, 0x9E3779B97F4A7C15L ^ salt);
    }

    long uint64() {
        final long mulHi = 2549297995355413924L, mulLo = 4865540595714422341L;
        final long incHi = 6364136223846793005L, incLo = 1442695040888963407L;
        long h = Math.unsignedMultiplyHigh(lo, mulLo);
        long l = lo * mulLo;
        h += hi * mulLo + lo * mulHi;
        long sum = l + incLo;
        long carry = Long.compareUnsigned(sum, l) < 0 ? 1 : 0;
        l = sum;
        h = h + incHi + carry;
        lo = l;
        hi = h;
        final long cheapMul = 0xda942042e4dd58b5L;
        h ^= h >>> 32;
        h *= cheapMul;
        h ^= h >>> 48;
        h *= (l | 1);
        return h;
    }

    double float64() {
        return (double) ((uint64() << 11) >>> 11) / (double) (1L << 53);
    }

    int intN(int n) {
        if (n <= 0) {
            throw new IllegalArgumentException("invalid argument to IntN");
        }
        long un = n;
        if ((un & (un - 1)) == 0) {
            return (int) (uint64() & (un - 1));
        }
        long x = uint64();
        long h = Math.unsignedMultiplyHigh(x, un);
        long l = x * un;
        if (Long.compareUnsigned(l, un) < 0) {
            long thresh = Long.remainderUnsigned(-un, un);
            while (Long.compareUnsigned(l, thresh) < 0) {
                x = uint64();
                h = Math.unsignedMultiplyHigh(x, un);
                l = x * un;
            }
        }
        return (int) h;
    }
}
