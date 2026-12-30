package com.wf.wflib.world.reveal.client;

import com.wf.wflib.world.WorldSystem;
import com.wf.wflib.world.reveal.MapReveal;
import com.wf.wflib.world.reveal.MapSnapshot;
import com.wf.wflib.world.reveal.client.journeymap.JourneyMapReveal;
import com.wf.wflib.world.reveal.client.journeymap.JourneyMapUnderlay;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/** Receives the server's snapshot once per hash ({@code <gamedir>/wflib/map_snapshots/}), paints map mods from it. */
public final class RevealClient {

    public static final RevealClient INSTANCE = new RevealClient();

    private static volatile RevealPainter painter;
    private static long receiving;
    private static byte[] buffer;
    private static int received;

    private RevealClient() {}

    @Nullable
    public static RevealPainter painter() {
        return painter;
    }

    public static Executor background() {
        return Util.backgroundExecutor();
    }

    static Path cache(long hash) {
        return FMLPaths.GAMEDIR.get().resolve("wflib").resolve("map_snapshots")
                .resolve(Long.toHexString(hash) + ".bin");
    }

    public static void onOffer(MapReveal.Offer p) {
        RevealPainter current = painter;
        if (current != null && current.hash == p.hash()) {
            return;
        }
        Path file = cache(p.hash());
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (Files.isRegularFile(file)) {
            CompletableFuture.supplyAsync(() -> {
                try {
                    return Files.readAllBytes(file);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }, Util.backgroundExecutor()).thenAccept(bytes -> install(p.hash(), bytes, connection, false))
                    .exceptionally(e -> fail("cache read " + file, e));
            return;
        }
        if (p.size() <= 0 || p.size() > MapReveal.MAX_SIZE) {
            return;
        }
        receiving = p.hash();
        buffer = new byte[p.size()];
        received = 0;
        PacketDistributor.sendToServer(new MapReveal.Request(p.hash()));
    }

    public static void onChunk(MapReveal.Chunk p) {
        byte[] buf = buffer;
        if (buf == null || p.hash() != receiving || p.offset() < 0 || p.offset() + p.data().length > buf.length) {
            return;
        }
        System.arraycopy(p.data(), 0, buf, p.offset(), p.data().length);
        received += p.data().length;
        PacketDistributor.sendToServer(new MapReveal.Ack(p.hash(), p.offset()));
        if (received == buf.length) {
            buffer = null;
            ClientPacketListener connection = Minecraft.getInstance().getConnection();
            CompletableFuture.runAsync(() -> install(p.hash(), buf, connection, true), Util.backgroundExecutor())
                    .exceptionally(e -> fail("received snapshot", e));
        }
    }

    /** Background thread. */
    private static void install(long hash, byte[] bytes, ClientPacketListener connection, boolean store) {
        if (MapReveal.hash(bytes) != hash) {
            throw new IllegalStateException("snapshot hash mismatch");
        }
        MapSnapshot snapshot;
        try {
            snapshot = MapSnapshot.read(new ByteArrayInputStream(bytes));
            if (store && !snapshot.rough()) {
                Path file = cache(hash);
                Files.createDirectories(file.getParent());
                Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
                Files.write(tmp, bytes);
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.getConnection() != connection || mc.level == null) {
                return;
            }
            RevealColors colors = new RevealColors(mc.level.registryAccess(), snapshot.palette);
            painter = new RevealPainter(hash, snapshot, colors.surface, colors.water, colors.biome);
            WorldSystem.LOGGER.info("map reveal: snapshot {} installed", Long.toHexString(hash));
            if (ModList.get().isLoaded("journeymap")) {
                JourneyMapReveal.refresh(hash);
            }
        });
    }

    private static Void fail(String what, Throwable e) {
        WorldSystem.LOGGER.error("map reveal: {} failed", what, e);
        return null;
    }

    @SubscribeEvent
    public void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        painter = null;
        buffer = null;
        if (ModList.get().isLoaded("journeymap")) {
            JourneyMapUnderlay.clear();
        }
    }
}
