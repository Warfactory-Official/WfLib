package com.wf.wflib.corpse.client;

import com.wf.ahf.body.BodyMesh.Joint;
import com.wf.ahf.client.body.BodyRenderer;
import com.wf.gemrender.asset.GemRenderModels;
import com.wf.gemrender.asset.ModelCache;
import com.wf.gemrender.direct.EntityAppearance;
import com.wf.gemrender.direct.TextureSlots;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.gltf.GltfPaletteLayout;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.corpse.api.CorpseEntity;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.Locale;

/** Corpse body: AHF's player, or once eaten the vanilla skeleton's boxes on the same joints. Render thread. */
final class CorpseSkeleton {
    static final ResourceLocation TEXTURE = Ids.of("minecraft", "textures/entity/skeleton/skeleton.png");

    private static final ModelCache.Handle<GemRenderGltfModel> MODEL =
            GemRenderModels.handle(Ids.of(WFLib.MODID, "models/entity/player_skeleton.glb"));
    /** glTF (y up, front +z) -> PlayerModel rest space (blocks, y down, front -z). */
    private static final Matrix4f GLTF_TO_MODEL = new Matrix4f().translation(0, 1.5F, 0).scale(1, -1, -1);
    private static final Joint[] JOINTS = Joint.values();
    private static final Matrix4f[] SKIN = new Matrix4f[JOINTS.length];
    private static final TextureSlots BONE = slot -> TEXTURE;
    private static @Nullable GemRenderGltfModel resolved;
    private static final int[] SLOTS = new int[JOINTS.length];

    static {
        for (int i = 0; i < SKIN.length; i++) {
            SKIN[i] = new Matrix4f();
        }
    }

    static final EntityAppearance APPEARANCE = new EntityAppearance() {
        @Override
        public @Nullable GemRenderGltfModel model(@Nullable LivingEntity entity, EntityModel<?> model) {
            return eaten(entity) ? MODEL.get() : BodyRenderer.APPEARANCE.model(entity, model);
        }

        @Override
        public boolean pose(@Nullable LivingEntity entity, EntityModel<?> model, GemRenderGltfModel gltf, Matrix4f[] palette) {
            if (!eaten(entity)) {
                return BodyRenderer.APPEARANCE.pose(entity, model, gltf, palette);
            }
            if (!BodyRenderer.skin((PlayerModel<?>) model, SKIN)) {
                return false;
            }
            if (gltf != resolved) {
                resolve(gltf);
            }
            for (int i = 0; i < SKIN.length; i++) {
                palette[SLOTS[i]].set(SKIN[i]).mul(GLTF_TO_MODEL);
            }
            return true;
        }

        @Override
        public TextureSlots slots(@Nullable LivingEntity entity, EntityModel<?> model, ResourceLocation texture) {
            return eaten(entity) ? BONE : BodyRenderer.APPEARANCE.slots(entity, model, texture);
        }
    };

    private CorpseSkeleton() {
    }

    private static boolean eaten(@Nullable LivingEntity entity) {
        return entity instanceof CorpseEntity corpse && corpse.skeleton();
    }

    private static void resolve(GemRenderGltfModel gltf) {
        GltfPaletteLayout layout = gltf.layout();
        GltfPaletteLayout.SkinBlock block = layout.skins().getFirst();
        for (int j = 0; j < block.jointSlots().length; j++) {
            String name = layout.nodes().get(block.jointSlots()[j]).getName();
            SLOTS[Joint.valueOf(name.toUpperCase(Locale.ROOT)).ordinal()] = block.base() + j;
        }
        resolved = gltf;
    }
}
