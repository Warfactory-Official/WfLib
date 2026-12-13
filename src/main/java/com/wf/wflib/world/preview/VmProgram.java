package com.wf.wflib.world.preview;

import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.synth.BlendedNoise;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

import java.util.Map;

/**
 * Compiled column program. Stages run on one register file: {@link #COLUMN} once per column (y-independent
 * values, kept live to the end), then {@link #CORNER}/{@link #BLOCK} per y of the height scan, {@link #CLIMATE}
 * and {@link #FIELD} at their sample y. Registers 0..2 = x, y, z.
 */
public final class VmProgram {

    public static final int COLUMN = 0;
    public static final int CORNER = 1;
    public static final int BLOCK = 2;
    public static final int CLIMATE = 3;
    public static final int FIELD = 4;
    static final int STAGES = 5;

    final int[] code;
    final double[] pool;
    final int regs;
    final int[] start;
    final int[] end;
    final int interpSlots;
    final NormalNoise[] noises;
    final BlendedNoise[] blended;
    final DensityFunction[] java;
    final boolean hasField;
    /** IR nodes, frontier (column values read per y), instructions. */
    final int nodes;
    final int frontier;
    final int instructions;
    final Map<String, Integer> unsupported;

    VmProgram(int[] code, double[] pool, int regs, int[] start, int[] end, int interpSlots, NormalNoise[] noises,
            BlendedNoise[] blended, DensityFunction[] java, boolean hasField, int nodes, int frontier,
            int instructions, Map<String, Integer> unsupported) {
        this.code = code;
        this.pool = pool;
        this.regs = regs;
        this.start = start;
        this.end = end;
        this.interpSlots = interpSlots;
        this.noises = noises;
        this.blended = blended;
        this.java = java;
        this.hasField = hasField;
        this.nodes = nodes;
        this.frontier = frontier;
        this.instructions = instructions;
        this.unsupported = unsupported;
    }

    public boolean gpuEligible() {
        return java.length == 0;
    }

    public String summary() {
        return String.format("%d nodes, %d instr, words column/corner/block/climate/field %d/%d/%d/%d/%d, %d regs, "
                        + "%d column values, %d interp, %d noises, %d blended%s", nodes, instructions,
                end[0] - start[0], end[1] - start[1], end[2] - start[2], end[3] - start[3], end[4] - start[4], regs,
                frontier, interpSlots, noises.length, blended.length,
                unsupported.isEmpty() ? "" : ", CPU-only types " + unsupported);
    }
}
