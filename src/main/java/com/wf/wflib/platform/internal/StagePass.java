package com.wf.wflib.platform.internal;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.engine_room.flywheel.api.visualization.VisualizationManager;
import org.jetbrains.annotations.Nullable;

/** What a stage picture is drawing into and with, for the mixins that answer for it. */
public final class StagePass {
    @Nullable
    private static RenderTarget target;
    @Nullable
    private static VisualizationManager visuals;

    private StagePass() {
    }

    public static void target(@Nullable RenderTarget drawing) {
        target = drawing;
    }

    /** Answers {@code getMainRenderTarget}: Flywheel and shader-pack mods bind it themselves. */
    @Nullable
    public static RenderTarget target() {
        return target;
    }

    public static void visuals(@Nullable VisualizationManager drawing) {
        visuals = drawing;
    }

    /** Null off the render thread. */
    @Nullable
    public static VisualizationManager visuals() {
        return visuals != null && RenderSystem.isOnRenderThread() ? visuals : null;
    }
}
