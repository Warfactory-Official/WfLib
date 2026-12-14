package com.wf.wflib.world.live;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.AbstractPackResources;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import com.wf.wflib.platform.ids.Ids;

/** Generated pack served from memory: path -> bytes, pack-root relative. */
public final class MemoryPack extends AbstractPackResources {

    private final Map<String, byte[]> files;

    public MemoryPack(String id, Map<String, byte[]> files) {
        super(new PackLocationInfo(id, Component.literal(id), PackSource.BUILT_IN, Optional.empty()));
        this.files = files;
    }

    @Nullable
    private IoSupplier<InputStream> open(String path) {
        byte[] b = files.get(path);
        return b == null ? null : () -> new ByteArrayInputStream(b);
    }

    @Nullable
    @Override
    public IoSupplier<InputStream> getRootResource(String... elements) {
        return open(String.join("/", elements));
    }

    @Nullable
    @Override
    public IoSupplier<InputStream> getResource(PackType type, ResourceLocation location) {
        return open(type.getDirectory() + "/" + location.getNamespace() + "/" + location.getPath());
    }

    @Override
    public void listResources(PackType type, String namespace, String path, ResourceOutput output) {
        String prefix = type.getDirectory() + "/" + namespace + "/";
        String dir = prefix + path + "/";
        files.forEach((p, b) -> {
            if (p.startsWith(dir)) {
                output.accept(Ids.of(namespace, p.substring(prefix.length())),
                        () -> new ByteArrayInputStream(b));
            }
        });
    }

    @Override
    public Set<String> getNamespaces(PackType type) {
        Set<String> out = new HashSet<>();
        String prefix = type.getDirectory() + "/";
        for (String p : files.keySet()) {
            if (p.startsWith(prefix)) {
                int slash = p.indexOf('/', prefix.length());
                if (slash > 0) {
                    out.add(p.substring(prefix.length(), slash));
                }
            }
        }
        return out;
    }

    @Override
    public void close() {}
}
