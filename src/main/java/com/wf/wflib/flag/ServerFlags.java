package com.wf.wflib.flag;

import com.mojang.logging.LogUtils;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.flag.api.FlagDefaults;
import com.wf.wflib.flag.message.ServerFlagList;
import com.wf.wflib.flag.message.ServerFlagPart;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Stream;

/** The flags players can pick: pictures of the server's mods, and its own files, which are sent to the clients. Server thread. */
public final class ServerFlags {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Limits as WarForge's, so one file fits both. */
    private static final int MAX_BYTES = 2 * 1024 * 1024;
    private static final int MIN_SIDE = 8;
    private static final int MAX_SIDE = 512;
    private static final int MAX_ASPECT = 2;
    private static final int PARTS_PER_TICK = 2;
    private static final String PNG = ".png";

    private record Part(ResourceLocation id, byte[] png, int index) {
        ServerFlagPart packet() {
            int from = index * ServerFlagPart.SIZE;
            return new ServerFlagPart(id, index, parts(png),
                    Arrays.copyOfRange(png, from, Math.min(png.length, from + ServerFlagPart.SIZE)));
        }
    }

    private static Set<ResourceLocation> bundled = Set.of();
    private static Map<ResourceLocation, byte[]> custom = Map.of();
    private static final Map<UUID, Queue<Part>> PENDING = new HashMap<>();

    private ServerFlags() {
    }

    static void load() {
        PENDING.clear();
        try {
            bundled = bundled();
            custom = read(Files.createDirectories(FMLPaths.GAMEDIR.get().resolve("resources/wflib/flags")));
        } catch (IOException e) {
            LOGGER.error("Flags not loaded", e);
        }
    }

    public static boolean offers(ResourceLocation id) {
        return bundled.contains(id) || custom.containsKey(id);
    }

    static void sync(ServerPlayer player) {
        // Flashback's recorded players have no channels.
        if (!player.connection.hasChannel(ServerFlagList.TYPE)) {
            return;
        }
        List<ResourceLocation> ids = new ArrayList<>(custom.keySet());
        ids.addAll(bundled);
        PacketDistributor.sendToPlayer(player, new ServerFlagList(ids));
        Queue<Part> queue = new ArrayDeque<>();
        custom.forEach((id, png) -> {
            for (int i = 0; i < parts(png); i++) {
                queue.add(new Part(id, png, i));
            }
        });
        PENDING.put(player.getUUID(), queue);
    }

    static void tick(MinecraftServer server) {
        PENDING.entrySet().removeIf(entry -> {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            for (int i = 0; player != null && i < PARTS_PER_TICK && !entry.getValue().isEmpty(); i++) {
                PacketDistributor.sendToPlayer(player, entry.getValue().remove().packet());
            }
            return player == null || entry.getValue().isEmpty();
        });
    }

    private static int parts(byte[] png) {
        return (png.length + ServerFlagPart.SIZE - 1) / ServerFlagPart.SIZE;
    }

    private static Set<ResourceLocation> bundled() throws IOException {
        Set<ResourceLocation> found = new TreeSet<>();
        for (var mod : ModList.get().getModFiles()) {
            Path assets = mod.getFile().findResource("assets");
            if (!Files.isDirectory(assets)) {
                continue;
            }
            try (Stream<Path> namespaces = Files.list(assets)) {
                for (Path namespace : namespaces.toList()) {
                    Path root = namespace.resolve("textures").resolve("flag");
                    if (Files.isDirectory(root)) {
                        String name = namespace.getFileName().toString().replace("/", "");
                        try (Stream<Path> files = Files.walk(root)) {
                            files.map(file -> root.relativize(file).toString().replace('\\', '/')).filter(path -> path.endsWith(PNG))
                                    .forEach(path -> found.add(Ids.of(name, path.substring(0, path.length() - PNG.length()))));
                        }
                    }
                }
            }
        }
        return found;
    }

    /** Re-encoded as PNG: clients never get a file's own bytes. */
    static Map<ResourceLocation, byte[]> read(Path dir) throws IOException {
        Map<ResourceLocation, byte[]> found = new TreeMap<>();
        List<Path> files;
        try (Stream<Path> list = Files.list(dir)) {
            files = list.filter(Files::isRegularFile).sorted().toList();
        }
        for (Path file : files) {
            String name = file.getFileName().toString().replaceFirst("\\.[^.]*$", "").toLowerCase(Locale.ROOT).replace(' ', '_');
            ResourceLocation id = name.isEmpty() ? null : Ids.tryParse(WFLib.MODID + ":" + FlagDefaults.CUSTOM + name);
            if (id == null) {
                LOGGER.warn("Flag {} skipped: name takes a-z 0-9 _ - . only", file);
                continue;
            }
            try {
                found.put(id, png(file));
            } catch (IOException e) {
                LOGGER.warn("Flag {} skipped: {}", file, e.getMessage());
            }
        }
        return found;
    }

    private static byte[] png(Path file) throws IOException {
        if (Files.size(file) > MAX_BYTES) {
            throw new IOException("larger than " + MAX_BYTES + " bytes");
        }
        byte[] raw = Files.readAllBytes(file);
        checkSize(raw);
        BufferedImage source = ImageIO.read(new ByteArrayInputStream(raw));
        BufferedImage clean = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = clean.createGraphics();
        graphics.drawImage(source, 0, 0, null);
        graphics.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(clean, "PNG", out);
        return out.toByteArray();
    }

    /** From the header: a small file can unpack to gigabytes. */
    private static void checkSize(byte[] raw) throws IOException {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(raw))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                throw new IOException("not a readable image");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                int shorter = Math.min(width, height);
                int longer = Math.max(width, height);
                if (shorter < MIN_SIDE || longer > MAX_SIDE || longer > shorter * MAX_ASPECT) {
                    throw new IOException(width + "x" + height + ", allowed: sides " + MIN_SIDE + " to " + MAX_SIDE
                            + ", one at most " + MAX_ASPECT + "x the other");
                }
            } finally {
                reader.dispose();
            }
        }
    }
}
