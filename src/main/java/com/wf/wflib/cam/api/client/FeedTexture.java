package com.wf.wflib.cam.api.client;

import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.server.packs.resources.ResourceManager;

/** Presents a framebuffer's colour attachment as a named texture. */
public final class FeedTexture extends AbstractTexture {

    /** 0 until {@link #adopt}: vanilla would generate a name no bind ever gave a target. */
    @Override
    public int getId() {
        return this.id == -1 ? 0 : this.id;
    }

    /** Take over a framebuffer's colour attachment. */
    public void adopt(int glId) {
        this.id = glId;
    }

    @Override
    public void load(ResourceManager manager) {
    }

    @Override
    public void close() {
    }

    @Override
    public void releaseId() {
        this.id = -1;
    }
}
