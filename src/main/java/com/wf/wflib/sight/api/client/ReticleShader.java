package com.wf.wflib.sight.api.client;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.gfx.QuadShader;
import com.wf.wflib.platform.ids.Ids;
import net.neoforged.bus.api.IEventBus;

/**
 * Reticle image over any background, hairlines solid. Etched: edge of opposite brightness around marks. Projected
 * (red dot, holographic): halo, background faintly through.
 * {@code POSITION_TEX}. Render thread.
 */
public final class ReticleShader {
    private static final QuadShader SHADER = QuadShader.image(Ids.of(WFLib.MODID, "reticle"));

    private static final QuadShader GLOW = QuadShader.image(Ids.of(WFLib.MODID, "reticle_glow"));

    private ReticleShader() {
    }

    public static void register(IEventBus modBus) {
        SHADER.register(modBus);
        GLOW.register(modBus);
    }

    /** Etched. */
    public static void use() {
        SHADER.use(1, 1, 1, 1);
    }

    /** Projected; {@link #end} after the draw. */
    public static void glow(int rgb, float alpha) {
        GLOW.usePremultiplied((rgb >> 16 & 0xFF) / 255F, (rgb >> 8 & 0xFF) / 255F, (rgb & 0xFF) / 255F, alpha);
    }

    public static void end() {
        QuadShader.end();
    }
}
