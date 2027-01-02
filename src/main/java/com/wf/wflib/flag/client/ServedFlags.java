package com.wf.wflib.flag.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.flag.message.ServerFlagPart;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/** What the server offers, and the pictures it sent. Render thread. */
public final class ServedFlags {
    private static final Logger LOGGER = LogUtils.getLogger();

    public record Picture(ResourceLocation texture, float aspect) {
    }

    private static List<ResourceLocation> offered = List.of();
    private static final Map<ResourceLocation, Picture> PICTURES = new HashMap<>();
    private static final Map<ResourceLocation, ByteArrayOutputStream> DOWNLOADS = new HashMap<>();
    /** Decodes begun under an earlier list are dropped. */
    private static int session;

    private ServedFlags() {
    }

    public static List<ResourceLocation> offered() {
        return offered;
    }

    @Nullable
    public static Picture picture(ResourceLocation id) {
        return PICTURES.get(id);
    }

    public static void offer(List<ResourceLocation> ids) {
        session++;
        offered = List.copyOf(ids);
        DOWNLOADS.clear();
        Set<ResourceLocation> kept = Set.copyOf(ids);
        PICTURES.entrySet().removeIf(entry -> {
            boolean gone = !kept.contains(entry.getKey());
            if (gone) {
                release(entry.getValue());
            }
            return gone;
        });
    }

    public static void receive(ServerFlagPart part) {
        ByteArrayOutputStream download = DOWNLOADS.computeIfAbsent(part.id(), id -> new ByteArrayOutputStream());
        download.writeBytes(part.data());
        if (part.index() + 1 < part.total()) {
            return;
        }
        DOWNLOADS.remove(part.id());
        byte[] png = download.toByteArray();
        int begun = session;
        CompletableFuture.runAsync(() -> {
            try {
                NativeImage image = NativeImage.read(new ByteArrayInputStream(png));
                Minecraft.getInstance().execute(() -> install(part.id(), Arrays.hashCode(png), image, begun));
            } catch (IOException e) {
                LOGGER.error("Flag {} from the server", part.id(), e);
            }
        });
    }

    /** Content hash in the name: a changed picture never meets a renderer's cached texture. */
    private static void install(ResourceLocation id, int hash, NativeImage image, int begun) {
        ResourceLocation texture = Ids.of(WFLib.MODID, "served_flag/" + id.getPath() + "/" + Integer.toHexString(hash));
        Picture old = PICTURES.get(id);
        if (begun != session || old != null && old.texture.equals(texture)) {
            image.close();
            return;
        }
        if (old != null) {
            release(old);
        }
        float aspect = image.getWidth() / (float) image.getHeight();
        Minecraft.getInstance().getTextureManager().register(texture, new DynamicTexture(image));
        PICTURES.put(id, new Picture(texture, aspect));
    }

    private static void release(Picture picture) {
        Minecraft.getInstance().getTextureManager().release(picture.texture);
    }
}
