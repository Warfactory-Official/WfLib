package com.wf.wflib.platform.gfx;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import com.wf.wflib.platform.threading.AnyThread;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.jetbrains.annotations.Nullable;

/** Translucent lightmapped quads in the particle vertex format, drawn by an own shader. */
@AnyThread
public final class ParticleShader {
    private final ResourceLocation id;
    private final RenderType type;
    @Nullable
    private volatile ShaderInstance shader;

    public ParticleShader(ResourceLocation id) {
        this.id = id;
        type = Shards.create(this);
    }

    public void register(IEventBus modBus) {
        modBus.addListener(RegisterShadersEvent.class, e -> {
            try {
                e.registerShader(new ShaderInstance(e.getResourceProvider(), id, DefaultVertexFormat.PARTICLE),
                        s -> shader = s);
            } catch (Exception x) {
                shader = null;
                LogUtils.getLogger().warn("shader {} unavailable", id, x);
            }
        });
    }

    /** False after a failed compile. */
    public boolean ready() {
        return shader != null;
    }

    public RenderType type() {
        return type;
    }

    private abstract static class Shards extends RenderType {
        private Shards() {
            super("", DefaultVertexFormat.PARTICLE, VertexFormat.Mode.QUADS, 0, false, false, () -> {
            }, () -> {
            });
        }

        static RenderType create(ParticleShader owner) {
            return RenderType.create(owner.id.toString(), DefaultVertexFormat.PARTICLE, VertexFormat.Mode.QUADS, 1536,
                    false, true, CompositeState.builder()
                            .setShaderState(new ShaderStateShard(() -> owner.shader))
                            .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                            .setLightmapState(LIGHTMAP)
                            .setWriteMaskState(COLOR_WRITE)
                            .setCullState(NO_CULL)
                            .createCompositeState(false));
        }
    }
}
