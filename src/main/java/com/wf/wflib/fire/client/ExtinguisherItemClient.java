package com.wf.wflib.fire.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wf.gemrender.asset.GemRenderModels;
import com.wf.gemrender.asset.ModelCache;
import com.wf.gemrender.direct.GemRenderItemRenderer;
import com.wf.gemrender.direct.ItemAppearance;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import org.jetbrains.annotations.Nullable;

final class ExtinguisherItemClient implements IClientItemExtensions {
    /** 1 / glb height, m. */
    private static final float FIT = 1 / 0.55f;

    private GemRenderItemRenderer renderer;

    @Override
    public BlockEntityWithoutLevelRenderer getCustomRenderer() {
        if (renderer == null) {
            ModelCache.Handle<GemRenderGltfModel> model =
                    GemRenderModels.handle(Ids.of(WFLib.MODID, "models/fire/fire_extinguisher.glb"));
            renderer = new GemRenderItemRenderer(new ItemAppearance() {
                @Nullable
                @Override
                public GemRenderGltfModel model(ItemStack stack, ItemDisplayContext context) {
                    return model.get();
                }

                @Override
                public void transform(ItemStack stack, ItemDisplayContext context, PoseStack pose) {
                    pose.scale(FIT, FIT, FIT);
                }
            });
        }
        return renderer;
    }
}
