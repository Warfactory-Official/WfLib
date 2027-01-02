package com.wf.wflib.flag.api.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.flag.api.FlagImage;
import com.wf.wflib.flag.api.FlagDefaults;
import com.wf.wflib.compat.api.client.WarforgeFlags;
import com.wf.wflib.flag.client.ServedFlags;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** Every {@code textures/flag/**.png} of every namespace, the server's pictures, and WarForge's own flag textures. */
public final class FlagImages implements ResourceManagerReloadListener {
    private static final FileToIdConverter FILES = new FileToIdConverter("textures/flag", ".png");
    private static final Flag BLANK = new Flag(FILES.idToFile(FlagDefaults.WHITE), null);

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String COUNTRY = "country/";

    private static Map<ResourceLocation, Flag> flags = Map.of();
    /** Bundled country -> WarForge flag id. */
    private static Map<ResourceLocation, String> countries = Map.of();

    private static final class Flag {
        private static final float PLAIN = 1.5f;

        private final ResourceLocation texture;
        @Nullable
        private Resource unread;
        private float aspect = PLAIN;

        private Flag(ResourceLocation texture, @Nullable Resource unread) {
            this.texture = texture;
            this.unread = unread;
        }

        /** Full decode: jar pictures are WebP under a .png name, PngInfo refuses them. */
        private float aspect() {
            if (unread != null) {
                try (InputStream in = unread.open(); NativeImage image = NativeImage.read(in)) {
                    aspect = image.getWidth() / (float) image.getHeight();
                } catch (IOException e) {
                    LOGGER.error("Flag picture {} from {}", texture, unread.sourcePackId(), e);
                }
                unread = null;
            }
            return aspect;
        }
    }

    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        Map<ResourceLocation, Flag> found = new TreeMap<>();
        FILES.listMatchingResources(manager)
                .forEach((file, resource) -> found.put(FILES.fileToId(file), new Flag(file, resource)));
        flags = found;
        countries = found.keySet().stream()
                .filter(id -> id.getNamespace().equals(WFLib.MODID) && id.getPath().startsWith(COUNTRY))
                .collect(Collectors.toMap(id -> id, id -> "custom:" + id.getPath().substring(COUNTRY.length())));
    }

    /** @param factionFlag WarForge flag id, read for a faction image only */
    public static ResourceLocation texture(FlagImage image, String factionFlag) {
        ResourceLocation texture = WarforgeFlags.texture(warforgeFlag(image, factionFlag));
        if (texture != null) {
            return texture;
        }
        ServedFlags.Picture served = served(image);
        return served != null ? served.texture() : own(image).texture;
    }

    public static float aspect(FlagImage image, String factionFlag) {
        int[] size = WarforgeFlags.size(warforgeFlag(image, factionFlag));
        if (size != null) {
            return size[0] / (float) size[1];
        }
        ServedFlags.Picture served = served(image);
        return served != null ? served.aspect() : own(image).aspect();
    }

    @Nullable
    private static ServedFlags.Picture served(FlagImage image) {
        return image instanceof FlagImage.Resource resource ? ServedFlags.picture(resource.id()) : null;
    }

    private static Flag own(FlagImage image) {
        return image instanceof FlagImage.Resource resource ? flags.getOrDefault(resource.id(), BLANK) : BLANK;
    }

    /** Countries: WarForge's already loaded copy (server overrides included) wins over the bundled picture. */
    private static String warforgeFlag(FlagImage image, String factionFlag) {
        return image instanceof FlagImage.Resource resource ? countries.getOrDefault(resource.id(), "") : factionFlag;
    }
}
