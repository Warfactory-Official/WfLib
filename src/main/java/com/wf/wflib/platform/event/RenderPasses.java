package com.wf.wflib.platform.event;

import com.wf.wflib.platform.threading.AnyThread;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

/** Client only. */
@AnyThread
public final class RenderPasses {
    private RenderPasses() {
    }

    /** {@code pose} is camera-relative. */
    public record Level(Matrix4f pose, Vec3 camera, Quaternionf facing, float partialTick) {
    }

    /** Null at any other stage. */
    @Nullable
    public static Level afterParticles(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return null;
        }
        return new Level(event.getPoseStack().last().pose(), event.getCamera().getPosition(),
                event.getCamera().rotation(), event.getPartialTick().getGameTimeDeltaPartialTick(false));
    }

    public static MultiBufferSource buffers(RenderHandEvent event) {
        return event.getMultiBufferSource();
    }
}
