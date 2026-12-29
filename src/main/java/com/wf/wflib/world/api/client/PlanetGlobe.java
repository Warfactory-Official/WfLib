package com.wf.wflib.world.api.client;

import com.wf.wflib.world.api.PlanetShape;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;

import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/** A planet drawn round, as its players will see it from space. Render thread; land worked out on others. */
public interface PlanetGlobe extends AutoCloseable {

    enum Layer {
        /** Block colours, as from space. */
        REAL,
        HEIGHTS,
        BIOMES
    }

    /** {@code settings}: router on the sphere already. {@code key}: another one => looked at anew. */
    record Land(String key, PlanetShape planet, RegistryAccess registries, NoiseGeneratorSettings settings,
            BiomeSource biomes, RandomState random, long seed) {}

    /** Lit up on the globe, 0..1 at a level column; asked on several threads. */
    @FunctionalInterface
    interface Amount {

        double at(int x, int z);
    }

    /** {@code markKey}: another one => marks asked anew, land kept. */
    void show(Land land, String markKey, @Nullable Amount marks);

    void layer(Layer layer);

    void frame();

    void draw(GuiGraphics g, int left, int top, int right, int bottom);

    void drag(double dx, double dy);

    void dragLight(double dx, double dy);

    void zoom(double steps);

    /** Unit direction under a screen point; null beside the globe. */
    double @Nullable [] direction(double x, double y);

    /** Screen {x, y} of a direction; null on the far side. */
    float @Nullable [] place(double[] direction);

    double blocksPerPixel();

    boolean working();

    @Override
    void close();

    /** Which mod draws it. */
    final class Provider {

        @Nullable
        private static Supplier<PlanetGlobe> maker;

        private Provider() {}

        public static void install(Supplier<PlanetGlobe> m) {
            maker = m;
        }

        @Nullable
        public static PlanetGlobe create() {
            return maker == null ? null : maker.get();
        }
    }
}
