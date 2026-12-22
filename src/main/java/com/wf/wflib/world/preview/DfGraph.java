package com.wf.wflib.world.preview;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

/**
 * Hash-consed density IR. Coordinates are values ({@link Op#BX}..{@link Op#BZ}); a context = coordinate triple.
 * Interning key = (op, inputs, constant bits, ref identity) => inlined router copies collapse to the DAG.
 */
final class DfGraph {

    enum Op {
        BX, BY, BZ, CONST,
        ADD, MUL, MIN, MAX, ADDK, MULK,
        ABS, SQUARE, CUBE, HALF_NEG, QUARTER_NEG, SQUEEZE, CLAMP,
        SQRT_S, FLOOR, CEIL, SIN, COS, SNAP4, TRUNC,
        YGRAD, NOISE, SHIFTED, SHIFT3, WEIRD, BLENDED, SKELETON, DISTANCE, JAVA,
        SPLINE, RANGE, SELECT, MIX, INTERP;

        boolean heavyLeaf() {
            return switch (this) {
                case NOISE, SHIFTED, SHIFT3, WEIRD, BLENDED, SKELETON, JAVA, SPLINE -> true;
                default -> false;
            };
        }
    }

    static final class Node {
        final int id;
        final Op op;
        final int[] in;
        final double[] k;
        final Object ref;
        final boolean yDep;
        final boolean heavy;

        Node(int id, Op op, int[] in, double[] k, Object ref, boolean yDep, boolean heavy) {
            this.id = id;
            this.op = op;
            this.in = in;
            this.k = k;
            this.ref = ref;
            this.yDep = yDep;
            this.heavy = heavy;
        }

        boolean isConst() {
            return op == Op.CONST;
        }

        double value() {
            return k[0];
        }
    }

    private record Key(Op op, int[] in, long[] k, Object ref) {

        @Override
        public boolean equals(Object o) {
            return o instanceof Key other && op == other.op && ref == other.ref && Arrays.equals(in, other.in)
                    && Arrays.equals(k, other.k);
        }

        @Override
        public int hashCode() {
            return ((op.ordinal() * 31 + Arrays.hashCode(in)) * 31 + Arrays.hashCode(k)) * 31
                    + System.identityHashCode(ref);
        }
    }

    private static final int[] NO_IN = {};
    private static final double[] NO_K = {};

    private final List<Node> nodes = new ArrayList<>();
    private final HashMap<Key, Integer> intern = new HashMap<>();
    final int bx;
    final int by;
    final int bz;
    final int zero;

    DfGraph() {
        bx = raw(Op.BX, NO_IN, NO_K, null);
        by = raw(Op.BY, NO_IN, NO_K, null);
        bz = raw(Op.BZ, NO_IN, NO_K, null);
        zero = constant(0.0);
    }

    Node node(int id) {
        return nodes.get(id);
    }

    int size() {
        return nodes.size();
    }

    int constant(double v) {
        return raw(Op.CONST, NO_IN, new double[] { v }, null);
    }

    int add(Op op, int[] in, double[] k, Object ref) {
        int folded = fold(op, in, k == null ? NO_K : k);
        return folded >= 0 ? folded : raw(op, in, k == null ? NO_K : k, ref);
    }

    int unary(Op op, int a, double... k) {
        return add(op, new int[] { a }, k, null);
    }

    int binary(Op op, int a, int b, double... k) {
        return add(op, new int[] { a, b }, k, null);
    }

    private int raw(Op op, int[] in, double[] k, Object ref) {
        long[] bits = new long[k.length];
        for (int i = 0; i < k.length; i++) {
            bits[i] = Double.doubleToRawLongBits(k[i]);
        }
        Key key = new Key(op, in, bits, ref);
        Integer hit = intern.get(key);
        if (hit != null) {
            return hit;
        }
        boolean yDep = op == Op.BY;
        boolean heavy = op.heavyLeaf();
        for (int i : in) {
            Node n = nodes.get(i);
            yDep |= n.yDep;
            heavy |= n.heavy;
        }
        // interpolation of a column-constant child == the child, bitwise (lo + t*(hi-lo), hi == lo)
        if (op == Op.INTERP && !yDep) {
            return in[0];
        }
        int id = nodes.size();
        nodes.add(new Node(id, op, in, k, ref, yDep, heavy));
        intern.put(key, id);
        return id;
    }

    private boolean allConst(int[] in, int from, int to) {
        for (int i = from; i < to; i++) {
            if (!nodes.get(in[i]).isConst()) {
                return false;
            }
        }
        return true;
    }

    private int fold(Op op, int[] in, double[] k) {
        switch (op) {
            case ADD, MUL, MIN, MAX, ADDK, MULK, ABS, SQUARE, CUBE, HALF_NEG, QUARTER_NEG, SQUEEZE, CLAMP, SQRT_S,
                    FLOOR, CEIL, SIN, COS, SNAP4, TRUNC -> {
                if (op == Op.MUL && nodes.get(in[0]).isConst() && nodes.get(in[0]).value() == 0.0) {
                    return zero;
                }
                if (!allConst(in, 0, in.length)) {
                    return -1;
                }
                double a = nodes.get(in[0]).value();
                double b = in.length > 1 ? nodes.get(in[1]).value() : 0.0;
                return constant(Vm.arith(op, a, b, k));
            }
            case RANGE -> {
                Node input = nodes.get(in[0]);
                if (input.isConst()) {
                    double v = input.value();
                    return v >= k[0] && v < k[1] ? in[1] : in[2];
                }
                return in[1] == in[2] ? in[1] : -1;
            }
            case MIX -> {
                Node input = nodes.get(in[0]);
                if (input.isConst() && input.value() <= 0.0) {
                    return in[1];
                }
                if (input.isConst() && input.value() >= 1.0) {
                    return in[2];
                }
                return -1;
            }
            case SELECT -> {
                Node input = nodes.get(in[0]);
                if (!input.isConst()) {
                    return -1;
                }
                double v = input.value();
                for (int i = 0; i + 2 < in.length; i++) {
                    if (k[2 * i] <= v && v <= k[2 * i + 1]) {
                        return in[i + 2];
                    }
                }
                return in[1];
            }
            case SPLINE -> {
                if (!allConst(in, 0, in.length)) {
                    return -1;
                }
                int n = in.length - 1;
                float[] values = new float[n];
                for (int i = 0; i < n; i++) {
                    values[i] = (float) nodes.get(in[i + 1]).value();
                }
                return constant(Vm.splineConst((float) nodes.get(in[0]).value(), k, values));
            }
            default -> {
                return -1;
            }
        }
    }
}
