package com.wf.wflib.world.client;

import com.wf.wflib.world.WorldSystem;

import com.mojang.blaze3d.platform.GlUtil;
import com.wf.wflib.world.preview.GpuPack;
import com.wf.wflib.world.preview.PreviewEngine;
import com.wf.wflib.world.preview.PreviewRoads;
import com.wf.wflib.world.preview.PreviewSource;
import com.wf.wflib.world.preview.PreviewTile;
import com.wf.wflib.world.preview.VmProgram;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceKey;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Engine in this JVM (singleplayer, Create World). GPU per field program when eligible, else CPU pool. */
public final class LocalBackend implements PreviewBackend {

    private static final int CPU_TILES = 2;

    private final boolean preferGpu;
    private volatile PreviewEngine engine;
    private volatile Info info;
    private volatile String error;
    private final Map<VmProgram, GpuPreview> gpu = new HashMap<>();
    private String gpuError;
    private int cpuBusy;
    private boolean closed;

    public LocalBackend(Supplier<PreviewEngine> engines, boolean preferGpu) {
        this.preferGpu = preferGpu;
        PreviewEngine.async(engines).whenCompleteAsync((e, t) -> {
            if (t != null) {
                WorldSystem.LOGGER.error("worldgen preview failed to start", t);
                error = String.valueOf(t.getCause() != null ? t.getCause() : t);
                return;
            }
            engine = e;
            PreviewSource s = e.src;
            info = new Info(s.label(), e.cellWidth, e.minY, e.height, s.seaLevel(), e.fieldIds(),
                    PreviewRoads.of(s.registries(), s.dimension()), e.program(PreviewEngine.NO_FIELD).summary());
        }, Minecraft.getInstance());
    }

    public PreviewEngine engine() {
        return engine;
    }

    @Override
    public Info info() {
        return info;
    }

    @Override
    public String error() {
        return error;
    }

    @Override
    public String executor() {
        if (engine == null) {
            return "compiling";
        }
        GpuPreview any = gpu.values().stream().filter(g -> g != null).findFirst().orElse(null);
        if (any != null) {
            return "GPU " + GlUtil.getRenderer();
        }
        return "CPU " + (Runtime.getRuntime().availableProcessors() - 1) + " threads"
                + (gpuError != null ? " (" + gpuError + ")" : "");
    }

    private GpuPreview gpu(String field) {
        if (!preferGpu || gpuError != null) {
            return null;
        }
        VmProgram p = engine.program(field);
        if (gpu.containsKey(p)) {
            return gpu.get(p);
        }
        GpuPreview g = null;
        try {
            if (!GpuPreview.supported()) {
                gpuError = "no GL 4.3";
            } else {
                if (p.gpuEligible()) {
                    g = new GpuPreview(GpuPack.of(p));
                }
            }
        } catch (RuntimeException e) {
            WorldSystem.LOGGER.error("worldgen preview GPU path disabled", e);
            gpuError = e.getMessage();
        }
        gpu.put(p, g);
        return g;
    }

    @Override
    public boolean request(TileSpec spec, Consumer<PreviewTile> done) {
        PreviewEngine e = engine;
        if (closed || e == null) {
            return false;
        }
        GpuPreview g = gpu(spec.field());
        if (g != null) {
            if (g.full()) {
                return false;
            }
            int spacing = e.cellWidth << spec.level();
            int ox = (spec.tx() * PreviewTile.SIZE - 1) * spacing;
            int oz = (spec.tz() * PreviewTile.SIZE - 1) * spacing;
            return g.submit(ox, oz, spacing, e.minY, e.height, e.cellHeight, spec.fieldY(),
                    r -> PreviewEngine.async(() -> e.assemble(spec.level(), spec.tx(), spec.tz(), spec.field(),
                            spec.fieldY(), r.out(), "gpu", r.gpuNanos() / 1000L))
                            .whenCompleteAsync((t, x) -> finish(t, x, done), Minecraft.getInstance()));
        }
        if (cpuBusy >= CPU_TILES) {
            return false;
        }
        cpuBusy++;
        PreviewEngine.async(() -> e.tile(spec.level(), spec.tx(), spec.tz(), spec.field(), spec.fieldY()))
                .whenCompleteAsync((t, x) -> {
                    cpuBusy--;
                    finish(t, x, done);
                }, Minecraft.getInstance());
        return true;
    }

    private void finish(PreviewTile tile, Throwable failure, Consumer<PreviewTile> done) {
        if (failure != null) {
            WorldSystem.LOGGER.error("worldgen preview tile failed", failure);
            error = String.valueOf(failure.getCause() != null ? failure.getCause() : failure);
        }
        if (!closed) {
            done.accept(failure != null ? null : tile);
        }
    }

    @Override
    public void pump() {
        for (GpuPreview g : gpu.values()) {
            if (g != null) {
                g.poll();
            }
        }
    }

    @Override
    public CompletableFuture<ColumnInfo> inspect(int x, int z, String field, int fieldY) {
        PreviewEngine e = engine;
        if (e == null) {
            return CompletableFuture.failedFuture(new IllegalStateException("not ready"));
        }
        return PreviewEngine.async(() -> {
            var c = e.inspect(x, z, field, fieldY);
            return new ColumnInfo(x, z, c.height(), c.biome().unwrapKey().map(ResourceKey::location)
                    .orElse(PreviewEngine.UNKNOWN), c.climate(), c.field(), c.notes());
        });
    }

    @Override
    public void close() {
        closed = true;
        gpu.values().forEach(g -> {
            if (g != null) {
                g.close();
            }
        });
        gpu.clear();
    }
}
