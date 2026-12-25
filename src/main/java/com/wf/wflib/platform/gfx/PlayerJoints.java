package com.wf.wflib.platform.gfx;

import com.wf.ahf.client.body.BodyRenderer;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.PlayerModel;
import org.joml.Matrix4f;

public final class PlayerJoints {
    private PlayerJoints() {
    }

    /** Skin matrices by {@code BodyMesh.Joint} ordinal, model space. False: nothing posed. */
    public static boolean skin(EntityModel<?> player, Matrix4f[] out) {
        return BodyRenderer.skin((PlayerModel<?>) player, out);
    }
}
