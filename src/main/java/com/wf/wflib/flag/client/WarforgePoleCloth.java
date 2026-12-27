package com.wf.wflib.flag.client;

import com.wf.wflib.compat.api.client.WarforgeFlags;
import com.wf.wflib.core.api.WFSystems;
import com.wf.wflib.flag.api.client.FlagRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** WarForge's flags as this mod's cloth, in the box WarForge gives them. */
public final class WarforgePoleCloth {
    /** {@code FlagGeometry}. */
    private static final float ANCHOR_X = 0.0625f;
    private static final float MAX_WIDTH = 1.4f;
    private static final float MAX_HEIGHT = 0.95f;
    private static final Matrix4f POSE = new Matrix4f();
    private static final Vector3f AT = new Vector3f();

    private WarforgePoleCloth() {
    }

    /** @param pose WarForge's flag frame; false: WarForge draws */
    public static boolean draw(Matrix4f pose, long gameTime, float partialTick, int light, int overlay, String flag, float top) {
        if (!WFSystems.enabled("flag") || !FlagClientConfig.warforgeCloth()) {
            return false;
        }
        ResourceLocation texture = WarforgeFlags.texture(flag);
        if (texture == null) {
            return false;
        }
        int[] size = WarforgeFlags.size(flag);
        float aspect = size == null ? 1 : size[0] / (float) size[1];
        float width = Math.min(MAX_WIDTH, MAX_HEIGHT * aspect);
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        pose.getTranslation(AT);
        int seed = Mth.floor(camera.x + AT.x) * 31 + Mth.floor(camera.z + AT.z) * 17;
        return FlagRenderer.stillClothOnly(POSE.set(pose).translate(ANCHOR_X, top, 0), texture, width, width / aspect,
                gameTime, partialTick, seed, light, overlay);
    }
}
