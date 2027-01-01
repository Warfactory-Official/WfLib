package com.wf.wflib.compat.spacecore;

import com.golem.spacecore.api.land.client.GroundGlobe;
import com.golem.spacecore.api.land.client.LandClient;
import com.golem.spacecore.client.design.DesignGlobe;

import com.google.gson.JsonObject;

import com.wf.wflib.platform.gui.GuiPainter;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.world.api.client.PlanetGlobe;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import org.jetbrains.annotations.Nullable;

/** Space Core's live globe over the wfworld preview's terrain. */
final class SpaceCoreGlobe implements PlanetGlobe {

    private static final ResourceLocation EARTH = Ids.of("spacecore", "earth");

    private final GroundGlobe globe = LandClient.ground();
    @Nullable
    private GroundGlobe.Ground ground;
    @Nullable
    private JsonObject body;

    @Override
    public void show(Land land, String markKey, @Nullable Amount marks) {
        if (ground == null || !ground.key().equals(land.key())) {
            ground = new GroundGlobe.Ground(land.key(), WarfactoryPlanetGenerator.preview(land.biomes(), land.settings(),
                    ((SpaceCoreShape) land.planet()).geometry()), land.random(), land.seed());
            body = StandardSystem.earth(land.planet().radius());
        }
        globe.show(EARTH, body, land.registries(), ground, marks == null ? null
                : new GroundGlobe.Marks(markKey, marks::at));
    }

    @Override
    public void layer(Layer layer) {
        globe.layer(switch (layer) {
            case REAL -> DesignGlobe.Layer.REAL;
            case HEIGHTS -> DesignGlobe.Layer.HEIGHTS;
            case BIOMES -> DesignGlobe.Layer.BIOMES;
        });
    }

    @Override
    public void frame() {
        globe.frame();
    }

    @Override
    public GuiPainter painter(int left, int top, int right, int bottom) {
        return g -> globe.draw(g, left, top, right, bottom);
    }

    @Override
    public void drag(double dx, double dy) {
        globe.drag(dx, dy);
    }

    @Override
    public void dragLight(double dx, double dy) {
        globe.dragLight(dx, dy);
    }

    @Override
    public void zoom(double steps) {
        globe.zoom(steps);
    }

    @Override
    public double @Nullable [] direction(double x, double y) {
        Vec3 d = globe.at(x, y);
        return d == null ? null : new double[] { d.x, d.y, d.z };
    }

    @Override
    public float @Nullable [] place(double[] d) {
        var p = globe.place(new Vec3(d[0], d[1], d[2]));
        return p.behind() ? null : new float[] { p.x(), p.y() };
    }

    @Override
    public double blocksPerPixel() {
        return globe.blocksPerPixel();
    }

    @Override
    public boolean working() {
        return globe.isWorking();
    }

    @Override
    public void close() {
        globe.close();
    }
}
