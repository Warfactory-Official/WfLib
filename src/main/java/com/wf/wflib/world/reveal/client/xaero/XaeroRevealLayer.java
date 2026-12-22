package com.wf.wflib.world.reveal.client.xaero;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.wf.wflib.world.reveal.client.RevealClient;
import com.wf.wflib.world.reveal.client.RevealPainter;

import net.minecraft.Util;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.joml.Matrix4f;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Snapshot drawn under Xaero's map (no region files to hook): overview texture ({@link #OVERVIEW_STEP} blocks/px)
 * plus {@link #TILE_BLOCKS} tiles ({@link #TILE_STEP} blocks/px) when zoomed in. Render thread only. Callers' frames
 * may mirror Y (world map) => no culling.
 */
public final class XaeroRevealLayer {

    static final int OVERVIEW_STEP = 32;
    static final int TILE_BLOCKS = 2048;
    static final int TILE_STEP = 4;
    static final int TILE_PX = TILE_BLOCKS / TILE_STEP;
    /** Tiles only when a screen pixel covers fewer blocks. */
    static final double TILE_MAX_BLOCKS_PER_PX = 8.0;
    static final int MAX_TILES = 48;
    static final int MAX_JOBS = 2;

    private record Done(long hash, long key, NativeImage image) {}

    private static long painterHash;
    private static DynamicTexture overview;
    private static int overviewPx;
    private static boolean overviewPending;
    private static final Map<Long, DynamicTexture> TILES = new LinkedHashMap<>(16, 0.75F, true);
    private static final Set<Long> PENDING = new HashSet<>();
    private static final ConcurrentLinkedQueue<Done> DONE = new ConcurrentLinkedQueue<>();
    private static final long OVERVIEW_KEY = Long.MIN_VALUE;

    private XaeroRevealLayer() {}

    /**
     * Quads at {@code (block - originX, block - originZ)} in {@code pose}; visible blocks
     * {@code [minX, maxX] x [minZ, maxZ]}.
     */
    public static void draw(Matrix4f pose, int originX, int originZ, double minX, double minZ, double maxX,
            double maxZ, double blocksPerPixel) {
        RevealPainter painter = RevealClient.painter();
        if (painter == null) {
            if (painterHash != 0) {
                clear();
                painterHash = 0;
            }
            return;
        }
        sync(painter);
        if (overview == null && !overviewPending) {
            overviewPending = true;
            int px = (painter.span() + OVERVIEW_STEP - 1) / OVERVIEW_STEP;
            submit(OVERVIEW_KEY, painter, painter.minX(), painter.minZ(), px, OVERVIEW_STEP);
        }
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        if (overview != null) {
            quad(pose, overview, painter.minX() - originX, painter.minZ() - originZ, overviewPx * OVERVIEW_STEP);
        }
        if (blocksPerPixel < TILE_MAX_BLOCKS_PER_PX) {
            int tx0 = Math.floorDiv((int) Math.floor(minX), TILE_BLOCKS);
            int tx1 = Math.floorDiv((int) Math.floor(maxX), TILE_BLOCKS);
            int tz0 = Math.floorDiv((int) Math.floor(minZ), TILE_BLOCKS);
            int tz1 = Math.floorDiv((int) Math.floor(maxZ), TILE_BLOCKS);
            for (int tz = tz0; tz <= tz1; tz++) {
                for (int tx = tx0; tx <= tx1; tx++) {
                    int x0 = tx * TILE_BLOCKS;
                    int z0 = tz * TILE_BLOCKS;
                    if (!painter.covers(x0, z0, TILE_BLOCKS)) {
                        continue;
                    }
                    long key = ((long) tx << 32) | (tz & 0xFFFFFFFFL);
                    DynamicTexture tex = TILES.get(key);
                    if (tex != null) {
                        quad(pose, tex, x0 - originX, z0 - originZ, TILE_BLOCKS);
                    } else if (PENDING.size() < MAX_JOBS && PENDING.add(key)) {
                        submit(key, painter, x0, z0, TILE_PX, TILE_STEP);
                    }
                }
            }
        }
        RenderSystem.enableCull();
        RenderSystem.enableBlend();
    }

    private static void submit(long key, RevealPainter painter, int x0, int z0, int px, int step) {
        CompletableFuture.runAsync(() -> {
            int[] abgr = new int[px * px];
            painter.fill(x0, z0, px, step, RevealPainter.Kind.DAY, abgr);
            NativeImage image = new NativeImage(px, px, true);
            for (int z = 0; z < px; z++) {
                for (int x = 0; x < px; x++) {
                    image.setPixelRGBA(x, z, abgr[z * px + x]);
                }
            }
            DONE.add(new Done(painter.hash, key, image));
        }, Util.backgroundExecutor());
    }

    private static void sync(RevealPainter painter) {
        if (painter.hash != painterHash) {
            clear();
            painterHash = painter.hash;
        }
        for (Done d; (d = DONE.poll()) != null; ) {
            if (d.hash != painterHash) {
                d.image.close();
                continue;
            }
            DynamicTexture tex = new DynamicTexture(d.image);
            tex.setFilter(true, false);
            if (d.key == OVERVIEW_KEY) {
                overview = tex;
                overviewPx = d.image.getWidth();
                overviewPending = false;
                continue;
            }
            PENDING.remove(d.key);
            TILES.put(d.key, tex);
            if (TILES.size() > MAX_TILES) {
                var eldest = TILES.entrySet().iterator().next();
                eldest.getValue().close();
                TILES.remove(eldest.getKey());
            }
        }
    }

    private static void clear() {
        if (overview != null) {
            overview.close();
            overview = null;
        }
        overviewPending = false;
        TILES.values().forEach(DynamicTexture::close);
        TILES.clear();
        PENDING.clear();
    }

    private static void quad(Matrix4f pose, DynamicTexture tex, float x, float z, float size) {
        RenderSystem.setShaderTexture(0, tex.getId());
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        b.addVertex(pose, x, z + size, 0.0F).setUv(0.0F, 1.0F);
        b.addVertex(pose, x + size, z + size, 0.0F).setUv(1.0F, 1.0F);
        b.addVertex(pose, x + size, z, 0.0F).setUv(1.0F, 0.0F);
        b.addVertex(pose, x, z, 0.0F).setUv(0.0F, 0.0F);
        BufferUploader.drawWithShader(b.buildOrThrow());
    }
}
