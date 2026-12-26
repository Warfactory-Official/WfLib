package com.wf.wflib.platform.gfx;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import com.wf.wflib.platform.threading.AnyThread;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/** Own core shader for unculled quads. */
@AnyThread
public final class QuadShader {
    private final ResourceLocation id;
    private final VertexFormat format;
    @Nullable
    private volatile ShaderInstance shader;

    private QuadShader(ResourceLocation id, VertexFormat format) {
        this.id = id;
        this.format = format;
    }

    /** Particle vertex format: position, uv, colour, light. */
    public static QuadShader particle(ResourceLocation id) {
        return new QuadShader(id, DefaultVertexFormat.PARTICLE);
    }

    /** Position, uv, colour. */
    public static QuadShader plain(ResourceLocation id) {
        return new QuadShader(id, DefaultVertexFormat.POSITION_TEX_COLOR);
    }

    /** Position, uv; tint = shader colour. */
    public static QuadShader image(ResourceLocation id) {
        return new QuadShader(id, DefaultVertexFormat.POSITION_TEX);
    }

    public void register(IEventBus modBus) {
        modBus.addListener(RegisterShadersEvent.class, e -> {
            try {
                e.registerShader(new ShaderInstance(e.getResourceProvider(), id, format), s -> shader = s);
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

    /** For the next immediate draws; {@link #end} after. */
    public void use(float r, float g, float b, float a) {
        RenderSystem.setShader(() -> shader);
        RenderSystem.setShaderColor(r, g, b, a);
    }

    /** {@link #use} with premultiplied blend. */
    public void usePremultiplied(float r, float g, float b, float a) {
        use(r, g, b, a);
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
    }

    public static void end() {
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.defaultBlendFunc();
    }

    /** Alpha blend, lightmap, no depth write. */
    public Pass translucent() {
        return new Pass(Shards.translucent(this));
    }

    /** Premultiplied alpha, unlit. */
    public Pass premultiplied(String name, boolean depthWrite) {
        return new Pass(Shards.premultiplied(this, id + "/" + name, depthWrite));
    }

    /** One vertex of {@link #plain}. */
    public static void vertex(VertexConsumer out, Matrix4f pose, float x, float y, float z, float u, float v,
                              float r, float g, float b, float a) {
        out.addVertex(pose, x, y, z).setUv(u, v).setColor(r, g, b, a);
    }

    @AnyThread
    public static final class Pass {
        private final RenderType type;

        private Pass(RenderType type) {
            this.type = type;
        }

        public VertexConsumer begin(MultiBufferSource buffers) {
            return buffers.getBuffer(type);
        }

        public void end(MultiBufferSource.BufferSource buffers) {
            buffers.endBatch(type);
        }
    }

    private abstract static class Shards extends RenderType {
        private static final TransparencyStateShard PREMULTIPLIED = new TransparencyStateShard("wflib_premultiplied",
                () -> {
                    RenderSystem.enableBlend();
                    RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE,
                            GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
                }, () -> {
                    RenderSystem.disableBlend();
                    RenderSystem.defaultBlendFunc();
                });

        private Shards() {
            super("", DefaultVertexFormat.PARTICLE, VertexFormat.Mode.QUADS, 0, false, false, () -> {
            }, () -> {
            });
        }

        static RenderType translucent(QuadShader owner) {
            return RenderType.create(owner.id.toString(), owner.format, VertexFormat.Mode.QUADS, 1536, false, true,
                    CompositeState.builder()
                            .setShaderState(new ShaderStateShard(() -> owner.shader))
                            .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                            .setLightmapState(LIGHTMAP)
                            .setWriteMaskState(COLOR_WRITE)
                            .setCullState(NO_CULL)
                            .createCompositeState(false));
        }

        static RenderType premultiplied(QuadShader owner, String name, boolean depthWrite) {
            return RenderType.create(name, owner.format, VertexFormat.Mode.QUADS, 1536, false, false,
                    CompositeState.builder()
                            .setShaderState(new ShaderStateShard(() -> owner.shader))
                            .setTransparencyState(PREMULTIPLIED)
                            .setWriteMaskState(depthWrite ? COLOR_DEPTH_WRITE : COLOR_WRITE)
                            .setCullState(NO_CULL)
                            .createCompositeState(false));
        }
    }
}
