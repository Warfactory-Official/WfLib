package com.wf.wflib.fx.api;

import net.minecraft.resources.ResourceLocation;

/** Blood colour, baked into its textures. */
public enum Blood {
    RED(WFParticleTextures.BLOOD_DROP, WFParticleTextures.BLOOD_SPLAT),
    GLYPHID(WFParticleTextures.GLYPHID_BLOOD_DROP, WFParticleTextures.GLYPHID_BLOOD_SPLAT);

    final ResourceLocation drop, splat;

    Blood(ResourceLocation drop, ResourceLocation splat) {
        this.drop = drop;
        this.splat = splat;
    }
}
