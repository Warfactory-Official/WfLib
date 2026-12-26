package com.wf.wflib.map.api.client;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * One map mod. Implementations live in their own package, the only place that mod's types appear, and
 * register via {@link WFMaps#addHost}. Map mod without an overlay API => draw with {@link MapPainter}.
 */
public interface MapHost {

    String name();

    /** Replace everything {@code layer} drew. Client thread. Empty list = clear. */
    void show(String layer, ResourceKey<Level> dimension, List<MapShape> shapes);

    default boolean hasFullscreen() {
        return false;
    }

    /** Only when {@link #hasFullscreen()}. Client thread, in world. */
    default void openFullscreen() {
        throw new UnsupportedOperationException(name() + " has no fullscreen map");
    }

    /** While {@code on}: the fullscreen map opens and draws without news pages and help text. Player's settings kept. */
    default void plain(boolean on) {
    }

    /** {@code map}: what {@link #openFullscreen} opened. */
    default void centreOn(Screen map, double blockX, double blockZ) {
        throw new UnsupportedOperationException(name() + " has no fullscreen map");
    }
}
