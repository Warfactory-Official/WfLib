package com.wf.wflib.soldier.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wf.gemrender.asset.GemRenderModels;
import com.wf.gemrender.asset.ModelCache;
import com.wf.gemrender.direct.ArmorAppearance;
import com.wf.gemrender.direct.ArmorAppearances;
import com.wf.gemrender.direct.WornPose;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.core.client.WearerScope;
import com.wf.wflib.soldier.Headlamp;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.world.entity.Entity;

/**
 * The headlamp on the head (headband, brow lamp, rear battery): drawn on the head bone of anyone wearing one, from inside
 * the armour layer ({@code MixinHumanoidArmorLayerLamp}), because the jointed wearer body that poses worn models (crouch,
 * kneel, lean) is only live there: a {@code RenderLayer} of its own draws the lamp at a standing head height.
 */
public final class HeadlampLayer {
    /** Bare head: headband, crown strap, lamp, battery. Under a helmet the strap would only poke out of the shell: the lamp alone, clipped to its front. */
    private static final ModelCache.Handle<GemRenderGltfModel> BARE = GemRenderModels.armor(
            ResourceLocation.fromNamespaceAndPath(WFLib.MODID, "models/soldier/headlamp.glb")),
            HELMETED = GemRenderModels.armor(ResourceLocation.fromNamespaceAndPath(WFLib.MODID, "models/soldier/headlamp_mounted.glb"));

    private static GemRenderGltfModel pick(@Nullable LivingEntity wearer) {
        return (wearer != null && !wearer.getItemBySlot(EquipmentSlot.HEAD).isEmpty() ? HELMETED : BARE).get();
    }
    private static final ArmorAppearance MODEL = (wearer, worn, at) -> pick(wearer);

    /** Draws the lamp on {@code player}'s head, after the armour layer's pieces and inside its scope. */
    public static void draw(PoseStack pose, int light, AbstractClientPlayer player, HumanoidModel<?> parent, float partialTick) {
        if (!Headlamp.wearing(player) && !SoldierLightClient.lit(player.getId())) return;
        WearerScope.begin(parent);
        try {
            WornPose posed = ArmorAppearances.draw(player, parent, new ItemStack(Headlamp.ITEM.get()),
                    EquipmentSlot.HEAD, MODEL, pose, light, OverlayTexture.NO_OVERLAY);
            if (posed != null) {
                track(player, posed, partialTick);
            }
        } finally {
            WearerScope.end();
        }
    }

    /** Where the lamp's lens drew, in the world, and which way it faces and is up. */
    record Lens(LampFrame.Local local, long tick) {}

    private static final Map<Integer, Lens> LENSES = new HashMap<>();
    private static final String SOCKET = "socket_lamp";

    /** The lens drawn this tick or the last, or null: callers fall back to the entity's eye. */
    static LampFrame.World lens(Entity who, long now, float partialTick) {
        Lens l = LENSES.get(who.getId());
        return l != null && now - l.tick <= 1 ? LampFrame.decode(basis(who, partialTick), l.local) : null;
    }

    private static LampFrame.Basis basis(Entity who, float partialTick) {
        Vec3 eye = who.getEyePosition(partialTick);
        return new LampFrame.Basis(eye.x, eye.y, eye.z, who.getViewVector(partialTick).toVector3f(),
                who.getUpVector(partialTick).toVector3f());
    }

    /** The lens socket as drawn: the light comes from the lamp, however the body is animated. */
    private static void track(AbstractClientPlayer player, WornPose posed, float partialTick) {
        Matrix4f at = new Matrix4f();
        if (!posed.node(SOCKET, at)) return;
        Vector3f p = at.transformPosition(new Vector3f());
        Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double x = cam.x + p.x, y = cam.y + p.y, z = cam.z + p.z;
        // A shadow or mirror pass has another origin: drop what is not on the wearer.
        if (player.distanceToSqr(x, y, z) > 9) return;
        LENSES.put(player.getId(), new Lens(LampFrame.encode(basis(player, partialTick), x, y, z,
                at.transformDirection(new Vector3f(0, 0, -1)).normalize(), at.transformDirection(new Vector3f(0, 1, 0)).normalize()),
                player.level().getGameTime()));
    }
}
