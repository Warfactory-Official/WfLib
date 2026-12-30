package com.wf.wflib.world.reveal.client.journeymap;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.VertexConsumer;

import com.wf.wflib.platform.gfx.Pixels;

import com.wf.wflib.world.reveal.client.RevealClient;
import com.wf.wflib.world.reveal.client.RevealPainter;

import journeymap.client.model.map.MapType;
import journeymap.client.render.JMRenderTypes;
import journeymap.client.texture.LodTexture;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.level.Level;

import it.unimi.dsi.fastutil.longs.LongSet;

import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * The snapshot under JM's zoomed-out map, in pages of {@link #PAGE} px. JM has a texture a region (512 blocks) and
 * forgets all when its map closes: a planet's 38,000 took a minute to show, every time. Pages stay. Render thread only.
 */
public final class JourneyMapUnderlay {

    /** Pixels a region is wide from which on JM draws whole region images, and the snapshot's with them. */
    public static final int REGIONS_FROM = 128;
    private static final int PAGE = 512;
    private static final int REGION = JourneyMapReveal.REGION;
    /** Pages kept beside those on screen. */
    private static final int SPARE = 24;
    private static final int MAX_JOBS = 6;

    /** JM's {@code DrawUtil.drawQuad} on the screen being drawn. */
    public interface Quads {

        void add(VertexConsumer buffer, double x, double y, double width, double height, double u0, double v0, double u1,
                double v1);
    }

    /** {@code step} blocks a pixel, a power of two => as many regions across. */
    private record Page(RevealPainter.Kind kind, int step, int x, int z) {}

    private record Done(long hash, Page page, NativeImage image) {}

    private static final Map<Page, LodTexture> PAGES = new LinkedHashMap<>(16, 0.75F, true);
    private static final Set<Page> PENDING = new HashSet<>();
    private static final ConcurrentLinkedQueue<Done> DONE = new ConcurrentLinkedQueue<>();
    private static long painterHash;

    private JourneyMapUnderlay() {}

    @Nullable
    static RevealPainter.Kind kind(MapType type) {
        return type.isDay() ? RevealPainter.Kind.DAY : type.isNight() ? RevealPainter.Kind.NIGHT
                : type.isBiome() ? RevealPainter.Kind.BIOME : null;
    }

    public static long region(int x, int z) {
        return (long) x << 32 | z & 0xFFFFFFFFL;
    }

    /**
     * {@code (x0, z0)} = pixel of block (0, 0), {@code zoom} = pixels a region; {@code width x height} = the window.
     * {@code live} = regions JM draws itself, left out: the map is translucent.
     */
    public static void draw(Quads out, MultiBufferSource buffers, double x0, double z0, int zoom, int width, int height,
            MapType type, LongSet live) {
        RevealPainter painter = RevealClient.painter();
        RevealPainter.Kind kind = kind(type);
        if (painter == null || kind == null || zoom >= REGIONS_FROM || !Level.OVERWORLD.equals(type.dimension)) {
            return;
        }
        sync(painter);
        int step = Integer.highestOneBit(REGION / zoom);
        double px = (double) step * zoom;
        int shown = 0;
        for (int z = (int) Math.floor(-z0 / px); z0 + z * px < height; z++) {
            for (int x = (int) Math.floor(-x0 / px); x0 + x * px < width; x++) {
                if (!painter.covers(x * PAGE * step, z * PAGE * step, PAGE * step)) {
                    continue;
                }
                shown++;
                Page page = new Page(kind, step, x, z);
                LodTexture texture = PAGES.get(page);
                if (texture == null) {
                    if (PENDING.size() < MAX_JOBS && PENDING.add(page)) {
                        submit(page, painter);
                    }
                    continue;
                }
                quads(out, buffers.getBuffer(JMRenderTypes.getRegionTile(texture, type.getShader())), page, x0, z0, zoom,
                        live);
            }
        }
        Iterator<LodTexture> eldest = PAGES.values().iterator();
        while (PAGES.size() > shown + SPARE) {
            eldest.next().close();
            eldest.remove();
        }
    }

    /** The page without {@code live}: rows of regions with none of those in one piece. */
    private static void quads(Quads out, VertexConsumer buffer, Page p, double x0, double z0, int zoom, LongSet live) {
        int n = p.step;
        int rx = p.x * n;
        int rz = p.z * n;
        int from = 0;
        for (int z = 0; z <= n; z++) {
            boolean broken = false;
            for (int x = 0; z < n && !live.isEmpty() && x < n && !broken; x++) {
                broken = live.contains(region(rx + x, rz + z));
            }
            if (!broken && z < n) {
                continue;
            }
            quad(out, buffer, p, x0, z0, zoom, 0, from, n, z);
            from = z + 1;
            for (int x = 0, start = 0; broken && x <= n; x++) {
                if (x == n || live.contains(region(rx + x, rz + z))) {
                    quad(out, buffer, p, x0, z0, zoom, start, z, x, z + 1);
                    start = x + 1;
                }
            }
        }
    }

    private static void quad(Quads out, VertexConsumer buffer, Page p, double x0, double z0, int zoom, int left, int top,
            int right, int bottom) {
        if (left >= right || top >= bottom) {
            return;
        }
        double n = p.step;
        out.add(buffer, x0 + (p.x * n + left) * zoom, z0 + (p.z * n + top) * zoom, (right - left) * zoom,
                (bottom - top) * zoom, left / n, top / n, right / n, bottom / n);
    }

    private static void submit(Page p, RevealPainter painter) {
        CompletableFuture.supplyAsync(() -> paint(p, painter), RevealClient.background())
                .thenAccept(image -> DONE.add(new Done(painter.hash, p, image)));
    }

    /** Four samples a pixel: rivers are thinner than one. */
    private static NativeImage paint(Page p, RevealPainter painter) {
        int fine = PAGE * 2;
        int[] px = new int[fine * fine];
        painter.fill(p.x * PAGE * p.step, p.z * PAGE * p.step, fine, p.step / 2, p.kind, px);
        int[] page = new int[PAGE * PAGE];
        for (int z = 0; z < PAGE; z++) {
            for (int x = 0; x < PAGE; x++) {
                int at = 2 * z * fine + 2 * x;
                page[z * PAGE + x] = mean(px[at], px[at + 1], px[at + fine], px[at + fine + 1]);
            }
        }
        return Pixels.image(PAGE, page);
    }

    /** Of those that are not clear; clear if all are. */
    static int mean(int... colours) {
        int n = 0;
        int a = 0;
        int b = 0;
        int c = 0;
        for (int k : colours) {
            if (k >>> 24 != 0) {
                n++;
                a += k & 0xFF;
                b += k >> 8 & 0xFF;
                c += k >> 16 & 0xFF;
            }
        }
        return n == 0 ? 0 : 0xFF000000 | c / n << 16 | b / n << 8 | a / n;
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
            PENDING.remove(d.page);
            LodTexture texture = new LodTexture(d.image);
            texture.bind();
            PAGES.put(d.page, texture);
        }
    }

    public static void clear() {
        PAGES.values().forEach(LodTexture::close);
        PAGES.clear();
        PENDING.clear();
        painterHash = 0;
    }
}
