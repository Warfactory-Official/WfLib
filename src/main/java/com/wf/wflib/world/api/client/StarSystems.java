package com.wf.wflib.world.api.client;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;

import org.jetbrains.annotations.Nullable;

import java.util.function.Function;

/** The star system editor of a world yet to be made: whichever mod has one. Render thread. */
public final class StarSystems {

    @Nullable
    private static Function<CreateWorldScreen, Screen> editor;

    private StarSystems() {}

    /** The screen goes back to the one it was given. */
    public static void install(Function<CreateWorldScreen, Screen> f) {
        editor = f;
    }

    public static boolean available() {
        return editor != null;
    }

    @Nullable
    public static Screen editor(CreateWorldScreen screen) {
        return editor == null ? null : editor.apply(screen);
    }
}
