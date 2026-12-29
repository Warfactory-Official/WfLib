package com.wf.wflib.platform.ids;

import net.minecraft.resources.ResourceKey;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.wf.wflib.platform.threading.AnyThread;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

@AnyThread
public final class Ids {
    private Ids() {
    }

    public static ResourceLocation of(String namespace, String path) {
        return ResourceLocation.fromNamespaceAndPath(namespace, path);
    }

    public static ResourceLocation parse(String id) {
        return ResourceLocation.parse(id);
    }

    @Nullable
    public static ResourceLocation tryParse(String id) {
        return ResourceLocation.tryParse(id);
    }

    @Nullable
    public static ResourceLocation tryBuild(String namespace, String path) {
        return ResourceLocation.tryBuild(namespace, path);
    }

    public static ResourceLocation withDefaultNamespace(String path) {
        return ResourceLocation.withDefaultNamespace(path);
    }

    public static ResourceLocation readNonEmpty(StringReader reader) throws CommandSyntaxException {
        return ResourceLocation.readNonEmpty(reader);
    }

    public static ResourceLocation of(ResourceKey<?> key) {
        return key.location();
    }
}
