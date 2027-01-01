package com.wf.wflib.mixin.world.client.journeymap;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.wf.wflib.cam.api.client.FeedPass;
import journeymap.client.render.ingame.WaypointRenderer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Waypoint past render distance: pulled in along the camera's sight line, not the player's (vehicle chase view, camera feeds). */
@Mixin(value = WaypointRenderer.class, remap = false)
public abstract class MixinWaypointRenderer {

    @WrapOperation(method = "renderWaypoint", remap = false, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/Vec3;subtract(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 wflib$fromCamera(Vec3 waypoint, Vec3 player, Operation<Vec3> original) {
        return original.call(waypoint, FeedPass.viewEye());
    }

    @WrapOperation(method = "renderWaypoint", remap = false, at = @At(value = "INVOKE", ordinal = 1,
            target = "Lnet/minecraft/world/phys/Vec3;add(DDD)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 wflib$aroundCamera(Vec3 player, double x, double y, double z, Operation<Vec3> original) {
        return original.call(FeedPass.viewEye(), x, y, z);
    }
}
