package com.wf.wflib.ui.api;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.jetbrains.annotations.Nullable;

/**
 * Layouts on surfaces in the world (gun computers, instrument panels): one {@link UiSurfaces} texture per key.
 * {@link #texture} serves a screen whose geometry is a model mesh; {@link #draw} also adds the quad. A layout with a
 * design size is fitted into the surface (bars where the aspect differs), else it fills it. Resolution = integer px per
 * unit >= projected size (rounding down magnifies => blur; fractional => uneven font texels), long side <=
 * {@link #MAX_PIXELS}. Beyond {@link #RANGE}, or
 * {@link #RANGE_PER_BLOCK} x width for a wide screen, nothing is requested => surface freed after {@link UiSurfaces} idle frames.
 */
public final class WorldScreens {
    public static final float RANGE = 24;
    public static final float RANGE_PER_BLOCK = 8;
    public static final int MAX_PIXELS = 2048;
    /** Kept px per unit may exceed the projected size by this much before shrinking; resize = realloc. */
    private static final float SHRINK_SLACK = 1.5f;
    private static final int FULL_BRIGHT = 0xF000F0;

    private WorldScreens() {
    }

    /**
     * Texture for a screen {@code width} x {@code height} blocks, its centre {@code distance} blocks from the camera;
     * null when out of range. The surface keeps the layout's design size (else {@code fallbackUnits}) and takes the
     * screen's aspect.
     */
    @Nullable
    public static ResourceLocation texture(Object key, UiLayout layout, UiContext context, float distance, float width,
                                           float height, float fallbackUnitsWidth, int maxFps) {
        return texture(key, layout, context, distance, width, height, fallbackUnitsWidth, maxFps, 0xFF000000);
    }

    /** {@link #texture} with the surface cleared to {@code clear} (ARGB; alpha 0 => see-through where nothing is drawn). */
    @Nullable
    public static ResourceLocation texture(Object key, UiLayout layout, UiContext context, float distance, float width,
                                           float height, float fallbackUnitsWidth, int maxFps, int clear) {
        if (distance > Math.max(RANGE, RANGE_PER_BLOCK * width)) {
            return null;
        }
        float contentW = layout.designWidth() > 0 ? layout.designWidth() : fallbackUnitsWidth;
        float contentH = layout.designWidth() > 0 ? layout.designHeight() : fallbackUnitsWidth * height / width;
        float aspect = width / height;
        float unitsW = Math.max(contentW, contentH * aspect);
        float unitsH = unitsW / aspect;
        int pixelsPerUnit = pixelsPerUnit(key, distance, width, unitsW, unitsH);
        return UiSurfaces.request(key, layout, context, Math.round(unitsW * pixelsPerUnit),
                Math.round(unitsH * pixelsPerUnit), unitsW, unitsH, contentW, contentH, maxFps, clear);
    }

    /**
     * Quad centred on the pose origin in the XY plane, front toward +Z, unlit. Layout size as {@link #texture}.
     * @return false when out of range (nothing drawn)
     */
    public static boolean draw(PoseStack pose, MultiBufferSource buffers, Object key, UiLayout layout, UiContext context,
                               float width, float height, float fallbackUnitsWidth, int maxFps) {
        Matrix4f matrix = pose.last().pose();
        float distance = (float) Math.sqrt(matrix.m30() * matrix.m30() + matrix.m31() * matrix.m31() + matrix.m32() * matrix.m32());
        ResourceLocation texture = texture(key, layout, context, distance, width, height, fallbackUnitsWidth, maxFps);
        if (texture == null) {
            return false;
        }
        VertexConsumer buffer = buffers.getBuffer(RenderType.text(texture));
        float x = width / 2;
        float y = height / 2;
        buffer.addVertex(matrix, -x, y, 0).setColor(-1).setUv(0, 0).setLight(FULL_BRIGHT);
        buffer.addVertex(matrix, -x, -y, 0).setColor(-1).setUv(0, 1).setLight(FULL_BRIGHT);
        buffer.addVertex(matrix, x, -y, 0).setColor(-1).setUv(1, 1).setLight(FULL_BRIGHT);
        buffer.addVertex(matrix, x, y, 0).setColor(-1).setUv(1, 0).setLight(FULL_BRIGHT);
        return true;
    }

    /** {@link UiSurfaces#masked} */
    public static boolean masked(Object key) {
        return UiSurfaces.masked(key);
    }

    private static int pixelsPerUnit(Object key, float distance, float width, float unitsWidth, float unitsHeight) {
        float ndcHalf = RenderSystem.getProjectionMatrix().m00() * width / 2 / Math.max(distance, 0.05f);
        float wanted = ndcHalf * Minecraft.getInstance().getWindow().getWidth() / unitsWidth;
        int max = Math.max(1, (int) (MAX_PIXELS / Math.max(unitsWidth, unitsHeight)));
        int current = Math.round(UiSurfaces.pixelWidth(key) / unitsWidth);
        int ppu = current >= wanted && current <= wanted + SHRINK_SLACK ? current : (int) Math.ceil(wanted);
        return Math.clamp(ppu, 1, max);
    }
}
