package com.wf.wflib.ui.api;

import com.wf.gemrender.ui.Canvas;
import com.wf.gemrender.ui.CanvasTarget;
import com.wf.wflib.cam.api.client.FeedTexture;
import com.wf.wflib.ui.api.input.UiInput;
import com.wf.wflib.ui.api.widget.Lit;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import com.wf.wflib.ui.UiStats;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;

/**
 * Layouts drawn into owned textures for in-world screens, MFDs and anything else that samples a
 * texture. A renderer {@link #request}s its surface every frame it is seen; surfaces redraw at frame
 * start, at most {@code maxFps}, and are freed {@link #IDLE_FRAMES} frames after the last request.
 * Texture colour is premultiplied by alpha; rows are upright for standard (v0 = top) UVs.
 */
@EventBusSubscriber(modid = WFLib.MODID, value = Dist.CLIENT)
public final class UiSurfaces {
    static final int IDLE_FRAMES = 120;

    private static final Map<Object, Surface> SURFACES = new HashMap<>();
    private static int counter;

    private UiSurfaces() {
    }

    private static final class Surface {
        final ResourceLocation id;
        final FeedTexture texture = new FeedTexture();
        final UiInstance instance;
        final CanvasTarget target;
        UiContext context;
        float unitsW;
        float unitsH;
        float contentW;
        float contentH;
        int maxFps;
        int clear;
        boolean masked;
        long requestedFrame;
        int wantedW;
        int wantedH;
        long drawnNanos = Long.MIN_VALUE / 2;

        Surface(UiLayout layout, int pixelW, int pixelH) {
            id = Ids.of(WFLib.MODID, "ui_surface/" + counter++);
            instance = layout.instantiate();
            target = new CanvasTarget(pixelW, pixelH);
        }
    }

    /**
     * @param key        identity of the screen (block position, entity + slot, ...)
     * @param pixelWidth texture resolution; pick from on-screen size, applied at the next redraw
     * @param clearArgb  background, ARGB
     * @return texture to sample this frame (last drawn picture until the next redraw)
     */
    public static ResourceLocation request(Object key, UiLayout layout, UiContext context, int pixelWidth,
                                           int pixelHeight, float unitsWidth, float unitsHeight, int maxFps,
                                           int clearArgb) {
        return request(key, layout, context, pixelWidth, pixelHeight, unitsWidth, unitsHeight, unitsWidth,
                unitsHeight, maxFps, clearArgb);
    }

    /** As above; the layout fills only the centred {@code contentWidth} x {@code contentHeight} of the surface (bars, {@code clearArgb}, around it). */
    public static ResourceLocation request(Object key, UiLayout layout, UiContext context, int pixelWidth,
                                           int pixelHeight, float unitsWidth, float unitsHeight, float contentWidth,
                                           float contentHeight, int maxFps, int clearArgb) {
        Surface surface = SURFACES.get(key);
        if (surface == null || surface.instance.layout() != layout) {
            if (surface != null) {
                free(surface);
            }
            surface = new Surface(layout, pixelWidth, pixelHeight);
            Minecraft.getInstance().getTextureManager().register(surface.id, surface.texture);
            SURFACES.put(key, surface);
        }
        // One frame may ask twice (a shaderpack's shadow pass, from the sun): the larger counts. Resizing blanks the picture => onFrame.
        boolean again = surface.requestedFrame == UiHud.frame();
        surface.wantedW = again ? Math.max(surface.wantedW, pixelWidth) : pixelWidth;
        surface.wantedH = again ? Math.max(surface.wantedH, pixelHeight) : pixelHeight;
        surface.context = context;
        surface.unitsW = unitsWidth;
        surface.unitsH = unitsHeight;
        surface.contentW = contentWidth;
        surface.contentH = contentHeight;
        surface.maxFps = maxFps;
        surface.clear = clearArgb;
        surface.requestedFrame = UiHud.frame();
        return surface.id;
    }

    /** Current texture width of {@code key}'s surface; 0 while it has none. */
    public static int pixelWidth(Object key) {
        Surface surface = SURFACES.get(key);
        return surface == null ? 0 : surface.target.width();
    }

    /** Last drawn picture of {@code key}'s surface has {@link Lit} areas: its alpha is an emission mask. */
    public static boolean masked(Object key) {
        Surface surface = SURFACES.get(key);
        return surface != null && surface.masked;
    }

    /** Pointer input of {@code key}'s surface (enabled on first call); null while it has none. */
    public static UiInput input(Object key) {
        Surface surface = SURFACES.get(key);
        return surface == null ? null : surface.instance.input();
    }

    @SubscribeEvent
    static void onFrame(RenderFrameEvent.Pre event) {
        if (SURFACES.isEmpty()) {
            return;
        }
        long frame = UiHud.frame();
        long now = System.nanoTime();
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Iterator<Surface> it = SURFACES.values().iterator();
        while (it.hasNext()) {
            Surface surface = it.next();
            if (frame - surface.requestedFrame > IDLE_FRAMES) {
                free(surface);
                it.remove();
                continue;
            }
            if (surface.maxFps > 0 && now - surface.drawnNanos < 1_000_000_000L / surface.maxFps) {
                continue;
            }
            surface.drawnNanos = now;
            surface.target.resize(surface.wantedW, surface.wantedH);
            surface.instance.context(surface.context);
            UiStats.begin();
            Canvas canvas = Canvas.shared().begin(surface.target, surface.unitsW, surface.unitsH, surface.clear);
            UiStats.mark(UiStats.BEGIN);
            try {
                surface.instance.render(canvas, (surface.unitsW - surface.contentW) / 2, (surface.unitsH - surface.contentH) / 2,
                        surface.contentW, surface.contentH, partialTick);
            } finally {
                surface.masked = canvas.masked();
                canvas.end();
                UiStats.end();
            }
            surface.texture.adopt(surface.target.texture());
        }
    }

    private static void free(Surface surface) {
        Minecraft.getInstance().getTextureManager().release(surface.id);
        surface.target.close();
    }
}
