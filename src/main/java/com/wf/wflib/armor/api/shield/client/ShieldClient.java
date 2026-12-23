package com.wf.wflib.armor.api.shield.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wf.wflib.armor.api.shield.ShieldItem;
import com.wf.wflib.armor.api.shield.ShieldPose;
import com.wf.wflib.armor.api.shield.Shields;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;

import java.util.Map;
import java.util.WeakHashMap;

/** Shield drawn on its plate ({@link ShieldPose}), not in the hand; its item models hide the third-person hand contexts. */
public final class ShieldClient {
    private static final float RAISE_S = 0.2F;
    /** Raised walk speed; vanilla then scales a used item's input by 0.2. */
    private static final float WALK = 0.6F / 0.2F;

    private static final Map<LivingEntity, Raise> RAISES = new WeakHashMap<>();

    private static final class Raise {
        float v;
        long at;
    }

    private ShieldClient() {
    }

    public static void register(IEventBus modBus) {
        modBus.addListener(FMLClientSetupEvent.class, e -> e.enqueueWork(() -> ItemProperties.register(
                ShieldItem.RIOT.get(), Ids.of(WFLib.MODID, "raised"),
                (stack, level, entity, seed) -> entity != null && entity.isUsingItem() && entity.getUseItem() == stack
                        ? 1 : 0)));
        modBus.addListener(EntityRenderersEvent.AddLayers.class, ShieldClient::layers);
        NeoForge.EVENT_BUS.addListener(MovementInputUpdateEvent.class, e -> {
            if (Shields.raised(e.getEntity())) {
                e.getInput().leftImpulse *= WALK;
                e.getInput().forwardImpulse *= WALK;
            }
        });
    }

    /** 0 lowered .. 1 raised, linear; stepped by draw time. */
    public static float raise(LivingEntity e) {
        Raise r = RAISES.computeIfAbsent(e, k -> new Raise());
        long now = System.nanoTime();
        float step = Math.min((now - r.at) * 1.0e-9F, 0.1F) / RAISE_S;
        r.at = now;
        r.v = Math.clamp(r.v + (Shields.raised(e) ? step : -step), 0, 1);
        return r.v;
    }

    /** Model centre at the origin of {@code pose}: +x right, +y up, -z away from the holder. */
    public static void draw(ItemStack stack, PoseStack pose, MultiBufferSource buffers, int light, LivingEntity holder) {
        Minecraft.getInstance().getItemRenderer().renderStatic(holder, stack, ItemDisplayContext.NONE, false, pose,
                buffers, holder.level(), light, OverlayTexture.NO_OVERLAY, 0);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void layers(EntityRenderersEvent.AddLayers e) {
        for (PlayerSkin.Model skin : e.getSkins()) {
            if (e.getSkin(skin) instanceof LivingEntityRenderer r) {
                r.addLayer(new Layer(r));
            }
        }
    }

    private static final class Layer<T extends LivingEntity, M extends EntityModel<T>> extends RenderLayer<T, M> {
        Layer(RenderLayerParent<T, M> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, T e, float limbSwing,
                           float limbSwingAmount, float partialTick, float age, float headYaw, float headPitch) {
            ItemStack stack = Shields.held(e);
            if (!(stack.getItem() instanceof ShieldItem item) || Shields.stowed(e)) {
                return;
            }
            float up = raise(e);
            up = up * up * (3 - 2 * up);
            pose.pushPose();
            pose.mulPose(ShieldPose.body(e, item, headYaw, headPitch, up, new Matrix4f()));
            draw(stack, pose, buffers, light, e);
            pose.popPose();
        }
    }
}
