package com.wf.wflib.mist.spray.client;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.gfx.ParticleShader;
import com.wf.wflib.platform.ids.Ids;

/**
 * Foam / droplet / grain shaded per fragment ({@link com.wf.wflib.mist.api.spray.SprayLook.Material}). Not ready =>
 * the sprite path of {@link SprayRenderer}.
 */
public final class SprayShader {
    public static final ParticleShader MATERIAL = new ParticleShader(Ids.of(WFLib.MODID, "spray_material"));

    private SprayShader() {
    }
}
