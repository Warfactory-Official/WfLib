package com.wf.wflib.flag.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wf.wflib.flag.api.FlagContent;
import com.wf.wflib.flag.api.ClothMotion;
import com.wf.wflib.flag.api.FlagChoice;
import com.wf.wflib.flag.FlagItem;
import com.wf.wflib.flag.api.FlagDefaults;
import com.wf.wflib.flag.api.client.FlagRenderer;
import com.wf.gemrender.direct.DirectPass;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Cloth flag in a hand. Third person: grip from the hand, pole upright in the holder's frame whatever the arm does. */
public final class HeldFlag extends BlockEntityWithoutLevelRenderer {
    /** Fraction of the pole below the hand. */
    private static final float GRIP = 0.3f;
    private static final float FIRST_PERSON_SCALE = 0.55f;
    /** Radians per tick. */
    private static final float SWEEP_RATE = 0.28f;
    private static final float SWEEP = (float) Math.toRadians(38);
    private static final float BREEZE = 0.05f;
    /** Blocks per tick; above = teleport or another view. */
    private static final double JUMP = 4;
    private static final int FORGET = 20;
    /** Vanilla scales the input of a player using an item by 0.2. */
    private static final float UNSLOW = 5;

    private static final Int2ObjectOpenHashMap<Held> HELD = new Int2ObjectOpenHashMap<>();
    private static final Matrix4f BODY = new Matrix4f();
    private static final Matrix4f POSE = new Matrix4f();
    private static final Vector3f AT = new Vector3f();
    @Nullable
    private static LivingEntity holder;

    private static final class Held {
        final ClothMotion cloth = new ClothMotion();
        final Quaternionf turn = new Quaternionf();
        /** Idle breeze, world: outward + back, off the holder's body and view. */
        final Vector3f away = new Vector3f();
        Vec3 tip = Vec3.ZERO;
        Vec3 lastTip = Vec3.ZERO;
        boolean waving;
        float raised;
        float raisedO;
        float sweep;
        int unseen;
    }

    private HeldFlag() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    public static IClientItemExtensions extensions() {
        return new IClientItemExtensions() {
            private HeldFlag renderer;

            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                return renderer == null ? renderer = new HeldFlag() : renderer;
            }

            @Override
            public boolean applyForgeHandTransform(PoseStack poseStack, LocalPlayer player, HumanoidArm arm, ItemStack stack,
                                                   float partialTick, float equipProcess, float swingProcess) {
                poseStack.translate(arm == HumanoidArm.RIGHT ? 0.56f : -0.56f, -0.52f - equipProcess * 0.6f, -0.72f);
                return true;
            }
        };
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderLiving(RenderLivingEvent.Pre<?, ?> event) {
        holder = event.getEntity();
        BODY.set(event.getPoseStack().last().pose());
    }

    @SubscribeEvent
    public static void onRenderedLiving(RenderLivingEvent.Post<?, ?> event) {
        holder = null;
    }

    @SubscribeEvent
    public static void onMove(MovementInputUpdateEvent event) {
        if (event.getEntity().isUsingItem() && !event.getEntity().isPassenger()
                && event.getEntity().getUseItem().getItem() instanceof FlagItem) {
            event.getInput().leftImpulse *= UNSLOW;
            event.getInput().forwardImpulse *= UNSLOW;
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            HELD.clear();
            return;
        }
        if (minecraft.isPaused()) {
            return;
        }
        HELD.values().removeIf(held -> ++held.unseen > FORGET);
        for (Held held : HELD.values()) {
            held.raisedO = held.raised;
            held.raised += ((held.waving ? 1 : 0) - held.raised) * 0.25f;
            held.sweep += SWEEP_RATE;
            Vec3 travel = held.tip.subtract(held.lastTip);
            held.lastTip = held.tip;
            if (travel.lengthSqr() > JUMP * JUMP) {
                travel = Vec3.ZERO;
            }
            held.cloth.tick(held.turn.transformInverse(held.away.mul(BREEZE, new Vector3f()).sub(travel.toVector3f())), false);
        }
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack poseStack, MultiBufferSource buffers,
                             int packedLight, int packedOverlay) {
        Minecraft minecraft = Minecraft.getInstance();
        boolean firstPerson = context.firstPerson();
        LivingEntity entity = firstPerson ? minecraft.player : holder;
        if (entity == null) {
            return;
        }
        boolean left = context == ItemDisplayContext.FIRST_PERSON_LEFT_HAND || context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND;
        Held held = HELD.computeIfAbsent(entity.getId() * 4 + (left ? 1 : 0) + (firstPerson ? 2 : 0), key -> new Held());
        held.unseen = 0;
        held.waving = entity.isUsingItem()
                && (entity.getUsedItemHand() == InteractionHand.MAIN_HAND) == ((entity.getMainArm() == HumanoidArm.LEFT) == left);
        FlagChoice choice = stack.getOrDefault(FlagContent.FLAG_CHOICE.get(), FlagDefaults.PLAIN);
        float partialTick = minecraft.getTimer().getGameTimeDeltaPartialTick(false);
        float raised = Mth.lerp(partialTick, held.raisedO, held.raised);
        float sweep = raised * SWEEP * Mth.sin(held.sweep + SWEEP_RATE * partialTick);
        float outward = left ? -1 : 1;
        float height = choice.size().height;
        float pole = ClothMotion.POLE * height;

        poseStack.last().pose().transformPosition(AT.set(0.5f, 0.5f, 0.5f));
        if (firstPerson) {
            POSE.set(poseStack.last().pose()).setTranslation(AT).scale(FIRST_PERSON_SCALE)
                    .transformDirection(held.away.set(outward, 0, 0.3f)).normalize();
            POSE.rotateX((float) Math.toRadians(-38 + 12 * raised)).rotateZ(sweep * 0.7f - outward * 0.12f);
        } else {
            float yaw = Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
            POSE.set(BODY).setTranslation(AT).rotateY((float) Math.toRadians(-yaw))
                    .transformDirection(held.away.set(-outward, 0, -0.5f)).normalize();
            POSE.rotateZ(sweep + outward * 0.12f * (1 - raised)).rotateX((float) Math.toRadians(14));
        }
        POSE.translate(0, -GRIP * pole, 0);

        Vector3f tip = POSE.transformPosition(AT.set(0, pole, 0));
        held.tip = minecraft.gameRenderer.getMainCamera().getPosition().add(tip.x, tip.y, tip.z);
        POSE.getNormalizedRotation(held.turn);
        FlagRenderer.cloth(POSE, choice, stack.getOrDefault(FlagContent.FACTION_FLAG.get(), ""), held.cloth, packedLight,
                partialTick, firstPerson ? DirectPass.HAND : DirectPass.LEVEL);
    }
}
