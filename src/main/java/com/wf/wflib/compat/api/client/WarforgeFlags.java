package com.wf.wflib.compat.api.client;

import com.wf.wflib.compat.api.WarforgeCompat;
import com.wf.wflib.compat.warforge.WarforgeClientApi;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/** WarForge's loaded flag pictures, by its flag id; null without WarForge or that flag. */
public final class WarforgeFlags {
    private WarforgeFlags() {
    }

    @Nullable
    public static ResourceLocation texture(String flag) {
        return WarforgeCompat.isActive() ? WarforgeClientApi.flagTexture(flag) : null;
    }

    /** Width, height. */
    @Nullable
    public static int[] size(String flag) {
        return WarforgeCompat.isActive() ? WarforgeClientApi.flagSize(flag) : null;
    }
}
