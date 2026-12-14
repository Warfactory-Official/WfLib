package com.wf.wflib.mist.spray.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import com.wf.wflib.core.api.WFLib;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

/**
 * {@code wflib:spray_material}: foam / droplet / grain shaded per fragment ({@link com.wf.wflib.mist.api.spray.SprayLook.Material}).
 * Null after a failed compile => the sprite path of {@link SprayRenderer}.
 */
public final class SprayShader extends RenderType {
    private static final Logger LOG = LogUtils.getLogger();
    @Nullable
    private static ShaderInstance shader;
    private static final RenderType TYPE = RenderType.create("wflib_spray_material", DefaultVertexFormat.PARTICLE,
            VertexFormat.Mode.QUADS, 1536, false, true, RenderType.CompositeState.builder()
                    .setShaderState(new RenderStateShard.ShaderStateShard(SprayShader::get))
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setLightmapState(LIGHTMAP)
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .createCompositeState(false));

    private SprayShader() {
        super("", DefaultVertexFormat.PARTICLE, VertexFormat.Mode.QUADS, 0, false, false, () -> {
        }, () -> {
        });
    }

    public static void register(IEventBus modBus) {
        modBus.addListener(RegisterShadersEvent.class, e -> {
            try {
                e.registerShader(new ShaderInstance(e.getResourceProvider(),
                        ResourceLocation.fromNamespaceAndPath(WFLib.MODID, "spray_material"),
                        DefaultVertexFormat.PARTICLE), s -> shader = s);
            } catch (Exception x) {
                shader = null;
                LOG.warn("spray_material shader unavailable; foam / water / sand use their sprites", x);
            }
        });
    }

    @Nullable
    public static ShaderInstance get() {
        return shader;
    }

    public static boolean ready() {
        return shader != null;
    }

    public static RenderType type() {
        return TYPE;
    }
}
