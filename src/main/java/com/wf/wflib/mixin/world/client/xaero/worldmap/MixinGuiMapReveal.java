package com.wf.wflib.mixin.world.client.xaero.worldmap;

import com.llamalad7.mixinextras.sugar.Local;
import com.wf.wflib.world.WorldSystem;
import com.wf.wflib.world.reveal.client.xaero.XaeroRevealLayer;

import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xaero.map.MapProcessor;
import xaero.map.gui.GuiMap;

/** Snapshot under the region textures, same frame ({@code block - flooredCamera}). */
@Mixin(value = GuiMap.class, remap = false)
public abstract class MixinGuiMapReveal {

    @Shadow
    private MapProcessor mapProcessor;

    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lxaero/map/region/LeveledRegion;setComparison(IIIII)V"), remap = false)
    private void wflib$revealUnderlay(CallbackInfo ci, @Local(name = "matrix") Matrix4f matrix,
            @Local(name = "flooredCameraX") int cameraX, @Local(name = "flooredCameraZ") int cameraZ,
            @Local(name = "leftBorder") double left, @Local(name = "rightBorder") double right,
            @Local(name = "topBorder") double top, @Local(name = "bottomBorder") double bottom,
            @Local(name = "renderedCaveLayer") int caveLayer) {
        if (!WorldSystem.active() || caveLayer != Integer.MAX_VALUE
                || mapProcessor.getMapWorld() == null
                || !Level.OVERWORLD.equals(mapProcessor.getMapWorld().getCurrentDimensionId())) {
            return;
        }
        double blocksPerPixel = (right - left) / Minecraft.getInstance().getWindow().getWidth();
        XaeroRevealLayer.draw(matrix, cameraX, cameraZ, left, top, right, bottom, blocksPerPixel);
    }
}
