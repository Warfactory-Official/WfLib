package com.wf.wflib.mixin.world.client.journeymap;

import com.wf.wflib.world.reveal.client.journeymap.JourneyMapReveal;

import journeymap.client.render.map.RegionTile;

import net.minecraft.client.renderer.texture.AbstractTexture;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(value = RegionTile.class, remap = false)
public abstract class MixinRegionTileReveal implements JourneyMapReveal.Tile {

    @Shadow
    private volatile AbstractTexture texture;
    @Shadow
    private volatile boolean textureReady;

    @Shadow
    private boolean isTextureRenderable(AbstractTexture texture) {
        throw new AssertionError();
    }

    @Override
    public boolean wflib$shown() {
        return textureReady && isTextureRenderable(texture);
    }
}
