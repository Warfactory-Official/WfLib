package com.wf.wflib.backpack.api.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wf.ahf.client.body.ArmorRenderer;
import com.wf.gemrender.asset.GemRenderModels;
import com.wf.gemrender.asset.ModelCache;
import com.wf.gemrender.direct.ArmorAppearance;
import com.wf.gemrender.direct.ArmorAppearances;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.wflib.backpack.api.BackpackItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;

/** Worn gear in the armour frame as {@link #slot}'s piece (anchor on {@code head} for HEAD, else {@code body}); bends with the wearer rig. */
public final class BackpackLayer<T extends LivingEntity, M extends HumanoidModel<T>> extends RenderLayer<T, M> {
    /** Gear centre, vanilla body-part space (px / 16, +Z = back). */
    public static final Vector3f BACK = new Vector3f(0, 0.4F, 0.32F);
    public static final Vector3f FRONT = new Vector3f(0, 0.4F, -0.2F);
    /** Head part space: in front of the mouth. */
    public static final Vector3f FACE = new Vector3f(0, -0.15F, -0.3F);
    private static final Map<ResourceLocation, ModelCache.Handle<GemRenderGltfModel>> MODELS = new HashMap<>();
    private static final ArmorAppearance APPEARANCE = (entity, stack, slot) -> {
        ResourceLocation id = ((BackpackItem) stack.getItem()).model();
        return id == null ? null : MODELS.computeIfAbsent(id, GemRenderModels::armor).get();
    };
    private final Function<T, ItemStack> worn;
    private final EquipmentSlot slot;
    private final Vector3f anchor;
    private final Predicate<T> anchored;
    private final @Nullable BiConsumer<T, Vec3> drawn;

    /** {@code drawn}: world {@code anchor} each draw while {@code anchored} (gear present, drawn or built in). */
    public BackpackLayer(RenderLayerParent<T, M> parent, Function<T, ItemStack> worn, EquipmentSlot slot,
                         Vector3f anchor, Predicate<T> anchored, @Nullable BiConsumer<T, Vec3> drawn) {
        super(parent);
        this.worn = worn;
        this.slot = slot;
        this.anchor = anchor;
        this.anchored = anchored;
        this.drawn = drawn;
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, T entity, float limbSwing,
                       float limbSwingAmount, float partialTick, float age, float headYaw, float headPitch) {
        if (drawn != null && anchored.test(entity)) {
            pose.pushPose();
            (slot == EquipmentSlot.HEAD ? getParentModel().head : getParentModel().body).translateAndRotate(pose);
            Vector3f p = pose.last().pose().transformPosition(anchor, new Vector3f());
            pose.popPose();
            Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            drawn.accept(entity, cam.add(p.x, p.y, p.z));
        }
        ItemStack stack = worn.apply(entity);
        if (!(stack.getItem() instanceof BackpackItem item) || item.model() == null) {
            return;
        }
        // AHF armour scope: GemRender nodes follow the jointed body; outside it only part poses (ragdoll: pack left at
        // the standing body's height).
        ArmorRenderer.begin(getParentModel());
        try {
            ArmorAppearances.draw(entity, getParentModel(), stack, slot, APPEARANCE, pose, light,
                    OverlayTexture.NO_OVERLAY);
        } finally {
            ArmorRenderer.end();
        }
    }
}
