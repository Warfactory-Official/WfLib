package com.wf.wflib.build.plan.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.wf.wflib.build.api.Blueprint;
import com.wf.wflib.build.api.BlueprintFormat.BlueprintException;
import com.wf.wflib.build.plan.BlueprintActionPacket;
import com.wf.wflib.build.plan.BlueprintActionPacket.Op;
import com.wf.wflib.build.plan.BlueprintCodePacket;
import com.wf.wflib.build.plan.BlueprintLimits;
import com.wf.wflib.build.plan.PlayerBlueprints;
import com.wf.wflib.core.api.WFNetwork;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.Rotation;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/** The one building previewed: fetched by hash, meshed off the render thread. */
final class BlueprintGhost {

    private static final long RETRY_MS = 3000;

    private static String hash = "";
    private static long asked;
    @Nullable
    private static CompletableFuture<Blueprint> building;
    @Nullable
    private static CompletableFuture<Built> pending;
    private static String pendingHash = "";
    private static Rotation pendingTurn = Rotation.NONE;
    @Nullable
    private static VertexBuffer buffer;
    private static String shownHash = "";
    private static Rotation shownTurn = Rotation.NONE;

    private record Built(@Nullable MeshData mesh, ByteBufferBuilder memory) {
    }

    private BlueprintGhost() {
    }

    static void receive(BlueprintCodePacket packet) {
        if (packet.hash().equals(hash) && building == null) {
            building = CompletableFuture.supplyAsync(() -> {
                try {
                    return PlayerBlueprints.decode(packet.code(), BlueprintLimits.CEILING);
                } catch (BlueprintException e) {
                    throw new CompletionException(e);
                }
            }, Util.backgroundExecutor());
        }
    }

    /** Also frees what an unfinished build made. */
    static void clear() {
        hash = "";
        building = null;
        drop();
        if (pending != null) {
            pending.thenAccept(built -> built.memory.close());
            pending = null;
        }
    }

    private static void drop() {
        if (buffer != null) {
            buffer.close();
            buffer = null;
        }
        shownHash = "";
    }

    /** False: not ready. */
    static boolean draw(InteractionHand hand, String wanted, Rotation turn, BlockPos at, Matrix4f view, Matrix4f projection) {
        if (!wanted.equals(hash)) {
            clear();
            hash = wanted;
            asked = 0;
        }
        if (building == null) {
            if (Util.getMillis() - asked > RETRY_MS) {
                asked = Util.getMillis();
                WFNetwork.sendToServer(new BlueprintActionPacket(hand, Op.FETCH, 0, "", new byte[0]));
            }
            return false;
        }
        finish();
        if (!shownHash.equals(hash) || shownTurn != turn) {
            if (pending == null && building.isDone() && !building.isCompletedExceptionally()) {
                build(building.join(), turn, at);
            }
            return false;
        }
        if (buffer != null) {
            draw(buffer, view, projection);
        }
        return true;
    }

    private static void build(Blueprint plain, Rotation turn, BlockPos at) {
        int[] tints = GhostMesh.tints(plain, at);
        pendingHash = hash;
        pendingTurn = turn;
        pending = CompletableFuture.supplyAsync(() -> {
            ByteBufferBuilder memory = new ByteBufferBuilder(1 << 20);
            try {
                return new Built(GhostMesh.build(plain.turned(turn), tints, memory), memory);
            } catch (RuntimeException | Error e) {
                memory.close();
                throw e;
            }
        }, Util.backgroundExecutor());
    }

    private static void finish() {
        if (pending == null || !pending.isDone()) {
            return;
        }
        Built built = pending.join();
        pending = null;
        drop();
        if (built.mesh != null) {
            buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
            buffer.bind();
            buffer.upload(built.mesh);
            VertexBuffer.unbind();
        }
        built.memory.close();
        shownHash = pendingHash;
        shownTurn = pendingTurn;
    }

    /** Depth first, then colour: only the nearest face shows, unsorted. Pushed back => built blocks cover it. */
    private static void draw(VertexBuffer mesh, Matrix4f view, Matrix4f projection) {
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, InventoryMenu.BLOCK_ATLAS);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.enablePolygonOffset();
        RenderSystem.polygonOffset(1, 4);
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        mesh.bind();
        RenderSystem.colorMask(false, false, false, false);
        RenderSystem.depthMask(true);
        mesh.drawWithShader(view, projection, RenderSystem.getShader());
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.depthMask(false);
        RenderSystem.setShaderColor(0.55F, 0.8F, 1.25F, 0.78F);
        mesh.drawWithShader(view, projection, RenderSystem.getShader());
        VertexBuffer.unbind();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.depthMask(true);
        RenderSystem.polygonOffset(0, 0);
        RenderSystem.disablePolygonOffset();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }
}
