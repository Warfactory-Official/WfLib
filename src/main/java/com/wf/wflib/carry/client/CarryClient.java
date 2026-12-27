package com.wf.wflib.carry.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.wf.wflib.carry.api.Carry;
import com.wf.wflib.carry.api.Shoulder;
import com.wf.wflib.carry.CarryPackets;
import com.wf.wflib.core.api.WFSystems;
import com.wf.wflib.ragdoll.api.Ragdolls;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import com.wf.wflib.core.api.client.KeyClaims;
import com.wf.wflib.core.api.client.KeyContext;
import org.lwjgl.glfw.GLFW;

import java.util.Optional;

public final class CarryClient {
    public static final KeyMapping CARRY = new KeyMapping("key.wflib.carry", KeyContext.HANDS,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, "key.categories.wflib");

    private CarryClient() {
    }

    public static void keys(RegisterKeyMappingsEvent e) {
        e.register(CARRY);
        KeyClaims.claim(CARRY, CarryClient::hasTarget);
    }

    /** Carrying, or a body / carriable under the crosshair. */
    private static boolean hasTarget() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        return player != null && (Carry.carrying(player) || aimedItem(mc, player) >= 0);
    }

    public static void layers(EntityRenderersEvent.AddLayers e) {
        for (PlayerSkin.Model skin : e.getSkins()) {
            if (e.getSkin(skin) instanceof LivingEntityRenderer<?, ?> r) {
                addLayer(r);
            }
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void addLayer(LivingEntityRenderer r) {
        r.addLayer(new Layer(r));
    }

    // ------------------------------------------------------------------ input

    /** Inventory / swap / drop keys consumed while carrying; drop sends the carried item. */
    @SubscribeEvent
    public static void tick(ClientTickEvent.Pre e) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.screen != null) {
            return;
        }
        Options o = mc.options;
        if (Carry.carrying(player)) {
            while (o.keyDrop.consumeClick()) {
                PacketDistributor.sendToServer(new CarryPackets.Drop());
            }
            while (o.keyInventory.consumeClick()) {
            }
            while (o.keySwapOffhand.consumeClick()) {
            }
            while (CARRY.consumeClick()) {
            }
            o.keySprint.setDown(false);
            player.sprintTriggerTime = 0;
            return;
        }
        while (CARRY.consumeClick()) {
            if (!player.isCreative() && !player.isSpectator()) {
                PacketDistributor.sendToServer(new CarryPackets.Pickup(aimedItem(mc, player)));
            }
        }
    }

    /** Ragdoll body, else dropped carriable item, under the crosshair and nearer than any wall; else -1 (main hand). */
    private static int aimedItem(Minecraft mc, Player player) {
        if (WFSystems.enabled("ragdoll")) {
            Vec3 eye = player.getEyePosition();
            Vec3 end = eye.add(player.getViewVector(1).scale(Carry.BODY_REACH));
            double limit = mc.level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player))
                    .getLocation().distanceToSqr(eye);
            int best = -1;
            for (LivingEntity body : mc.level.getEntitiesOfClass(LivingEntity.class, new AABB(eye, end).inflate(1),
                    e -> e != player && Ragdolls.active(e) && Carry.carrierOf(e) == null)) {
                Optional<Vec3> hit = body.getBoundingBox().inflate(0.3).clip(eye, end);
                if (hit.isPresent() && hit.get().distanceToSqr(eye) < limit) {
                    limit = hit.get().distanceToSqr(eye);
                    best = body.getId();
                }
            }
            if (best >= 0) {
                return best;
            }
        }
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getViewVector(1).scale(Carry.REACH));
        double limit = mc.level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player))
                .getLocation().distanceToSqr(eye);
        int best = -1;
        for (ItemEntity item : mc.level.getEntitiesOfClass(ItemEntity.class, new AABB(eye, end).inflate(1),
                i -> i.getItem().is(Carry.CARRIABLE))) {
            Optional<Vec3> hit = item.getBoundingBox().inflate(0.4).clip(eye, end);
            if (hit.isPresent() && hit.get().distanceToSqr(eye) < limit) {
                limit = hit.get().distanceToSqr(eye);
                best = item.getId();
            }
        }
        return best;
    }

    @SubscribeEvent
    public static void attack(InputEvent.InteractionKeyMappingTriggered e) {
        Player player = Minecraft.getInstance().player;
        if (e.isAttack() && player != null && Carry.carrying(player)) {
            e.setSwingHand(false);
            e.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void move(MovementInputUpdateEvent e) {
        if (Carry.carrying(e.getEntity())) {
            e.getInput().jumping = false;
        }
    }

    @SubscribeEvent
    public static void screen(ScreenEvent.Opening e) {
        Player player = Minecraft.getInstance().player;
        if (e.getNewScreen() instanceof InventoryScreen && player != null && Carry.carrying(player)) {
            e.setCanceled(true);
        }
    }

    // ------------------------------------------------------------------ view

    /** Carried body: both hands out. Own one hidden in first person: it fills the view. */
    @SubscribeEvent
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void pose(RenderLivingEvent.Pre e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && e.getEntity().getId() == Carry.body(mc.player) && mc.options.getCameraType().isFirstPerson()) {
            e.setCanceled(true);
            return;
        }
        if (e.getEntity() instanceof Player p && Carry.body(p) >= 0 && e.getRenderer().getModel() instanceof PlayerModel m) {
            m.rightArmPose = HumanoidModel.ArmPose.CROSSBOW_HOLD;
            m.leftArmPose = HumanoidModel.ArmPose.CROSSBOW_HOLD;
        }
    }

    @SubscribeEvent
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void posed(RenderLivingEvent.Post e) {
        if (CarriedLoad.drawing(e.getEntity())) {
            CarriedLoad.end();
        }
    }

    /** First person: vanilla hands replaced by the load between both arms. */
    @SubscribeEvent
    public static void hands(RenderHandEvent e) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !Carry.carrying(player) || Shoulder.shouldering(player)) {
            return;
        }
        e.setCanceled(true);
        if (e.getHand() == InteractionHand.MAIN_HAND) {
            CarriedLoad.view(player, e.getPoseStack(), e.getMultiBufferSource(), e.getPackedLight(), e.getPartialTick());
        }
    }

    private static final class Layer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
        Layer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player,
                           float limbSwing, float limbSwingAmount, float partialTick, float age, float headYaw,
                           float headPitch) {
            if (CarriedLoad.drawing(player)) {
                CarriedLoad.draw(pose, buffers, light);
            }
        }
    }
}
