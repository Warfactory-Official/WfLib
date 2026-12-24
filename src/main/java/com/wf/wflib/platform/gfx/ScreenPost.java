package com.wf.wflib.platform.gfx;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;

/** A post chain over the main target, built at the first {@link #apply}. Render thread. */
public final class ScreenPost {
    private final ResourceLocation id;
    private @Nullable PostChain chain;
    private int width, height;

    public ScreenPost(ResourceLocation id) {
        this.id = id;
    }

    public ScreenPost set(String uniform, float value) {
        chain().setUniform(uniform, value);
        return this;
    }

    public void apply() {
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        PostChain c = chain();
        if (main.width != width || main.height != height) {
            width = main.width;
            height = main.height;
            c.resize(width, height);
        }
        c.process(0);
        main.bindWrite(true);
    }

    public void close() {
        if (chain != null) {
            chain.close();
            chain = null;
            width = height = 0;
        }
    }

    private PostChain chain() {
        if (chain == null) {
            Minecraft mc = Minecraft.getInstance();
            try {
                chain = new PostChain(mc.getTextureManager(), mc.getResourceManager(), mc.getMainRenderTarget(), id);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return chain;
    }
}
