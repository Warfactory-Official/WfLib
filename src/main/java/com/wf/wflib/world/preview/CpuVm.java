package com.wf.wflib.world.preview;

import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.synth.BlendedNoise;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

/** One thread's interpreter over a {@link VmProgram}; double registers, MC-exact (noises call MC instances). */
final class CpuVm {

    final VmProgram p;
    final double[] r;
    final double[] lo;
    final double[] hi;
    final double[] out;
    double t;
    private final int[] code;
    private final double[] k;
    private final NormalNoise[] noises;
    private final BlendedNoise[] blended;
    private final DensityFunction[] java;

    CpuVm(VmProgram p) {
        this.p = p;
        this.r = new double[p.regs];
        this.lo = new double[Math.max(1, p.interpSlots)];
        this.hi = new double[Math.max(1, p.interpSlots)];
        this.out = new double[Math.max(8, p.interpSlots)];
        this.code = p.code;
        this.k = p.pool;
        this.noises = p.noises;
        this.blended = p.blended;
        this.java = p.java;
    }

    void run(int stage) {
        run(p.start[stage], p.end[stage]);
    }

    private void run(int pc, int end) {
        final int[] c = code;
        final double[] r = this.r;
        final double[] k = this.k;
        while (pc < end) {
            switch (c[pc]) {
                case Vm.CONST -> {
                    r[c[pc + 1]] = k[c[pc + 2]];
                    pc += 3;
                }
                case Vm.ADD -> {
                    r[c[pc + 1]] = r[c[pc + 2]] + r[c[pc + 3]];
                    pc += 4;
                }
                case Vm.MUL -> {
                    double a = r[c[pc + 2]];
                    r[c[pc + 1]] = a == 0.0 ? 0.0 : a * r[c[pc + 3]];
                    pc += 4;
                }
                case Vm.MIN -> {
                    double a = r[c[pc + 2]];
                    r[c[pc + 1]] = a < k[c[pc + 4]] ? a : Math.min(a, r[c[pc + 3]]);
                    pc += 5;
                }
                case Vm.MAX -> {
                    double a = r[c[pc + 2]];
                    r[c[pc + 1]] = a > k[c[pc + 4]] ? a : Math.max(a, r[c[pc + 3]]);
                    pc += 5;
                }
                case Vm.ADDK -> {
                    r[c[pc + 1]] = r[c[pc + 2]] + k[c[pc + 3]];
                    pc += 4;
                }
                case Vm.MULK -> {
                    r[c[pc + 1]] = r[c[pc + 2]] * k[c[pc + 3]];
                    pc += 4;
                }
                case Vm.ABS -> {
                    r[c[pc + 1]] = Math.abs(r[c[pc + 2]]);
                    pc += 3;
                }
                case Vm.SQUARE -> {
                    double a = r[c[pc + 2]];
                    r[c[pc + 1]] = a * a;
                    pc += 3;
                }
                case Vm.CUBE -> {
                    double a = r[c[pc + 2]];
                    r[c[pc + 1]] = a * a * a;
                    pc += 3;
                }
                case Vm.HALF_NEG -> {
                    double a = r[c[pc + 2]];
                    r[c[pc + 1]] = a > 0.0 ? a : a * 0.5;
                    pc += 3;
                }
                case Vm.QUARTER_NEG -> {
                    double a = r[c[pc + 2]];
                    r[c[pc + 1]] = a > 0.0 ? a : a * 0.25;
                    pc += 3;
                }
                case Vm.SQUEEZE -> {
                    r[c[pc + 1]] = Vm.squeeze(r[c[pc + 2]]);
                    pc += 3;
                }
                case Vm.CLAMP -> {
                    double a = r[c[pc + 2]];
                    int kk = c[pc + 3];
                    r[c[pc + 1]] = a < k[kk] ? k[kk] : Math.min(a, k[kk + 1]);
                    pc += 4;
                }
                case Vm.SQRT_S -> {
                    r[c[pc + 1]] = Vm.sqrtSigned(r[c[pc + 2]]);
                    pc += 3;
                }
                case Vm.FLOOR -> {
                    r[c[pc + 1]] = Math.floor(r[c[pc + 2]]);
                    pc += 3;
                }
                case Vm.CEIL -> {
                    r[c[pc + 1]] = Math.ceil(r[c[pc + 2]]);
                    pc += 3;
                }
                case Vm.SIN -> {
                    r[c[pc + 1]] = Math.sin(r[c[pc + 2]]);
                    pc += 3;
                }
                case Vm.COS -> {
                    r[c[pc + 1]] = Math.cos(r[c[pc + 2]]);
                    pc += 3;
                }
                case Vm.SNAP4 -> {
                    r[c[pc + 1]] = (double) (((int) r[c[pc + 2]]) & ~3);
                    pc += 3;
                }
                case Vm.TRUNC -> {
                    r[c[pc + 1]] = (double) (int) r[c[pc + 2]];
                    pc += 3;
                }
                case Vm.YGRAD -> {
                    int kk = c[pc + 3];
                    r[c[pc + 1]] = Vm.yGradient(r[c[pc + 2]], k[kk], k[kk + 1], k[kk + 2], k[kk + 3]);
                    pc += 4;
                }
                case Vm.NOISE -> {
                    int kk = c[pc + 6];
                    double xz = k[kk];
                    r[c[pc + 1]] = noises[c[pc + 5]].getValue(r[c[pc + 2]] * xz, r[c[pc + 3]] * k[kk + 1],
                            r[c[pc + 4]] * xz);
                    pc += 7;
                }
                case Vm.SHIFTED -> {
                    int kk = c[pc + 9];
                    double xz = k[kk];
                    r[c[pc + 1]] = noises[c[pc + 8]].getValue(r[c[pc + 2]] * xz + r[c[pc + 5]],
                            r[c[pc + 3]] * k[kk + 1] + r[c[pc + 6]], r[c[pc + 4]] * xz + r[c[pc + 7]]);
                    pc += 10;
                }
                case Vm.SHIFT3 -> {
                    r[c[pc + 1]] = noises[c[pc + 5]].getValue(r[c[pc + 2]] * 0.25, r[c[pc + 3]] * 0.25,
                            r[c[pc + 4]] * 0.25) * 4.0;
                    pc += 6;
                }
                case Vm.WEIRD -> {
                    double d0 = Vm.rarity(c[pc + 7], r[c[pc + 5]]);
                    r[c[pc + 1]] = d0 * Math.abs(noises[c[pc + 6]].getValue(r[c[pc + 2]] / d0, r[c[pc + 3]] / d0,
                            r[c[pc + 4]] / d0));
                    pc += 8;
                }
                case Vm.BLENDED -> {
                    r[c[pc + 1]] = blended[c[pc + 5]].compute(new DensityFunction.SinglePointContext(
                            (int) r[c[pc + 2]], (int) r[c[pc + 3]], (int) r[c[pc + 4]]));
                    pc += 6;
                }
                case Vm.SKELETON -> {
                    r[c[pc + 1]] = skeleton(k, c[pc + 4], r[c[pc + 2]], r[c[pc + 3]]);
                    pc += 5;
                }
                case Vm.DISTANCE -> {
                    int kk = c[pc + 4];
                    r[c[pc + 1]] = Vm.distance(r[c[pc + 2]], r[c[pc + 3]], k[kk], k[kk + 1], k[kk + 2],
                            k[kk + 3] != 0.0);
                    pc += 5;
                }
                case Vm.JAVA -> {
                    r[c[pc + 1]] = java[c[pc + 5]].compute(new DensityFunction.SinglePointContext(
                            (int) r[c[pc + 2]], (int) r[c[pc + 3]], (int) r[c[pc + 4]]));
                    pc += 6;
                }
                case Vm.SPLINE_LEAF -> {
                    r[c[pc + 1]] = Vm.splineLeaf(k, c[pc + 3], (float) r[c[pc + 2]]);
                    pc += 4;
                }
                case Vm.SPLINE_SEG -> {
                    r[c[pc + 1]] = Vm.interval(k, c[pc + 3], (float) r[c[pc + 2]]);
                    pc += 4;
                }
                case Vm.SKIP_UNLESS -> {
                    pc = Vm.needs((int) r[c[pc + 1]], c[pc + 2], c[pc + 3]) ? pc + 5 : c[pc + 4];
                }
                case Vm.SPLINE_MIX -> {
                    int base = c[pc + 4];
                    int n = c[pc + 5];
                    int i = (int) r[c[pc + 3]];
                    int val = base + Vm.SPLINE_LOC + 2 * n;
                    int a = Math.max(i, 0);
                    int ra = c[pc + 6 + a];
                    float vi = ra < 0 ? (float) k[val + a] : (float) r[ra];
                    float vi1 = 0.0F;
                    if (i >= 0 && i < n - 1) {
                        int rb = c[pc + 7 + i];
                        vi1 = rb < 0 ? (float) k[val + i + 1] : (float) r[rb];
                    }
                    r[c[pc + 1]] = Vm.splineFinish(k, base, (float) r[c[pc + 2]], i, vi, vi1);
                    pc += 6 + n;
                }
                case Vm.JMP -> pc = c[pc + 1];
                case Vm.JNR -> {
                    double a = r[c[pc + 1]];
                    int kk = c[pc + 2];
                    pc = a >= k[kk] && a < k[kk + 1] ? pc + 4 : c[pc + 3];
                }
                case Vm.JNIR -> {
                    double a = r[c[pc + 1]];
                    int kk = c[pc + 2];
                    pc = Double.compare(a, k[kk]) >= 0 && Double.compare(a, k[kk + 1]) <= 0 ? pc + 4 : c[pc + 3];
                }
                case Vm.JNLE -> pc = r[c[pc + 1]] <= k[c[pc + 2]] ? pc + 4 : c[pc + 3];
                case Vm.JNGE -> pc = r[c[pc + 1]] >= k[c[pc + 2]] ? pc + 4 : c[pc + 3];
                case Vm.MIXLERP -> {
                    double in = r[c[pc + 2]];
                    r[c[pc + 1]] = r[c[pc + 3]] * (1 - in) + r[c[pc + 4]] * in;
                    pc += 5;
                }
                case Vm.JZ_SET -> {
                    if (r[c[pc + 2]] == 0.0) {
                        r[c[pc + 1]] = 0.0;
                        pc = c[pc + 3];
                    } else {
                        pc += 4;
                    }
                }
                case Vm.JLT_MOV -> {
                    double a = r[c[pc + 2]];
                    if (a < k[c[pc + 3]]) {
                        r[c[pc + 1]] = a;
                        pc = c[pc + 4];
                    } else {
                        pc += 5;
                    }
                }
                case Vm.JGT_MOV -> {
                    double a = r[c[pc + 2]];
                    if (a > k[c[pc + 3]]) {
                        r[c[pc + 1]] = a;
                        pc = c[pc + 4];
                    } else {
                        pc += 5;
                    }
                }
                case Vm.MOV -> {
                    r[c[pc + 1]] = r[c[pc + 2]];
                    pc += 3;
                }
                case Vm.INTERP -> {
                    int s = c[pc + 2];
                    r[c[pc + 1]] = lo[s] + t * (hi[s] - lo[s]);
                    pc += 3;
                }
                case Vm.OUT -> {
                    out[c[pc + 1]] = r[c[pc + 2]];
                    pc += 3;
                }
                default -> throw new IllegalStateException("bad opcode " + c[pc] + " at " + pc);
            }
        }
    }

    /** {@code ContinentSkeleton.compute} over the pool table, same operation order. */
    static double skeleton(double[] k, int at, double px, double pz) {
        int n = (int) k[at++];
        double out = Double.POSITIVE_INFINITY;
        for (int ci = 0; ci < n; ci++) {
            int solids = (int) k[at];
            int bites = (int) k[at + 1];
            double scale = k[at + 2];
            double cull = k[at + 3];
            double far = k[at + 4];
            int disc = at + 5;
            double u;
            if (!(sdf(k, disc, px, pz) < cull)) {
                u = far;
            } else {
                double s = Double.POSITIVE_INFINITY;
                for (int i = 0; i < solids; i++) {
                    s = Math.min(s, sdf(k, disc + 3 * (1 + i), px, pz));
                }
                if (bites > 0) {
                    double b = Double.NEGATIVE_INFINITY;
                    for (int i = 0; i < bites; i++) {
                        b = Math.max(b, sdf(k, disc + 3 * (1 + solids + i), px, pz) * -1.0);
                    }
                    s = Math.max(s, b);
                }
                u = s * scale + 1.0;
            }
            out = Math.min(out, u);
            at = disc + 3 * (1 + solids + bites);
        }
        return out;
    }

    private static double sdf(double[] k, int at, double px, double pz) {
        double dx = px + -k[at];
        double dz = pz + -k[at + 1];
        return Math.sqrt(dx * dx + dz * dz) + -k[at + 2];
    }
}
