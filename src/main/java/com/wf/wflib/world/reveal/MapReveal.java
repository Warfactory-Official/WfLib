package com.wf.wflib.world.reveal;

import com.wf.wflib.world.api.PlanetShapes;
import org.jetbrains.annotations.Nullable;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.world.WorldSystem;
import com.wf.wflib.world.preview.PreviewCommands;
import com.wf.wflib.world.preview.PreviewRoads;
import com.wf.wflib.world.reveal.client.RevealClient;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinWorkerThread;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import com.wf.wflib.platform.ids.Ids;

/**
 * Server: snapshot built once per world ({@code <world>/wflib/map_snapshot.bin}) on a background thread, offered to
 * every player, streamed {@link #CHUNK} bytes at a time with {@link #WINDOW} unacknowledged chunks in flight.
 */
public final class MapReveal {

    public static final MapReveal INSTANCE = new MapReveal();
    public static final int CHUNK = 256 * 1024;
    static final int WINDOW = 4;
    public static final int MAX_SIZE = 256 * 1024 * 1024;

    private record Ready(long hash, byte[] bytes) {}

    private static final class Stream {
        final Ready ready;
        int offset;
        int inflight;

        Stream(Ready ready) {
            this.ready = ready;
        }
    }

    private volatile Ready ready;
    /** Per server session; a stopped session's worker never resumes on the next one. */
    private volatile AtomicBoolean session = new AtomicBoolean();
    private final Map<UUID, Stream> streams = new ConcurrentHashMap<>();

    private MapReveal() {}

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> payloadType(String path) {
        return new CustomPacketPayload.Type<>(Ids.of(WFLib.MODID, path));
    }

    public record Offer(long hash, int size) implements CustomPacketPayload {
        public static final Type<Offer> TYPE = payloadType("map_reveal_offer");
        static final StreamCodec<FriendlyByteBuf, Offer> CODEC = StreamCodec.of((b, p) -> {
            b.writeLong(p.hash);
            b.writeVarInt(p.size);
        }, b -> new Offer(b.readLong(), b.readVarInt()));

        @Override
        public Type<Offer> type() {
            return TYPE;
        }
    }

    public record Request(long hash) implements CustomPacketPayload {
        public static final Type<Request> TYPE = payloadType("map_reveal_request");
        static final StreamCodec<FriendlyByteBuf, Request> CODEC = StreamCodec.of((b, p) -> b.writeLong(p.hash),
                b -> new Request(b.readLong()));

        @Override
        public Type<Request> type() {
            return TYPE;
        }
    }

    public record Chunk(long hash, int offset, byte[] data) implements CustomPacketPayload {
        public static final Type<Chunk> TYPE = payloadType("map_reveal_chunk");
        static final StreamCodec<FriendlyByteBuf, Chunk> CODEC = StreamCodec.of((b, p) -> {
            b.writeLong(p.hash);
            b.writeVarInt(p.offset);
            b.writeByteArray(p.data);
        }, b -> new Chunk(b.readLong(), b.readVarInt(), b.readByteArray(CHUNK)));

        @Override
        public Type<Chunk> type() {
            return TYPE;
        }
    }

    public record Ack(long hash, int offset) implements CustomPacketPayload {
        public static final Type<Ack> TYPE = payloadType("map_reveal_ack");
        static final StreamCodec<FriendlyByteBuf, Ack> CODEC = StreamCodec.of((b, p) -> {
            b.writeLong(p.hash);
            b.writeVarInt(p.offset);
        }, b -> new Ack(b.readLong(), b.readVarInt()));

        @Override
        public Type<Ack> type() {
            return TYPE;
        }
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("1").optional();
        r.playToClient(Offer.TYPE, Offer.CODEC, (p, c) -> c.enqueueWork(() -> RevealClient.onOffer(p)));
        r.playToClient(Chunk.TYPE, Chunk.CODEC, (p, c) -> c.enqueueWork(() -> RevealClient.onChunk(p)));
        r.playToServer(Request.TYPE, Request.CODEC, (p, c) -> c.enqueueWork(() -> INSTANCE.onRequest(p, c)));
        r.playToServer(Ack.TYPE, Ack.CODEC, (p, c) -> c.enqueueWork(() -> INSTANCE.onAck(p, c)));
    }

    public static long hash(byte[] bytes) {
        try {
            return ByteBuffer.wrap(MessageDigest.getInstance("SHA-256").digest(bytes)).getLong();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @SubscribeEvent
    public void onServerStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        ready = null;
        AtomicBoolean stopped = new AtomicBoolean();
        session = stopped;
        if (!RevealConfig.revealMap()
                || !(server.overworld().getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator)) {
            return;
        }
        var zone = MapSnapshot.zone(server.registryAccess(),
                PlanetShapes.of(server.overworld().getChunkSource().getGenerator()));
        if (zone.isEmpty()) {
            WorldSystem.LOGGER.info("map reveal: no zone_distance density function, not a wfworld world");
            return;
        }
        Path file = server.getWorldPath(LevelResource.ROOT).resolve(WFLib.MODID).resolve("map_snapshot.bin");
        Thread worker = new Thread(() -> {
            try {
                if (Files.isRegularFile(file)) {
                    publish(server, Files.readAllBytes(file), stopped);
                    return;
                }
                ForkJoinPool pool = pool();
                try {
                    var builder = new MapSnapshot.Builder(PreviewCommands.engine(server.overworld()), zone.get(),
                            PreviewRoads.of(server.registryAccess(), Level.OVERWORLD), pool, stopped::get,
                            PlanetShapes.of(server.overworld().getChunkSource().getGenerator()));
                    publish(server, bytes(builder::rough), stopped);
                    byte[] fine = bytes(builder::fine);
                    if (fine != null) {
                        save(file, fine);
                        publish(server, fine, stopped);
                    }
                } finally {
                    pool.shutdown();
                }
            } catch (IOException | RuntimeException e) {
                WorldSystem.LOGGER.error("map reveal: snapshot failed", e);
            }
        }, "wflib-map-reveal");
        worker.setDaemon(true);
        worker.setPriority(Thread.MIN_PRIORITY);
        worker.start();
    }

    private void publish(MinecraftServer server, byte @Nullable [] bytes, AtomicBoolean stopped) {
        if (bytes == null) {
            return;
        }
        Ready r = new Ready(hash(bytes), bytes);
        server.execute(() -> {
            if (!stopped.get()) {
                ready = r;
                server.getPlayerList().getPlayers().forEach(this::offer);
            }
        });
    }

    /** Half the cores, lowest priority: chunks go first. Linux ignores the priority unless told otherwise. */
    private static ForkJoinPool pool() {
        return new ForkJoinPool(Math.max(1, Runtime.getRuntime().availableProcessors() / 2), p -> {
            ForkJoinWorkerThread t = ForkJoinPool.defaultForkJoinWorkerThreadFactory.newThread(p);
            t.setName("wflib-map-reveal-" + t.getPoolIndex());
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            return t;
        }, null, false);
    }

    /** Null once stopped. */
    private static byte @Nullable [] bytes(Supplier<@Nullable MapSnapshot> picture) throws IOException {
        long started = System.nanoTime();
        MapSnapshot snapshot = picture.get();
        if (snapshot == null) {
            return null;
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        snapshot.write(out);
        byte[] bytes = out.toByteArray();
        if (bytes.length > MAX_SIZE) {
            throw new IOException("snapshot " + bytes.length + " B > " + MAX_SIZE);
        }
        WorldSystem.LOGGER.info("map reveal: {}x{} samples every {} blocks, {} KiB, {} s", snapshot.width,
                snapshot.depth, snapshot.spacing, bytes.length / 1024, (System.nanoTime() - started) / 1_000_000_000L);
        return bytes;
    }

    private static void save(Path file, byte[] bytes) throws IOException {
        Files.createDirectories(file.getParent());
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.write(tmp, bytes);
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    @SubscribeEvent
    public void onServerStopping(ServerStoppingEvent event) {
        session.set(true);
        ready = null;
        streams.clear();
    }

    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (ready != null && event.getEntity() instanceof ServerPlayer player) {
            offer(player);
        }
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        Stream s = streams.remove(event.getEntity().getUUID());
        if (s != null) {
            WorldSystem.LOGGER.info("map reveal: {} left, transfer stopped at {}/{} KiB",
                    event.getEntity().getName().getString(), s.offset / 1024, s.ready.bytes.length / 1024);
        }
    }

    private void offer(ServerPlayer player) {
        Ready r = ready;
        if (r != null && player.connection.hasChannel(Offer.TYPE)) {
            PacketDistributor.sendToPlayer(player, new Offer(r.hash, r.bytes.length));
        }
    }

    private void onRequest(Request p, IPayloadContext ctx) {
        Ready r = ready;
        if (r == null || r.hash != p.hash || !(ctx.player() instanceof ServerPlayer player)) {
            return;
        }
        Stream s = new Stream(r);
        streams.put(player.getUUID(), s);
        WorldSystem.LOGGER.info("map reveal: sending {} KiB to {}", r.bytes.length / 1024,
                player.getName().getString());
        pump(player, s);
    }

    private void onAck(Ack p, IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer player)) {
            return;
        }
        Stream s = streams.get(player.getUUID());
        if (s == null || s.ready.hash != p.hash) {
            return;
        }
        s.inflight--;
        pump(player, s);
    }

    private void pump(ServerPlayer player, Stream s) {
        if (player.hasDisconnected()) {
            streams.remove(player.getUUID(), s);
            return;
        }
        byte[] bytes = s.ready.bytes;
        while (s.inflight < WINDOW && s.offset < bytes.length) {
            int end = Math.min(bytes.length, s.offset + CHUNK);
            PacketDistributor.sendToPlayer(player, new Chunk(s.ready.hash, s.offset, Arrays.copyOfRange(bytes,
                    s.offset, end)));
            s.offset = end;
            s.inflight++;
        }
        if (s.offset >= bytes.length && s.inflight == 0 && streams.remove(player.getUUID(), s)) {
            WorldSystem.LOGGER.info("map reveal: sent to {}", player.getName().getString());
        }
    }
}
