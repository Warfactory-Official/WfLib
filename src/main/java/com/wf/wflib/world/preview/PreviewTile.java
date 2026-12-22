package com.wf.wflib.world.preview;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * {@link #SIZE}^2 columns {@code spacing = cellWidth << level} apart; tile (tx, tz) starts at block
 * {@code (tx, tz) * SIZE * spacing}. {@code height} carries a 1-sample apron ({@link #SPAN}^2) for shading.
 * Height = top solid y, {@code minY - 1} = no solid block.
 */
public final class PreviewTile {

    public static final int SIZE = 128;
    public static final int SPAN = SIZE + 2;

    public final int level;
    public final int tx;
    public final int tz;
    public final int spacing;
    public final short[] height;
    /** Index into {@link #palette}. */
    public final short[] biome;
    public final List<ResourceLocation> palette;
    @Nullable
    public final float[] field;
    /** Categorical field: {@code field} = index here, -1 = none. */
    @Nullable
    public final List<String> fieldLabels;
    public final String fieldId;
    public final int fieldY;
    public final String backend;
    public final long micros;

    public PreviewTile(int level, int tx, int tz, int spacing, short[] height, short[] biome,
            List<ResourceLocation> palette, @Nullable float[] field, @Nullable List<String> fieldLabels,
            String fieldId, int fieldY, String backend, long micros) {
        this.level = level;
        this.tx = tx;
        this.tz = tz;
        this.spacing = spacing;
        this.height = height;
        this.biome = biome;
        this.palette = palette;
        this.field = field;
        this.fieldLabels = fieldLabels;
        this.fieldId = fieldId;
        this.fieldY = fieldY;
        this.backend = backend;
        this.micros = micros;
    }

    public int originX() {
        return tx * SIZE * spacing;
    }

    public int originZ() {
        return tz * SIZE * spacing;
    }

    /** Interior sample (i, j) in [0, SIZE). */
    public int heightAt(int i, int j) {
        return height[(j + 1) * SPAN + i + 1];
    }
}
