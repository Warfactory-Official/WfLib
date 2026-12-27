package com.wf.wflib.compat.api.client;

import com.gregtechceu.gtceu.client.bloom.BloomShaderManager;
import com.mojang.blaze3d.pipeline.RenderTarget;
import org.jetbrains.annotations.Nullable;

/** GT glow during a feed pass: drawn flat into the feed. GT's buffer = window-sized, shared with the player's view. */
public final class GregtechGlow {

    @Nullable
    private static RenderTarget own;

    private GregtechGlow() {
    }

    public static void begin(RenderTarget feed) {
        own = BloomShaderManager.BLOOM_TARGET;
        if (own != null) {
            BloomShaderManager.BLOOM_TARGET = feed;
        }
    }

    public static void end() {
        BloomShaderManager.BLOOM_TARGET = own;
        own = null;
    }
}
