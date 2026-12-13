package com.wf.wflib.world.preview;

import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.world.level.levelgen.synth.BlendedNoise;
import net.minecraft.world.level.levelgen.synth.ImprovedNoise;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;

import java.util.IdentityHashMap;

/** {@link VmProgram} as {@code vm.comp} storage buffers; layouts in the shader header. */
public record GpuPack(int[] code, double[] pool, double[] nd, int[] ni, int[] perm, int blendBase, int regs,
        int interpSlots, int[] start, int[] end, boolean hasField) {

    public static GpuPack of(VmProgram p) {
        if (!p.gpuEligible()) {
            throw new IllegalStateException("CPU-only density types " + p.unsupported);
        }
        Packer k = new Packer();
        DoubleArrayList pool = new DoubleArrayList(p.pool);
        IntArrayList ni = new IntArrayList();
        for (NormalNoise n : p.noises) {
            int[] a = k.stack(n.first);
            int[] b = k.stack(n.second);
            ni.add(a[0]);
            ni.add(a[1]);
            ni.add(b[0]);
            ni.add(b[1]);
            ni.add(pool.size());
            pool.add(n.valueFactor);
        }
        int blendBase = ni.size();
        for (BlendedNoise b : p.blended) {
            for (int j = 0; j < 16; j++) {
                ni.add(k.octave(level(b.minLimitNoise, j), 0, 0));
            }
            for (int j = 0; j < 16; j++) {
                ni.add(k.octave(level(b.maxLimitNoise, j), 0, 0));
            }
            for (int j = 0; j < 8; j++) {
                ni.add(k.octave(level(b.mainNoise, j), 0, 0));
            }
            ni.add(pool.size());
            pool.add(b.xzMultiplier);
            pool.add(b.yMultiplier);
            pool.add(b.xzFactor);
            pool.add(b.yFactor);
            pool.add(b.smearScaleMultiplier);
        }
        if (ni.isEmpty()) {
            ni.add(0);
        }
        if (k.nd.isEmpty()) {
            k.nd.add(0);
        }
        int[] perm = k.perm.isEmpty() ? new int[1] : k.perm.toIntArray();
        return new GpuPack(p.code, pool.toDoubleArray(), k.nd.toDoubleArray(), ni.toIntArray(), perm, blendBase, p.regs,
                p.interpSlots, p.start, p.end, p.hasField);
    }

    private static ImprovedNoise level(PerlinNoise noise, int octave) {
        return octave < noise.noiseLevels.length ? noise.getOctaveNoise(octave) : null;
    }

    private static final class Packer {

        final DoubleArrayList nd = new DoubleArrayList();
        final IntArrayList perm = new IntArrayList();
        private int octaves;
        private final IdentityHashMap<ImprovedNoise, Integer> blendOctaves = new IdentityHashMap<>();

        /** Non-null levels of a PerlinNoise as consecutive octave records => {first, count}. */
        int[] stack(PerlinNoise noise) {
            int first = octaves;
            int count = 0;
            double input = noise.lowestFreqInputFactor;
            double value = noise.lowestFreqValueFactor;
            for (int i = 0; i < noise.noiseLevels.length; i++) {
                ImprovedNoise level = noise.noiseLevels[i];
                if (level != null) {
                    add(level, input, noise.amplitudes.getDouble(i) * value);
                    count++;
                }
                input *= 2.0;
                value /= 2.0;
            }
            return new int[] { first, count };
        }

        int octave(ImprovedNoise level, double input, double amp) {
            if (level == null) {
                return -1;
            }
            Integer have = blendOctaves.get(level);
            if (have != null) {
                return have;
            }
            int at = add(level, input, amp);
            blendOctaves.put(level, at);
            return at;
        }

        private int add(ImprovedNoise level, double input, double amp) {
            nd.add(level.xo);
            nd.add(level.yo);
            nd.add(level.zo);
            nd.add(input);
            nd.add(amp);
            for (int w = 0; w < 64; w++) {
                int v = 0;
                for (int b = 0; b < 4; b++) {
                    v |= (level.p[w * 4 + b] & 0xFF) << (8 * b);
                }
                perm.add(v);
            }
            return octaves++;
        }
    }
}
