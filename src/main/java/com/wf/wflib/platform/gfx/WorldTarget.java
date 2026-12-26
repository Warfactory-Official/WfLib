package com.wf.wflib.platform.gfx;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import net.minecraft.client.Minecraft;

/** Framebuffers the world is drawn into. */
public final class WorldTarget {

    private WorldTarget() {
    }

    /**
     * Black, in the main target's depth format: mods copy the depth of "the main target" into buffers of that format
     * mid-pass, and a mismatch is a GL error.
     */
    public static TextureTarget create(int width, int height) {
        TextureTarget target = new TextureTarget(width, height, true, Minecraft.ON_OSX);
        match(target);
        target.setClearColor(0.0f, 0.0f, 0.0f, 1.0f);
        return target;
    }

    /** Reallocates {@code target} when its depth format is not the main target's: its texture ids change. */
    public static void match(RenderTarget target) {
        if (Minecraft.getInstance().getMainRenderTarget().isStencilEnabled() && !target.isStencilEnabled()) {
            target.enableStencil();
        }
    }
}
