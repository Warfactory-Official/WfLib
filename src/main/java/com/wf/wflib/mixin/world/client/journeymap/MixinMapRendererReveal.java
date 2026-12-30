package com.wf.wflib.mixin.world.client.journeymap;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import com.wf.wflib.world.WorldSystem;
import com.wf.wflib.world.reveal.client.journeymap.JourneyMapReveal;
import com.wf.wflib.world.reveal.client.journeymap.JourneyMapUnderlay;

import journeymap.client.model.map.MapState;
import journeymap.client.model.map.MapType;
import journeymap.client.model.region.RegionCoord;
import journeymap.client.render.draw.DrawUtil;
import journeymap.client.render.map.MapRenderer;
import journeymap.client.render.map.RegionTile;
import journeymap.client.render.map.TileGrid;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.awt.geom.Point2D;
import java.util.Set;

/** {@link JourneyMapUnderlay} in place of a tile for every region nobody has been to. */
@Mixin(value = MapRenderer.class, remap = false)
public abstract class MixinMapRendererReveal {

    @Shadow
    protected int zoom;
    @Shadow
    protected volatile MapType mapType;
    @Shadow
    protected volatile MapState state;
    @Shadow
    protected volatile RegionCoord centerRegion;
    @Shadow
    protected double centerBlockX;
    @Shadow
    protected double centerBlockZ;
    @Shadow
    @Final
    private Point2D.Double centerPixelOffset;
    @Shadow
    @Final
    TileGrid<RegionCoord, RegionTile> regions;

    @Shadow
    public abstract Point2D.Double getBlockPixelInGrid(BlockPos pos);

    @WrapOperation(method = "updateGrid", at = @At(value = "INVOKE",
            target = "Ljava/util/Set;contains(Ljava/lang/Object;)Z"), remap = false)
    private boolean wflib$tiled(Set<String> names, Object name, Operation<Boolean> original) {
        return original.call(names, name) && (!WorldSystem.active() || zoom >= JourneyMapUnderlay.REGIONS_FROM
                || JourneyMapReveal.live(mapType, (String) name));
    }

    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Ljourneymap/client/render/map/TileGrid;sortedValues(Ljava/lang/Object;)Ljava/util/List;"),
            remap = false)
    private void wflib$underlay(GuiGraphics graphics, MultiBufferSource.BufferSource buffers, double offsetX,
            double offsetZ, float alpha, boolean showGrid, CallbackInfo ci) {
        RegionCoord centre = centerRegion;
        if (!WorldSystem.active() || centre == null || zoom >= JourneyMapUnderlay.REGIONS_FROM) {
            return;
        }
        // As RegionTile.setPosition and render place a tile.
        Point2D.Double corner = getBlockPixelInGrid(BlockPos.containing(centerBlockX - 256.0, 0.0, centerBlockZ - 256.0));
        double x = (int) ((int) corner.x + offsetX) + centerPixelOffset.x;
        double z = (int) ((int) corner.y + offsetZ) + centerPixelOffset.y;
        LongOpenHashSet live = new LongOpenHashSet();
        for (RegionTile tile : regions.values()) {
            if (((JourneyMapReveal.Tile) tile).wflib$shown()) {
                live.add(JourneyMapUnderlay.region(tile.getRegionCoord().regionX, tile.getRegionCoord().regionZ));
            }
        }
        var window = Minecraft.getInstance().getWindow();
        MapType type = state.getMapType();
        JourneyMapUnderlay.draw((buffer, left, top, width, height, u0, v0, u1, v1) -> DrawUtil.drawQuad(graphics, buffer,
                0xFFFFFF, alpha, left, top, width, height, u0, v0, u1, v1, 0.0, false), buffers,
                x - (double) centre.regionX * zoom, z - (double) centre.regionZ * zoom, zoom, window.getScreenWidth(),
                window.getScreenHeight(), type, live);
    }
}
