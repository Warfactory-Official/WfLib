package com.wf.wflib.platform.gfx;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wf.ahf.client.body.BodyRenderer;
import com.wf.wflib.platform.threading.MainThreadOnly;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import org.joml.Matrix4f;

public final class PlayerJoints {
    private PlayerJoints() {
    }

    /** Skin matrices by {@code BodyMesh.Joint} ordinal, model space. False: nothing posed. */
    public static boolean skin(EntityModel<?> player, Matrix4f[] out) {
        return BodyRenderer.skin((PlayerModel<?>) player, out);
    }

    @MainThreadOnly
    public static boolean slimArms(HumanoidModel<?> player) {
        return ((BodyRenderer.SlimArms) player).ahf$slim();
    }

    /** {@code pose} by the upper body's bend: frame of the arm parts. */
    @MainThreadOnly
    public static void bendChest(HumanoidModel<?> player, PoseStack pose) {
        BodyRenderer.handPre((PlayerModel<?>) player, slimArms(player), pose);
    }
}
