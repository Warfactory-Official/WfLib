package com.wf.wflib.carry.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wf.ahf.client.body.AhfBody;
import com.wf.ahf.rig.ArmSolver;
import com.wf.wflib.carry.api.Carry;
import com.wf.wflib.carry.api.Shoulder;
import com.wf.wflib.carry.api.client.CarryLook;
import com.wf.wflib.platform.gfx.ItemDraw;
import com.wf.wflib.platform.gfx.PlayerJoints;
import com.wf.wflib.view.api.ArmViewPose;
import com.wf.wflib.view.api.PlayerArms;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Map;
import java.util.WeakHashMap;

/** Carried item in both hands: {@link CarryHold} -> drawn body arms (level) or {@link PlayerArms} (first person). Render thread. */
public final class CarriedLoad {
    private static final float FALLBACK_SCALE = 1.1F;
    private static final Vector3f FALLBACK_GRIP = new Vector3f(0, -0.2F, 0.27F);
    private static final Vector3f DOWN = new Vector3f(0, 1, 0);

    /** Level time of the pickup, s. */
    private static final Map<Player, Float> LIFTED = new WeakHashMap<>();
    private static final CarryHold HOLD = new CarryHold();
    private static final ArmSolver SOLVER = new ArmSolver();
    private static final PoseStack CHEST = new PoseStack();
    private static final Matrix4f UPPER = new Matrix4f(), LOWER = new Matrix4f(), UPPER_PART = new Matrix4f(), LOWER_PART = new Matrix4f();
    private static final Matrix3f NORMAL = new Matrix3f();
    private static final Vector3f PIVOTS = new Vector3f(), SHOULDER = new Vector3f(), ELBOW = new Vector3f(), POLE = new Vector3f();

    private static LivingEntity posed;
    private static CarryLook.Load load;

    private CarriedLoad() {
    }

    static boolean held(Player player) {
        return !Carry.carried(player).isEmpty() && Carry.carrying(player) && !Shoulder.shouldering(player);
    }

    static boolean drawing(Entity entity) {
        return posed == entity;
    }

    /** Body posed, not drawn yet: arms onto the load. */
    public static void begin(AbstractClientPlayer player, HumanoidModel<?> model, float partialTick) {
        if (!held(player)) {
            LIFTED.remove(player);
            return;
        }
        posed = player;
        load = look(Carry.carried(player));
        PIVOTS.set(model.rightArm.x + model.leftArm.x, model.rightArm.y + model.leftArm.y, model.rightArm.z + model.leftArm.z)
                .div(32);
        HOLD.body(load, PIVOTS, lift(player, partialTick), player.walkAnimation.position(partialTick),
                player.walkAnimation.speed(partialTick), turn(player.yBodyRot, player.yBodyRotO));
        boolean slim = PlayerJoints.slimArms(model);
        CHEST.setIdentity();
        PlayerJoints.bendChest(model, CHEST);
        Matrix4f chest = CHEST.last().pose();
        for (int side = 0; side < 2; side++) {
            ModelPart arm = side == 0 ? model.rightArm : model.leftArm;
            ArmSolver.Landmarks marks = ArmSolver.Landmarks.vanilla(side == 1, slim);
            SOLVER.solve(arm.x, arm.y, arm.z, marks, HOLD.fist[side], ArmSolver.hangPole(DOWN, side == 1, UPPER.identity(), POLE),
                    UPPER, LOWER);
            ArmSolver.partFrames(marks, UPPER.mulLocal(chest), LOWER.mulLocal(chest), UPPER_PART, LOWER_PART);
            AhfBody.overrideArm(side == 0 ? HumanoidArm.RIGHT : HumanoidArm.LEFT, UPPER_PART, LOWER_PART);
        }
        HOLD.load.mulLocal(chest);
    }

    static void end() {
        posed = null;
        load = null;
        AhfBody.clear();
    }

    static void draw(PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        place(pose);
        load.body().draw(pose, buffers, light, false);
        pose.popPose();
    }

    static void view(AbstractClientPlayer player, PoseStack pose, MultiBufferSource buffers, int light, float partialTick) {
        PlayerArms arms = PlayerArms.get();
        if (arms == null) {
            return;
        }
        CarryLook.Load held = look(Carry.carried(player));
        HOLD.view(held, lift(player, partialTick), player.walkAnimation.position(partialTick),
                player.walkAnimation.speed(partialTick), turn(player.getYRot(), player.yRotO));
        pose.pushPose();
        place(pose);
        held.body().draw(pose, buffers, light, true);
        pose.popPose();
        for (int side = 0; side < 2; side++) {
            ArmViewPose.shoulder(side == 1, SHOULDER);
            ArmViewPose.solve(HOLD.fist[side], null, SHOULDER, side == 0 ? ArmViewPose.RIGHT_POLE : ArmViewPose.LEFT_POLE,
                    arms.lengths, UPPER, LOWER, ELBOW);
            arms.pose(side, UPPER, LOWER);
        }
        arms.submit(pose.last().pose(), light, 0xFFFFFFFF, player);
    }

    /** Rigid => normals by the same matrix. */
    private static void place(PoseStack pose) {
        pose.last().pose().mul(HOLD.load);
        pose.last().normal().mul(HOLD.load.normal(NORMAL));
    }

    private static float lift(Player player, float partialTick) {
        float now = player.tickCount + partialTick;
        return CarryHold.lift((now - LIFTED.computeIfAbsent(player, p -> now)) / 20);
    }

    /** rad/s, counterclockwise from above. */
    private static float turn(float yaw, float last) {
        return -Mth.wrapDegrees(yaw - last) * 20 * Mth.DEG_TO_RAD;
    }

    private static CarryLook.Load look(ItemStack stack) {
        for (CarryLook look : CarryLook.LOOKS.values()) {
            CarryLook.Load found = look.load(stack);
            if (found != null) {
                return found;
            }
        }
        return new CarryLook.Load(FALLBACK_GRIP, new Vector3f(FALLBACK_GRIP).mul(1, 1, -1), (pose, buffers, light, hand) -> {
            pose.scale(FALLBACK_SCALE, FALLBACK_SCALE, FALLBACK_SCALE);
            ItemDraw.fixed(stack, pose, buffers, light);
        });
    }
}
