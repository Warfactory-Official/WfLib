package com.wf.wflib.knockdown.client;

import com.wf.wflib.knockdown.StaggerPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/** Forced step along the hit, no movement input, view thrown and eased back. */
public final class StaggerClient {

    /** Blocks/tick per unit of load. */
    private static final double STEP = 0.22;
    private static final float TILT = 9.0F;

    private static int left, length;
    private static float x, z, load;

    private StaggerClient() {
    }

    public static void start(StaggerPacket packet) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        length = left = packet.ticks();
        x = packet.x();
        z = packet.z();
        load = packet.load();
        player.setSprinting(false);
        player.setDeltaMovement(player.getDeltaMovement().add(x * STEP * load, 0.0, z * STEP * load));
    }

    public static void onTick(ClientTickEvent.Pre event) {
        if (Minecraft.getInstance().player == null) {
            left = 0;
        } else if (left > 0 && !Minecraft.getInstance().isPaused()) {
            left--;
        }
    }

    public static void onInput(MovementInputUpdateEvent event) {
        if (left <= 0) {
            return;
        }
        Input in = event.getInput();
        in.forwardImpulse = 0.0F;
        in.leftImpulse = 0.0F;
        in.up = in.down = in.left = in.right = false;
        in.jumping = false;
    }

    public static void onCamera(ViewportEvent.ComputeCameraAngles event) {
        if (left <= 0) {
            return;
        }
        float t = 1.0F - (left - (float) event.getPartialTick()) / length;
        float swing = Mth.sin(Mth.PI * Mth.sqrt(Mth.clamp(t, 0.0F, 1.0F))) * TILT * load;
        float yaw = event.getYaw() * Mth.DEG_TO_RAD;
        float ahead = -Mth.sin(yaw) * x + Mth.cos(yaw) * z, right = -Mth.cos(yaw) * x - Mth.sin(yaw) * z;
        event.setPitch(event.getPitch() + ahead * swing);
        event.setRoll(event.getRoll() + right * swing);
    }
}
