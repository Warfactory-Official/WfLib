package com.wf.wflib.flag.api.client;

import com.wf.gemrender.asset.GemRenderModels;
import com.wf.gemrender.direct.DirectPass;
import com.wf.gemrender.direct.DirectRenderer;
import com.wf.gemrender.direct.DrawLook;
import com.wf.gemrender.direct.StaticMesh;
import com.wf.gemrender.direct.TextureSlots;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.gltf.NodeTable;
import com.wf.gemrender.texture.VariantUv;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.flag.api.BannerMotion;
import com.wf.wflib.flag.api.ClothMotion;
import com.wf.wflib.flag.api.FlagChoice;
import com.wf.wflib.flag.api.FlagImage;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Render thread only: scratch is shared. Poses are camera-relative. */
public final class FlagRenderer {
    private static final ResourceLocation MODEL = Ids.of(WFLib.MODID, "models/flag/flag.glb");
    /** flag.glb: node 0 pole, 1 cloth mesh, 2.. columns. */
    private static final int FIRST_COLUMN = 2;
    /** Crossbar: overhang per side, thickness (pole = 1), both in cloth heights. */
    private static final float BAR_OVERHANG = 0.05f;
    private static final float BAR_THICKNESS = 0.6f;
    private static final float ROOT_HALF = (float) Math.sqrt(0.5);
    private static final GemRenderGltfModel QUAD = quad();
    private static final Matrix4f POSE = new Matrix4f();
    private static final Vector3f AT = new Vector3f();
    private static final float[] STATE = new float[(FIRST_COLUMN + ClothMotion.COLUMNS) * NodeTable.TRS_STRIDE];

    static {
        for (int i = 0; i < FIRST_COLUMN; i++) {
            STATE[i * NodeTable.TRS_STRIDE + NodeTable.ROTATION + 3] = 1;
            for (int k = 0; k < 3; k++) {
                STATE[i * NodeTable.TRS_STRIDE + NodeTable.SCALE + k] = 1;
            }
        }
    }

    private FlagRenderer() {
    }

    private static GemRenderGltfModel quad() {
        StaticMesh.Builder b = StaticMesh.builder("painted_flag").section("flag", StaticMesh.Alpha.CUTOUT, false);
        return b.quad(b.vertex(-0.5f, -0.5f, 0, 0, 1, 0, 0, 1, -1), b.vertex(0.5f, -0.5f, 0, 1, 1, 0, 0, 1, -1),
                b.vertex(0.5f, 0.5f, 0, 1, 0, 0, 0, 1, -1), b.vertex(-0.5f, 0.5f, 0, 0, 0, 0, 0, 1, -1)).build();
    }

    /** @param pose picture centre, +Z out of the surface, +Y picture up; the picture shrinks into the room */
    public static void painted(Matrix4f pose, FlagImage image, String factionFlag, float roomWidth, float roomHeight, int light) {
        float aspect = FlagImages.aspect(image, factionFlag);
        float width = Math.min(roomWidth, roomHeight * aspect);
        // Depth buffer steps grow with distance squared.
        POSE.set(pose).translate(0, 0, pose.getTranslation(AT).lengthSquared() * 2.5e-6f).scale(width, width / aspect, 1);
        DirectRenderer.submit(QUAD, null, 0, POSE, light, OverlayTexture.NO_OVERLAY, -1, DirectPass.LEVEL,
                VariantUv.NONE, TextureSlots.all(FlagImages.texture(image, factionFlag)), DrawLook.BODY);
    }

    /** @param pose foot of the pole, +Y up it */
    public static void cloth(Matrix4f pose, FlagChoice choice, String factionFlag, ClothMotion cloth, int light,
                             float partialTick, DirectPass pass) {
        float height = choice.size().height;
        pole(height, ClothMotion.POLE * height);
        cloth.write(partialTick, height * FlagImages.aspect(choice.image(), factionFlag), height, STATE, FIRST_COLUMN, NodeTable.TRS_STRIDE);
        submit(pose, FlagImages.texture(choice.image(), factionFlag), light, OverlayTexture.NO_OVERLAY, pass);
    }

    /** {@link #cloth} on a pole that never moves. */
    public static void stillCloth(Matrix4f pose, FlagChoice choice, String factionFlag, long gameTime, float partialTick,
                                  int seed, float heading, int light) {
        float height = choice.size().height;
        pole(height, ClothMotion.POLE * height);
        ClothMotion.writeStill(gameTime, partialTick, seed, heading, height * FlagImages.aspect(choice.image(), factionFlag),
                height, STATE, FIRST_COLUMN, NodeTable.TRS_STRIDE);
        submit(pose, FlagImages.texture(choice.image(), factionFlag), light, OverlayTexture.NO_OVERLAY, DirectPass.LEVEL);
    }

    /** Cloth alone; {@code pose}: its top corner at the pole, +X along it. False: model not loaded yet. */
    public static boolean stillClothOnly(Matrix4f pose, ResourceLocation texture, float width, float height, long gameTime,
                                         float partialTick, int seed, int light, int overlay) {
        if (GemRenderModels.get(MODEL) == null) {
            return false;
        }
        pole(0, 0);
        ClothMotion.writeStill(gameTime, partialTick, seed, 0, width, height, STATE, FIRST_COLUMN, NodeTable.TRS_STRIDE);
        submit(POSE.set(pose).translate(0, -ClothMotion.POLE * height, 0), texture, light, overlay, DirectPass.LEVEL);
        return true;
    }

    /** @param pose middle of the top edge, +Y up, +Z out of the picture */
    public static void banner(Matrix4f pose, FlagChoice choice, String factionFlag, BannerMotion banner, int light, float partialTick) {
        float height = choice.size().height;
        float aspect = FlagImages.aspect(choice.image(), factionFlag);
        pole(0, 0);
        banner.write(partialTick, height * aspect, height, choice.turned(aspect), STATE, FIRST_COLUMN, NodeTable.TRS_STRIDE);
        submit(pose, FlagImages.texture(choice.image(), factionFlag), light, OverlayTexture.NO_OVERLAY, DirectPass.LEVEL);
    }

    /** {@link #banner} on a crossbar that never moves. */
    public static void stillBanner(Matrix4f pose, FlagChoice choice, String factionFlag, long gameTime, float partialTick,
                                   int seed, int light) {
        float height = choice.size().height;
        float aspect = FlagImages.aspect(choice.image(), factionFlag);
        crossbar(choice.edge(aspect) + 2 * BAR_OVERHANG * height, BAR_THICKNESS * height);
        BannerMotion.writeStill(gameTime, partialTick, seed, height * aspect, height, choice.turned(aspect), STATE,
                FIRST_COLUMN, NodeTable.TRS_STRIDE);
        submit(pose, FlagImages.texture(choice.image(), factionFlag), light, OverlayTexture.NO_OVERLAY, DirectPass.LEVEL);
    }

    private static void submit(Matrix4f pose, ResourceLocation texture, int light, int overlay, DirectPass pass) {
        GemRenderGltfModel model = GemRenderModels.get(MODEL);
        if (model != null) {
            DirectRenderer.submitState(model, STATE, pose, light, overlay, -1, pass, VariantUv.NONE,
                    TextureSlots.all(texture), DrawLook.BODY);
        }
    }

    private static void pole(float thickness, float length) {
        STATE[0] = 0;
        STATE[NodeTable.ROTATION + 2] = 0;
        STATE[NodeTable.ROTATION + 3] = 1;
        STATE[NodeTable.SCALE] = thickness;
        STATE[NodeTable.SCALE + 1] = length;
        STATE[NodeTable.SCALE + 2] = thickness;
    }

    private static void crossbar(float length, float thickness) {
        pole(thickness, length);
        STATE[0] = length / 2;
        STATE[NodeTable.ROTATION + 2] = ROOT_HALF;
        STATE[NodeTable.ROTATION + 3] = ROOT_HALF;
    }
}
