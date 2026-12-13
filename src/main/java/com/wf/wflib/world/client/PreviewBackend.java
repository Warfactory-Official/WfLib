package com.wf.wflib.world.client;

import com.wf.wflib.world.preview.PreviewRoads;
import com.wf.wflib.world.preview.PreviewTile;

import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** Tile source behind {@link WorldPreviewScreen}: local engine (GPU or CPU) or the server. */
public interface PreviewBackend extends AutoCloseable {

    record TileSpec(int level, int tx, int tz, String field, int fieldY) {}

    record ColumnInfo(int x, int z, int height, ResourceLocation biome, double[] climate, double field,
            List<String> notes) {}

    record Info(String label, int cellWidth, int minY, int height, int seaLevel, List<String> fieldIds,
            List<PreviewRoads.Line> roads, String program) {}

    /** Null until the backend is ready. */
    Info info();

    /** Failure that made the backend unusable, else null. */
    String error();

    /** Current executor ("GPU ...", "CPU n threads", "server"). */
    String executor();

    /** False when saturated; ask again next frame. {@code done(null)} = failed. */
    boolean request(TileSpec spec, Consumer<PreviewTile> done);

    /** Render thread, once per frame. */
    void pump();

    CompletableFuture<ColumnInfo> inspect(int x, int z, String field, int fieldY);

    @Override
    void close();
}
