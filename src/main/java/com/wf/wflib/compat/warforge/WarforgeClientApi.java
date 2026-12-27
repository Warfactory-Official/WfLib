package com.wf.wflib.compat.warforge;

import com.flansmod.warforge.client.ClientFlagRegistry;
import net.minecraft.resources.ResourceLocation;

public final class WarforgeClientApi {
    private WarforgeClientApi() {
    }

    public static ResourceLocation flagTexture(String flag) {
        return ClientFlagRegistry.getFlagTexture(flag);
    }

    public static int[] flagSize(String flag) {
        return ClientFlagRegistry.getFlagDimensions(flag);
    }
}
