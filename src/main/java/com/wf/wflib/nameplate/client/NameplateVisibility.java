package com.wf.wflib.nameplate.client;

import com.flansmod.warforge.api.client.NameplatePolicy;
import com.flansmod.warforge.api.client.WarforgeClientApi;
import com.wf.wflib.nameplate.NameplateConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

public final class NameplateVisibility {
    private static final double AIM_REACH = 64.0D;
    private static final double AIM_SLACK = 0.05D;
    private static final int COVER_SCAN = 3;

    private static Boolean warforge;

    private NameplateVisibility() {
    }

    private static boolean warforge() {
        if (warforge == null) {
            warforge = ModList.get().isLoaded("warforge");
        }
        return warforge;
    }

    /** Shown: players of the own WarForge faction, others as {@link NameplateConfig} says. */
    public static boolean isHidden(Entity entity) {
        if (!(entity instanceof Player player)) {
            return false;
        }
        Entity camera = Minecraft.getInstance().getCameraEntity();
        if (camera == null || camera == entity) {
            return false;
        }
        return !isNear(camera, entity) && !(warforge() && WarforgeClientApi.isTeammate(player));
    }

    private static boolean isNear(Entity camera, Entity entity) {
        double range = NameplateConfig.RANGE.get();
        Vec3 eye = camera.getEyePosition();
        AABB box = entity.getBoundingBox().inflate(AIM_SLACK);
        if (box.distanceToSqr(eye) > range * range) {
            return false;
        }
        if (!NameplateConfig.AIM.get()) {
            return true;
        }
        Vec3 aimed = box.contains(eye) ? eye : box.clip(eye, eye.add(camera.getViewVector(1.0F).scale(range))).orElse(null);
        // VISUAL: through glass.
        return aimed != null && entity.level().clip(new ClipContext(eye, aimed, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE,
                camera)).getType() == HitResult.Type.MISS;
    }

    public static Font.DisplayMode displayMode(Entity entity) {
        if (warforge() && entity instanceof Player player && WarforgeClientApi.isTeammate(player)) {
            return Font.DisplayMode.SEE_THROUGH;
        }
        return shouldPierce(entity) ? Font.DisplayMode.SEE_THROUGH : Font.DisplayMode.NORMAL;
    }

    /** Requires WarForge; client only. */
    public static void installWarforgePolicy() {
        WarforgeClientApi.setNameplatePolicy(entity -> {
            if (isHidden(entity)) {
                return NameplatePolicy.Mode.HIDDEN;
            }
            return displayMode(entity) == Font.DisplayMode.SEE_THROUGH
                    ? NameplatePolicy.Mode.SEE_THROUGH : NameplatePolicy.Mode.NORMAL;
        });
    }

    public static boolean shouldPierce(Entity entity) {
        return isCrosshairOver(entity) && isCoveredFromAbove(entity) && hasLineOfSight(entity);
    }

    private static boolean isCrosshairOver(Entity entity) {
        Entity camera = Minecraft.getInstance().getCameraEntity();
        if (camera == null || camera == entity) {
            return false;
        }
        Vec3 eye = camera.getEyePosition();
        Vec3 end = eye.add(camera.getViewVector(1.0F).scale(AIM_REACH));
        return entity.getBoundingBox().inflate(AIM_SLACK).clip(eye, end).isPresent();
    }

    private static boolean isCoveredFromAbove(Entity entity) {
        Level level = entity.level();
        int x = Mth.floor(entity.getX());
        int z = Mth.floor(entity.getZ());
        int headTop = Mth.ceil(entity.getBoundingBox().maxY);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dy = 0; dy < COVER_SCAN; dy++) {
            pos.set(x, headTop + dy, z);
            if (!level.getBlockState(pos).isAir()) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasLineOfSight(Entity entity) {
        Entity camera = Minecraft.getInstance().getCameraEntity();
        if (camera == null) {
            return false;
        }
        Vec3 eye = camera.getEyePosition();
        Vec3 target = entity.getBoundingBox().getCenter();
        BlockHitResult hit = entity.level().clip(
                new ClipContext(eye, target, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, camera));
        return hit.getType() == HitResult.Type.MISS;
    }
}
