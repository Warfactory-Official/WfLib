package com.wf.wflib.platform.stage;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Matrix4f;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

/** Block models and fluids of a {@link StageLevel} in one buffer per render type. */
final class StageMesh implements AutoCloseable {
    private static final int INITIAL_BYTES = 1 << 16;

    private final Map<RenderType, ByteBufferBuilder> bytes = new LinkedHashMap<>();
    private final Map<RenderType, VertexBuffer> buffers = new LinkedHashMap<>();
    private final RandomSource random = RandomSource.create();
    private int version = -1;

    void update(StageLevel level) {
        if (version == level.version()) {
            return;
        }
        version = level.version();
        Map<RenderType, BufferBuilder> building = new LinkedHashMap<>();
        Function<RenderType, VertexConsumer> into = type -> building.computeIfAbsent(type, t -> new BufferBuilder(
                bytes.computeIfAbsent(t, k -> new ByteBufferBuilder(INITIAL_BYTES)), t.mode(), t.format()));
        PoseStack pose = new PoseStack();
        level.mask(true);
        try {
            for (Long2ObjectMap.Entry<BlockState> e : level.blocks()) {
                if (!level.hidden(e.getLongKey())) {
                    block(level, BlockPos.of(e.getLongKey()), e.getValue(), pose, into, true);
                }
            }
        } finally {
            level.mask(false);
        }
        buffers.values().forEach(VertexBuffer::close);
        buffers.clear();
        for (Map.Entry<RenderType, BufferBuilder> e : building.entrySet()) {
            MeshData mesh = e.getValue().build();
            if (mesh != null) {
                VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
                buffer.bind();
                buffer.upload(mesh);
                buffers.put(e.getKey(), buffer);
            }
        }
        VertexBuffer.unbind();
    }

    /** @param cull drop faces against neighbours */
    void block(StageLevel level, BlockPos pos, BlockState state, PoseStack pose, Function<RenderType, VertexConsumer> into,
               boolean cull) {
        BlockRenderDispatcher blocks = Minecraft.getInstance().getBlockRenderer();
        if (!state.getFluidState().isEmpty()) {
            RenderType type = ItemBlockRenderTypes.getRenderLayer(state.getFluidState());
            blocks.renderLiquid(pos, level, new Shifted(into.apply(type), pos.getX() & ~15, pos.getY() & ~15, pos.getZ() & ~15),
                    state, state.getFluidState());
        }
        if (state.getRenderShape() != RenderShape.MODEL) {
            return;
        }
        BakedModel model = blocks.getBlockModel(state);
        BlockEntity be = level.getBlockEntity(pos);
        ModelData data = model.getModelData(level, pos, state, be == null ? ModelData.EMPTY : be.getModelData());
        pose.pushPose();
        pose.translate(pos.getX(), pos.getY(), pos.getZ());
        try {
            random.setSeed(state.getSeed(pos));
            for (RenderType type : model.getRenderTypes(state, random, data)) {
                blocks.renderBatched(state, pos, level, pose, into.apply(type), cull, random, data, type);
            }
        } catch (RuntimeException e) {
            level.report(state.toString(), e);
        }
        pose.popPose();
    }

    void draw(boolean translucent, Matrix4f view, Matrix4f projection, Runnable bind) {
        for (Map.Entry<RenderType, VertexBuffer> e : buffers.entrySet()) {
            RenderType type = e.getKey();
            if ((type == RenderType.translucent() || type == RenderType.tripwire()) != translucent) {
                continue;
            }
            type.setupRenderState();
            bind.run();
            e.getValue().bind();
            e.getValue().drawWithShader(view, projection, RenderSystem.getShader());
            type.clearRenderState();
        }
        VertexBuffer.unbind();
    }

    @Override
    public void close() {
        buffers.values().forEach(VertexBuffer::close);
        buffers.clear();
        bytes.values().forEach(ByteBufferBuilder::close);
        bytes.clear();
        version = -1;
    }

    /** {@code renderLiquid} writes section-local positions. */
    private record Shifted(VertexConsumer to, int dx, int dy, int dz) implements VertexConsumer {
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            to.addVertex(x + dx, y + dy, z + dz);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            to.setColor(r, g, b, a);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            to.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            to.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            to.setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            to.setNormal(x, y, z);
            return this;
        }
    }
}
