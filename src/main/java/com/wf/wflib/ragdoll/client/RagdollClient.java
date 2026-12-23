package com.wf.wflib.ragdoll.client;

import com.wf.wflib.ragdoll.RagdollPackets;
import com.wf.wflib.ragdoll.RagdollServer;
import com.wf.wflib.ragdoll.RagdollStore;
import com.wf.wflib.ragdoll.api.sim.RagdollPose;
import com.wf.wflib.ragdoll.api.sim.Skeleton;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.Map;
import net.minecraft.world.phys.Vec3;

public final class RagdollClient {

    private RagdollClient() {
    }

    public static void pose(RagdollPackets.Pose packet) {
        RagdollStore store = RagdollStore.of(true);
        RagdollStore.Track old = store.track(packet.id());
        if (old != null && old.released()) {
            store.close(packet.id());
        }
        RagdollStore.Track track = store.open(packet.id());
        packet.apply(track.push(packet.stamp()));
    }

    public static void stop(int id, int blend) {
        RagdollStore store = RagdollStore.of(true);
        if (blend <= 0) {
            store.close(id);
        } else {
            RagdollStore.Track track = store.track(id);
            if (track != null) {
                track.release(blend);
            }
        }
    }

    public static void onTick(ClientTickEvent.Pre event) {
        ClientLevel level = Minecraft.getInstance().level;
        RagdollStore store = RagdollStore.of(true);
        if (level == null) {
            return;
        }
        LocalPlayer self = Minecraft.getInstance().player;
        tilt(self);
        for (Iterator<Map.Entry<Integer, RagdollStore.Track>> it = store.all().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, RagdollStore.Track> e = it.next();
            RagdollStore.Track track = e.getValue();
            track.advance();
            if (track.blendDone() || level.getEntity(e.getKey()) == null) {
                it.remove();
                continue;
            }
            if (self != null && e.getKey() == self.getId() && !track.released()) {
                RagdollPose pose = track.sample(1.0F);
                self.setPos(pose.x, pose.y - pose.footDrop, pose.z);
                self.setDeltaMovement(Vec3.ZERO);
            }
        }
    }

    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        RagdollStore.of(true).clear();
    }

    /**
     * {centre, face direction, crown direction} of a ragdolled entity's head at render time, in world coordinates, or
     * null when it is not ragdolled: what is mounted on the head follows the bone, whichever way it is turned.
     */
    public static @Nullable double[][] headFrame(Entity entity, float pt) {
        RagdollStore.Track track = RagdollStore.of(true).track(entity.getId());
        if (track == null || track.empty() || track.released()) {
            return null;
        }
        double[][] out = new double[3][3];
        track.sample(pt).headFrame(RagdollServer.skeleton(), out[0], out[1], out[2]);
        return out;
    }

    /** Fraction of the head's sideways tilt the first person view takes, and its ceiling, deg. */
    private static final float TILT = 0.4F, TILT_MAX = 25.0F, TILT_EASE = 0.25F;
    private static float roll, rollO;

    /** Crown sideways in the view; asin, not atan2: no flip through upside down. */
    private static void tilt(@Nullable Entity self) {
        double[][] head = self == null ? null : headFrame(self, 1.0F);
        float target = 0;
        if (head != null) {
            double yaw = Math.toRadians(self.getYRot());
            double right = -Math.cos(yaw) * head[2][0] - Math.sin(yaw) * head[2][2];
            target = Math.clamp((float) Math.toDegrees(Math.asin(Math.clamp(right, -1.0, 1.0))) * TILT, -TILT_MAX, TILT_MAX);
        }
        rollO = roll;
        roll += (target - roll) * TILT_EASE;
        if (target == 0 && Math.abs(roll) < 0.05F) {
            roll = 0;
        }
    }

    public static void onCamera(ViewportEvent.ComputeCameraAngles event) {
        float now = rollO + (roll - rollO) * (float) event.getPartialTick();
        if (now != 0 && Minecraft.getInstance().options.getCameraType().isFirstPerson()) {
            event.setRoll(event.getRoll() + now);
        }
    }

    /** Head / chest centre for the camera at render time and its weight, < 1 while released; null => not ragdolled. */
    public static @Nullable double[] view(Entity entity, float pt, boolean head) {
        RagdollStore.Track track = RagdollStore.of(true).track(entity.getId());
        if (track == null || track.empty()) {
            return null;
        }
        double[] out = {0, 0, 0, track.weight(pt)};
        track.sample(pt).bodyCentre(RagdollServer.skeleton(), head ? Skeleton.HEAD : Skeleton.CHEST, out);
        return out;
    }
}
