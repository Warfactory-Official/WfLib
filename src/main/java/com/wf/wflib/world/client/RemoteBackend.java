package com.wf.wflib.world.client;

import com.wf.wflib.world.preview.PreviewNet;
import com.wf.wflib.world.preview.PreviewTile;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** Tiles computed by the server ({@link PreviewNet}); one live instance. */
public final class RemoteBackend implements PreviewBackend {

    private static RemoteBackend current;

    private final ResourceLocation dimension;
    private Info info;
    private String error;
    private int nextId;
    private final Int2ObjectOpenHashMap<Consumer<PreviewTile>> tiles = new Int2ObjectOpenHashMap<>();
    private final Int2ObjectOpenHashMap<CompletableFuture<ColumnInfo>> columns = new Int2ObjectOpenHashMap<>();
    private final Int2ObjectOpenHashMap<int[]> columnPos = new Int2ObjectOpenHashMap<>();

    public RemoteBackend(ResourceLocation dimension) {
        this.dimension = dimension;
        current = this;
        PacketDistributor.sendToServer(new PreviewNet.Open(dimension));
    }

    public static void onOpened(PreviewNet.Opened p) {
        RemoteBackend b = current;
        if (b == null) {
            return;
        }
        if (!p.error().isEmpty()) {
            b.error = p.error();
            return;
        }
        b.info = new Info(p.label() + " (server)", p.cellWidth(), p.minY(), p.height(), p.seaLevel(), p.fieldIds(),
                p.roads(), p.program());
    }

    public static void onTile(PreviewNet.TileData p) {
        RemoteBackend b = current;
        if (b == null) {
            return;
        }
        Consumer<PreviewTile> done = b.tiles.remove(p.id());
        if (p.tile() == null && !p.error().equals("busy")) {
            b.error = p.error();
        }
        if (done != null) {
            done.accept(p.tile());
        }
    }

    public static void onColumn(PreviewNet.ColumnData p) {
        RemoteBackend b = current;
        if (b == null) {
            return;
        }
        var f = b.columns.remove(p.id());
        int[] pos = b.columnPos.remove(p.id());
        if (f != null) {
            f.complete(new ColumnInfo(pos[0], pos[1], p.height(), p.biome(), p.climate(), p.field(), p.notes()));
        }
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
        return "server CPU";
    }

    @Override
    public boolean request(TileSpec spec, Consumer<PreviewTile> done) {
        if (info == null || current != this || tiles.size() >= PreviewNet.MAX_INFLIGHT) {
            return false;
        }
        int id = nextId++;
        tiles.put(id, done);
        PacketDistributor.sendToServer(new PreviewNet.TileRequest(id, dimension, spec.level(), spec.tx(), spec.tz(),
                spec.field(), spec.fieldY()));
        return true;
    }

    @Override
    public void pump() {}

    @Override
    public CompletableFuture<ColumnInfo> inspect(int x, int z, String field, int fieldY) {
        if (info == null || current != this) {
            return CompletableFuture.failedFuture(new IllegalStateException("not ready"));
        }
        int id = nextId++;
        var f = new CompletableFuture<ColumnInfo>();
        columns.put(id, f);
        columnPos.put(id, new int[] { x, z });
        PacketDistributor.sendToServer(new PreviewNet.Inspect(id, dimension, x, z, field, fieldY));
        return f;
    }

    @Override
    public void close() {
        if (current == this) {
            current = null;
        }
        tiles.clear();
        columns.clear();
    }
}
