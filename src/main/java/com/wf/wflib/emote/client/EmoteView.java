package com.wf.wflib.emote.client;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.event.Events;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.ui.api.input.MouseSteer;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.event.ViewportEvent;

/** Emotes that turn by themselves: the mouse orbits the third person camera, the player keeps facing one way. Render thread. */
final class EmoteView {
    /** {@code Entity.turn}: degrees per unit. */
    private static final double DEGREES = 0.15;
    /** Seconds for the camera to swing back to 1/e. */
    private static final double RETURN = 0.12;

    private static boolean locked;
    private static double yaw, pitch;
    private static long last;

    private EmoteView() {
    }

    static void register() {
        MouseSteer.STEERS.register(Ids.of(WFLib.MODID, "emote"), 50, EmoteView::steer);
        Events.listen(ViewportEvent.ComputeCameraAngles.class, EmoteView::angles);
    }

    static void lock(boolean on) {
        locked = on;
        yaw = Mth.wrapDegrees(yaw);
    }

    private static boolean firstPerson() {
        return Minecraft.getInstance().options.getCameraType().isFirstPerson();
    }

    private static boolean steer(double turnYaw, double turnPitch) {
        if (!locked) {
            return false;
        }
        if (!firstPerson()) {
            double look = Minecraft.getInstance().player.getXRot();
            yaw += turnYaw * DEGREES;
            pitch = Math.clamp(pitch + turnPitch * DEGREES, -90 - look, 90 - look);
        }
        return true;
    }

    private static void angles(ViewportEvent.ComputeCameraAngles event) {
        long now = System.nanoTime();
        if (firstPerson()) {
            yaw = pitch = 0;
        } else if (!locked) {
            double left = Math.exp((last - now) * 1e-9 / RETURN);
            yaw *= left;
            pitch *= left;
        }
        last = now;
        event.setYaw(event.getYaw() + (float) yaw);
        event.setPitch(Math.clamp(event.getPitch() + (float) pitch, -90, 90));
    }
}
