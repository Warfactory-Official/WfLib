package com.wf.wflib.build.plan.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.wf.wflib.build.BuildSystem;
import com.wf.wflib.build.api.Blueprint;
import com.wf.wflib.build.plan.BlueprintArea;
import com.wf.wflib.build.plan.BlueprintCode;
import com.wf.wflib.build.plan.BlueprintCodePacket;
import com.wf.wflib.build.plan.BlueprintRef;
import com.wf.wflib.build.plan.BlueprintSpot;
import com.wf.wflib.build.plan.BlueprintViewPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

public final class BlueprintClient {

    private BlueprintClient() {
    }

    public static void view(BlueprintViewPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (packet.code().length > 0) {
            mc.keyboardHandler.setClipboard(BlueprintCode.toText(packet.code()));
        }
        if (mc.screen instanceof BlueprintScreen open && open.hand() == packet.hand()) {
            open.show(packet);
        } else if (mc.screen == null) {
            mc.setScreen(new BlueprintScreen(packet));
        }
    }

    public static void receive(BlueprintCodePacket packet) {
        BlueprintGhost.receive(packet);
    }

    public static void onRenderStage(RenderLevelStageEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || mc.player == null) {
            return;
        }
        boolean ghost = false;
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = mc.player.getItemInHand(hand);
            BlueprintRef ref = stack.get(BuildSystem.BLUEPRINT);
            if (ref != null && !ghost) {
                ghost = true;
                building(mc, event, hand, ref, stack.get(BuildSystem.SPOT));
            }
            BlueprintArea area = stack.get(BuildSystem.AREA);
            if (area != null && area.level().equals(mc.player.level().dimension())) {
                BlockPos to = !area.closed() && looked(mc) instanceof BlockHitResult hit ? hit.getBlockPos() : area.to();
                outline(event, AABB.encapsulatingFullBlocks(area.from(), to),
                        BlueprintArea.fits(new BlueprintArea(area.level(), area.from(), to, true).box()));
            }
        }
        if (!ghost) {
            BlueprintGhost.clear();
        }
    }

    @Nullable
    private static BlockHitResult looked(Minecraft mc) {
        return mc.hitResult instanceof BlockHitResult hit && hit.getType() != HitResult.Type.MISS ? hit : null;
    }

    private static void building(Minecraft mc, RenderLevelStageEvent event, InteractionHand hand, BlueprintRef ref, @Nullable BlueprintSpot spot) {
        BlockHitResult hit = looked(mc);
        if (spot == null && hit != null) {
            spot = BlueprintSpot.before(mc.player.level().dimension(), hit.getBlockPos().relative(hit.getDirection()),
                    mc.player.getDirection(), ref.size(), Rotation.NONE);
        }
        if (spot == null || !spot.level().equals(mc.player.level().dimension())) {
            return;
        }
        BlockPos at = spot.corner();
        AABB box = AABB.encapsulatingFullBlocks(at, at.offset(Blueprint.turned(ref.size(), spot.turn())).offset(-1, -1, -1));
        if (event.getFrustum().isVisible(box)) {
            Vec3 eye = event.getCamera().getPosition();
            Matrix4f view = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(event.getPoseStack().last().pose())
                    .translate((float) (at.getX() - eye.x), (float) (at.getY() - eye.y), (float) (at.getZ() - eye.z));
            BlueprintGhost.draw(hand, ref.hash(), spot.turn(), at, view, event.getProjectionMatrix());
            outline(event, box, true);
        }
    }

    private static void outline(RenderLevelStageEvent event, AABB box, boolean fits) {
        Vec3 eye = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(-eye.x, -eye.y, -eye.z);
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        LevelRenderer.renderLineBox(pose, buffers.getBuffer(RenderType.lines()), box.inflate(0.01), fits ? 0.45F : 1, fits ? 0.75F : 0.25F,
                fits ? 1 : 0.2F, 1);
        buffers.endBatch(RenderType.lines());
        pose.popPose();
    }
}
