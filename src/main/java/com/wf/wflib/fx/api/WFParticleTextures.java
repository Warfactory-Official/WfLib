package com.wf.wflib.fx.api;

import net.minecraft.resources.ResourceLocation;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;

/** Textures the instanced particles sample directly. */
public final class WFParticleTextures {

    static final ResourceLocation PARTICLE_BASE =
            Ids.of(WFLib.MODID, "textures/particle/particle_base.png");

    static final ResourceLocation BLOOD_DROP =
            Ids.of(WFLib.MODID, "textures/particle/blood_drop.png");

    static final ResourceLocation BLOOD_SPLAT =
            Ids.of(WFLib.MODID, "textures/particle/blood_splat.png");

    static final ResourceLocation GLYPHID_BLOOD_DROP =
            Ids.of(WFLib.MODID, "textures/particle/glyphid_blood_drop.png");

    static final ResourceLocation GLYPHID_BLOOD_SPLAT =
            Ids.of(WFLib.MODID, "textures/particle/glyphid_blood_splat.png");

    public static final ResourceLocation MIST_SOFT =
            Ids.of(WFLib.MODID, "textures/particle/mist_soft.png");

    /** 2x2 atlas of billowed puffs; cell per particle in {@link #SMOKE_VERTEX}. */
    public static final ResourceLocation SMOKE =
            Ids.of(WFLib.MODID, "textures/particle/smoke.png");

    /** 2x2 atlas of 32x32 pixel-art flame frames, nearest-sampled; cell = frame, stepped by age in {@link #FLAME_VERTEX}. */
    public static final ResourceLocation FLAME =
            Ids.of(WFLib.MODID, "textures/particle/flame.png");

    public static final ResourceLocation FLAME_VERTEX =
            Ids.of(WFLib.MODID, "instance/flame.vert");

    public static final ResourceLocation FLAME_CULL =
            Ids.of(WFLib.MODID, "instance/cull/flame.glsl");

    static final ResourceLocation SMOKE_VERTEX =
            Ids.of(WFLib.MODID, "instance/smoke.vert");

    public static final ResourceLocation DEBRIS_VERTEX =
            Ids.of(WFLib.MODID, "instance/debris.vert");

    static final ResourceLocation ASH_VERTEX =
            Ids.of(WFLib.MODID, "instance/ash.vert");

    static final ResourceLocation EXHAUST_VERTEX =
            Ids.of(WFLib.MODID, "instance/exhaust.vert");

    static final ResourceLocation EXHAUST_CULL =
            Ids.of(WFLib.MODID, "instance/cull/exhaust.glsl");

    static final ResourceLocation WAKE_VERTEX =
            Ids.of(WFLib.MODID, "instance/wake.vert");

    /** The foam sprite: a raft of bubbles rather than a soft blob, which is what reads as foam. */
    public static final ResourceLocation FOAM =
            Ids.of(WFLib.MODID, "textures/particle/foam.png");

    static final ResourceLocation FOAM_VERTEX =
            Ids.of(WFLib.MODID, "instance/foam.vert");

    static final ResourceLocation FOAM_CULL =
            Ids.of(WFLib.MODID, "instance/cull/foam.glsl");

    /** Borrowed from GemRender's own namespace, not copied: bounding-sphere math is the library's business. */
    public static final ResourceLocation MESH_CULL =
            Ids.of("gemrender", "instance/cull/particle_mesh.glsl");

    public static final ResourceLocation BILLBOARD_CULL =
            Ids.of("gemrender", "instance/cull/particle.glsl");

    private WFParticleTextures() {
    }
}
