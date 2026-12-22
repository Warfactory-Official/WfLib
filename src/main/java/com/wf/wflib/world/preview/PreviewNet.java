package com.wf.wflib.world.preview;

import com.wf.wflib.world.WorldSystem;
import com.wf.wflib.core.api.WFLib;

import com.wf.wflib.world.client.RemoteBackend;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.atomic.AtomicInteger;
import com.wf.wflib.platform.ids.Ids;

/** Dedicated-server preview: op 2, tiles computed on {@link #POOL} (half the cores), streamed per request. */
public final class PreviewNet {

    public static final int MAX_INFLIGHT = 4;
    public static final ForkJoinPool POOL = new ForkJoinPool(Math.max(1, Runtime.getRuntime().availableProcessors() / 2));
    private static final Map<UUID, AtomicInteger> INFLIGHT = new ConcurrentHashMap<>();

    private PreviewNet() {}

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> payloadType(String path) {
        return new CustomPacketPayload.Type<>(Ids.of(WFLib.MODID, path));
    }

    public record Open(ResourceLocation dimension) implements CustomPacketPayload {
        public static final Type<Open> TYPE = payloadType("preview_open");
        static final StreamCodec<FriendlyByteBuf, Open> CODEC = StreamCodec.of(
                (b, p) -> b.writeResourceLocation(p.dimension), b -> new Open(b.readResourceLocation()));

        @Override
        public Type<Open> type() {
            return TYPE;
        }
    }

    public record Opened(String label, int cellWidth, int minY, int height, int seaLevel, List<String> fieldIds,
            List<PreviewRoads.Line> roads, String program, String error) implements CustomPacketPayload {
        public static final Type<Opened> TYPE = payloadType("preview_opened");
        static final StreamCodec<FriendlyByteBuf, Opened> CODEC = StreamCodec.of(PreviewNet::write, PreviewNet::readOpened);

        @Override
        public Type<Opened> type() {
            return TYPE;
        }
    }

    public record TileRequest(int id, ResourceLocation dimension, int level, int tx, int tz, String field, int fieldY)
            implements CustomPacketPayload {
        public static final Type<TileRequest> TYPE = payloadType("preview_tile_request");
        static final StreamCodec<FriendlyByteBuf, TileRequest> CODEC = StreamCodec.of((b, p) -> {
            b.writeVarInt(p.id);
            b.writeResourceLocation(p.dimension);
            b.writeVarInt(p.level);
            b.writeInt(p.tx);
            b.writeInt(p.tz);
            b.writeUtf(p.field);
            b.writeInt(p.fieldY);
        }, b -> new TileRequest(b.readVarInt(), b.readResourceLocation(), b.readVarInt(), b.readInt(), b.readInt(),
                b.readUtf(), b.readInt()));

        @Override
        public Type<TileRequest> type() {
            return TYPE;
        }
    }

    public record TileData(int id, PreviewTile tile, String error) implements CustomPacketPayload {
        public static final Type<TileData> TYPE = payloadType("preview_tile");
        static final StreamCodec<FriendlyByteBuf, TileData> CODEC = StreamCodec.of(PreviewNet::write,
                PreviewNet::readTile);

        @Override
        public Type<TileData> type() {
            return TYPE;
        }
    }

    public record Inspect(int id, ResourceLocation dimension, int x, int z, String field, int fieldY)
            implements CustomPacketPayload {
        public static final Type<Inspect> TYPE = payloadType("preview_inspect");
        static final StreamCodec<FriendlyByteBuf, Inspect> CODEC = StreamCodec.of((b, p) -> {
            b.writeVarInt(p.id);
            b.writeResourceLocation(p.dimension);
            b.writeInt(p.x);
            b.writeInt(p.z);
            b.writeUtf(p.field);
            b.writeInt(p.fieldY);
        }, b -> new Inspect(b.readVarInt(), b.readResourceLocation(), b.readInt(), b.readInt(), b.readUtf(),
                b.readInt()));

        @Override
        public Type<Inspect> type() {
            return TYPE;
        }
    }

    public record ColumnData(int id, int height, ResourceLocation biome, double[] climate, double field,
            List<String> notes) implements CustomPacketPayload {
        public static final Type<ColumnData> TYPE = payloadType("preview_column");
        static final StreamCodec<FriendlyByteBuf, ColumnData> CODEC = StreamCodec.of((b, p) -> {
            b.writeVarInt(p.id);
            b.writeInt(p.height);
            b.writeResourceLocation(p.biome);
            for (double c : p.climate) {
                b.writeDouble(c);
            }
            b.writeDouble(p.field);
            b.writeVarInt(p.notes.size());
            p.notes.forEach(b::writeUtf);
        }, b -> {
            int id = b.readVarInt();
            int h = b.readInt();
            ResourceLocation biome = b.readResourceLocation();
            double[] c = new double[6];
            for (int i = 0; i < 6; i++) {
                c[i] = b.readDouble();
            }
            double field = b.readDouble();
            int nn = b.readVarInt();
            List<String> notes = new ArrayList<>(nn);
            for (int i = 0; i < nn; i++) {
                notes.add(b.readUtf());
            }
            return new ColumnData(id, h, biome, c, field, notes);
        });

        @Override
        public Type<ColumnData> type() {
            return TYPE;
        }
    }

    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        INFLIGHT.remove(event.getEntity().getUUID());
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("1").optional();
        r.playToServer(Open.TYPE, Open.CODEC, PreviewNet::onOpen);
        r.playToServer(TileRequest.TYPE, TileRequest.CODEC, PreviewNet::onTile);
        r.playToServer(Inspect.TYPE, Inspect.CODEC, PreviewNet::onInspect);
        r.playToClient(Opened.TYPE, Opened.CODEC, (p, c) -> c.enqueueWork(() -> RemoteBackend.onOpened(p)));
        r.playToClient(TileData.TYPE, TileData.CODEC, (p, c) -> c.enqueueWork(() -> RemoteBackend.onTile(p)));
        r.playToClient(ColumnData.TYPE, ColumnData.CODEC, (p, c) -> c.enqueueWork(() -> RemoteBackend.onColumn(p)));
    }

    private static ServerLevel level(IPayloadContext ctx, ResourceLocation dimension) {
        if (!(ctx.player() instanceof ServerPlayer player) || !player.hasPermissions(2)) {
            return null;
        }
        return player.server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
    }

    private static void onOpen(Open p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ServerLevel level = level(ctx, p.dimension);
            if (level == null) {
                ctx.reply(new Opened("", 4, 0, 0, 0, List.of(), List.of(), "", "needs op level 2 / unknown dimension"));
                return;
            }
            try {
                PreviewEngine e = PreviewCommands.engine(level);
                ctx.reply(new Opened(e.src.label(), e.cellWidth, e.minY, e.height, e.src.seaLevel(), e.fieldIds(),
                        PreviewRoads.of(level.registryAccess(), level.dimension()),
                        e.program(PreviewEngine.NO_FIELD).summary(), ""));
            } catch (RuntimeException ex) {
                WorldSystem.LOGGER.error("preview open failed", ex);
                ctx.reply(new Opened("", 4, 0, 0, 0, List.of(), List.of(), "", String.valueOf(ex)));
            }
        });
    }

    private static void onTile(TileRequest p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ServerLevel level = level(ctx, p.dimension);
            if (level == null) {
                return;
            }
            AtomicInteger n = INFLIGHT.computeIfAbsent(ctx.player().getUUID(), k -> new AtomicInteger());
            if (n.incrementAndGet() > MAX_INFLIGHT) {
                n.decrementAndGet();
                ctx.reply(new TileData(p.id, null, "busy"));
                return;
            }
            PreviewEngine e = PreviewCommands.engine(level);
            POOL.execute(() -> {
                TileData out;
                try {
                    out = new TileData(p.id, e.tile(p.level, p.tx, p.tz, p.field, p.fieldY, POOL), "");
                } catch (RuntimeException ex) {
                    out = new TileData(p.id, null, String.valueOf(ex));
                }
                n.decrementAndGet();
                TileData reply = out;
                level.getServer().execute(() -> {
                    if (ctx.player() instanceof ServerPlayer sp && !sp.hasDisconnected()) {
                        PacketDistributor.sendToPlayer(sp, reply);
                    }
                });
            });
        });
    }

    private static void onInspect(Inspect p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ServerLevel level = level(ctx, p.dimension);
            if (level == null) {
                return;
            }
            PreviewEngine e = PreviewCommands.engine(level);
            POOL.execute(() -> {
                var c = e.inspect(p.x, p.z, p.field, p.fieldY);
                var reply = new ColumnData(p.id, c.height(), c.biome().unwrapKey().map(ResourceKey::location)
                        .orElse(PreviewEngine.UNKNOWN), c.climate(), c.field(), c.notes());
                level.getServer().execute(() -> {
                    if (ctx.player() instanceof ServerPlayer sp && !sp.hasDisconnected()) {
                        PacketDistributor.sendToPlayer(sp, reply);
                    }
                });
            });
        });
    }

    // ---- codecs ----

    private static void write(FriendlyByteBuf b, Opened p) {
        b.writeUtf(p.label);
        b.writeVarInt(p.cellWidth);
        b.writeInt(p.minY);
        b.writeVarInt(p.height);
        b.writeInt(p.seaLevel);
        b.writeVarInt(p.fieldIds.size());
        p.fieldIds.forEach(b::writeUtf);
        b.writeVarInt(p.roads.size());
        for (PreviewRoads.Line l : p.roads) {
            b.writeVarInt(l.x().length);
            b.writeBoolean(l.track());
            int px = 0;
            int pz = 0;
            for (int i = 0; i < l.x().length; i++) {
                b.writeVarInt(zigzag(l.x()[i] - px));
                b.writeVarInt(zigzag(l.z()[i] - pz));
                px = l.x()[i];
                pz = l.z()[i];
            }
        }
        b.writeUtf(p.program, 4096);
        b.writeUtf(p.error, 4096);
    }

    private static Opened readOpened(FriendlyByteBuf b) {
        String label = b.readUtf();
        int cell = b.readVarInt();
        int minY = b.readInt();
        int height = b.readVarInt();
        int sea = b.readInt();
        int nf = b.readVarInt();
        List<String> fields = new ArrayList<>(nf);
        for (int i = 0; i < nf; i++) {
            fields.add(b.readUtf());
        }
        int nr = b.readVarInt();
        List<PreviewRoads.Line> roads = new ArrayList<>(nr);
        for (int r = 0; r < nr; r++) {
            int n = b.readVarInt();
            boolean track = b.readBoolean();
            int[] x = new int[n];
            int[] z = new int[n];
            int px = 0;
            int pz = 0;
            for (int i = 0; i < n; i++) {
                px += unzigzag(b.readVarInt());
                pz += unzigzag(b.readVarInt());
                x[i] = px;
                z[i] = pz;
            }
            roads.add(new PreviewRoads.Line(x, z, track));
        }
        return new Opened(label, cell, minY, height, sea, fields, roads, b.readUtf(4096), b.readUtf(4096));
    }

    private static void write(FriendlyByteBuf b, TileData p) {
        b.writeVarInt(p.id);
        b.writeUtf(p.error);
        PreviewTile t = p.tile;
        b.writeBoolean(t != null);
        if (t == null) {
            return;
        }
        b.writeVarInt(t.level);
        b.writeInt(t.tx);
        b.writeInt(t.tz);
        b.writeVarInt(t.spacing);
        for (short h : t.height) {
            b.writeShort(h);
        }
        b.writeVarInt(t.palette.size());
        t.palette.forEach(b::writeResourceLocation);
        for (short v : t.biome) {
            b.writeShort(v);
        }
        b.writeBoolean(t.field != null);
        if (t.field != null) {
            for (float v : t.field) {
                b.writeFloat(v);
            }
        }
        b.writeBoolean(t.fieldLabels != null);
        if (t.fieldLabels != null) {
            b.writeVarInt(t.fieldLabels.size());
            t.fieldLabels.forEach(b::writeUtf);
        }
        b.writeUtf(t.fieldId);
        b.writeInt(t.fieldY);
        b.writeVarLong(t.micros);
    }

    private static TileData readTile(FriendlyByteBuf b) {
        int id = b.readVarInt();
        String error = b.readUtf();
        if (!b.readBoolean()) {
            return new TileData(id, null, error);
        }
        int level = b.readVarInt();
        int tx = b.readInt();
        int tz = b.readInt();
        int spacing = b.readVarInt();
        short[] h = new short[PreviewTile.SPAN * PreviewTile.SPAN];
        for (int i = 0; i < h.length; i++) {
            h[i] = b.readShort();
        }
        int np = b.readVarInt();
        List<ResourceLocation> palette = new ArrayList<>(np);
        for (int i = 0; i < np; i++) {
            palette.add(b.readResourceLocation());
        }
        short[] biome = new short[PreviewTile.SIZE * PreviewTile.SIZE];
        for (int i = 0; i < biome.length; i++) {
            biome[i] = b.readShort();
        }
        float[] field = null;
        if (b.readBoolean()) {
            field = new float[biome.length];
            for (int i = 0; i < field.length; i++) {
                field[i] = b.readFloat();
            }
        }
        List<String> labels = null;
        if (b.readBoolean()) {
            int nl = b.readVarInt();
            labels = new ArrayList<>(nl);
            for (int i = 0; i < nl; i++) {
                labels.add(b.readUtf());
            }
        }
        String fieldId = b.readUtf();
        int fieldY = b.readInt();
        long micros = b.readVarLong();
        return new TileData(id, new PreviewTile(level, tx, tz, spacing, h, biome, palette, field, labels, fieldId,
                fieldY, "server", micros), error);
    }

    private static int zigzag(int v) {
        return (v << 1) ^ (v >> 31);
    }

    private static int unzigzag(int v) {
        return (v >>> 1) ^ -(v & 1);
    }
}
