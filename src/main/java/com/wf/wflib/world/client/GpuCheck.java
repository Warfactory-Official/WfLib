package com.wf.wflib.world.client;

import com.wf.wflib.world.WorldSystem;

import com.wf.wflib.world.preview.GpuPack;
import com.wf.wflib.world.preview.PreviewCommands;
import com.wf.wflib.world.preview.PreviewEngine;
import com.wf.wflib.world.preview.PreviewTile;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;

/** {@code /wfpreview gpucheck}: GPU tiles vs CPU tiles of the singleplayer level; GPU ms per tile. */
final class GpuCheck {

    private final int level;
    private final int count;
    private final String field;
    private final int fieldY;
    private PreviewEngine engine;
    private GpuPreview gpu;
    private int submitted;
    private final List<GpuPreview.Result> results = new ArrayList<>();
    private boolean comparing;
    boolean done;

    GpuCheck(int level, int count, String field, int fieldY) {
        this.level = level;
        this.count = count;
        this.field = field;
        this.fieldY = fieldY;
    }

    void step(Minecraft mc) {
        try {
            if (gpu == null) {
                ServerLevel lvl = mc.getSingleplayerServer().getLevel(mc.level.dimension());
                engine = PreviewCommands.engine(lvl);
                long t0 = System.nanoTime();
                gpu = new GpuPreview(GpuPack.of(engine.program(field)));
                say(mc, String.format("GPU program built in %.1f ms; %s", (System.nanoTime() - t0) / 1e6,
                        engine.program(field).summary()));
            }
            int spacing = engine.cellWidth << level;
            while (submitted < count && !gpu.full()) {
                int tx = submitted;
                gpu.submit((tx * PreviewTile.SIZE - 1) * spacing, -spacing, spacing, engine.minY, engine.height,
                        engine.cellHeight, fieldY, results::add);
                submitted++;
            }
            gpu.poll();
            if (results.size() == count && !comparing) {
                comparing = true;
                compare(mc);
            }
        } catch (RuntimeException e) {
            WorldSystem.LOGGER.error("gpucheck failed", e);
            say(mc, "gpucheck failed: " + e);
            close();
        }
    }

    private void compare(Minecraft mc) {
        long gpuSum = 0;
        for (int i = 1; i < results.size(); i++) {
            gpuSum += results.get(i).gpuNanos();
        }
        double gpuMs = results.size() > 1 ? gpuSum / 1e6 / (results.size() - 1) : results.get(0).gpuNanos() / 1e6;
        float[] out = results.get(0).out();
        PreviewEngine.async(() -> {
            PreviewTile g = engine.assemble(level, 0, 0, field, fieldY, out, "gpu", 0);
            long t0 = System.nanoTime();
            PreviewTile c = engine.tile(level, 0, 0, field, fieldY);
            double cpuMs = (System.nanoTime() - t0) / 1e6;
            int hBad = 0;
            int hMax = 0;
            for (int i = 0; i < g.height.length; i++) {
                int d = Math.abs(g.height[i] - c.height[i]);
                if (d != 0) {
                    hBad++;
                    hMax = Math.max(hMax, d);
                }
            }
            int bBad = 0;
            for (int i = 0; i < g.biome.length; i++) {
                if (!g.palette.get(g.biome[i]).equals(c.palette.get(c.biome[i]))) {
                    bBad++;
                }
            }
            double fMax = 0;
            if (g.field != null) {
                for (int i = 0; i < g.field.length; i++) {
                    fMax = Math.max(fMax, Math.abs(g.field[i] - c.field[i]));
                }
            }
            return String.format("L%d: heights %d/%d differ (max %d), biomes %d/%d differ, field max diff %.3g; "
                    + "GPU %.2f ms/tile, CPU %.1f ms/tile (%.0fx)", level, hBad, g.height.length, hMax, bBad,
                    g.biome.length, fMax, gpuMs, cpuMs, cpuMs / gpuMs);
        }).whenCompleteAsync((msg, t) -> {
            say(mc, t != null ? "gpucheck compare failed: " + t : msg);
            close();
        }, mc);
    }

    private void close() {
        if (gpu != null) {
            gpu.close();
        }
        done = true;
    }

    private static void say(Minecraft mc, String s) {
        WorldSystem.LOGGER.info("[preview] {}", s);
        mc.gui.getChat().addMessage(Component.literal(s));
    }
}
