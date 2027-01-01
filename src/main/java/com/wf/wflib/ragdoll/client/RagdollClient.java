package com.wf.wflib.ragdoll.client;

import com.wf.wflib.platform.world.Levels;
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
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.Iterator;
import java.util.Map;
import net.minecraft.util.Mth;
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

    /** A respawned player keeps the id. */
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            RagdollStore.of(true).close(event.getEntity().getId());
        }
    }

    /** Seconds from the viewer's own look to the body's head, and back. */
    private static final float TURN = 0.45F, TURN_BACK = 0.8F;
    /** Death hands the body over: its track ends before the corpse's arrives. Seconds. */
    private static final float BRIDGE = 0.5F;
    private static @Nullable Entity viewer, worn;
    private static final Quaterniond LOOK = new Quaterniond();
    private static float turn;
    private static long turnAt, lookAt;
    private static final Held HEAD = new Held(), CHEST = new Held();

    private static final class Held {
        private double[] at;
        private long since;
    }

    private static float seconds(long at) {
        return (System.nanoTime() - at) * 1.0e-9F;
    }

    public static void follow(@Nullable Entity by, @Nullable Entity body) {
        viewer = by;
        worn = body;
        if (body == null) {
            HEAD.at = CHEST.at = null;
        }
    }

    public static boolean inside(Entity body) {
        Minecraft mc = Minecraft.getInstance();
        return body == worn && mc.getCameraEntity() == viewer && mc.options.getCameraType().isFirstPerson();
    }

    private static Entity seen(Entity entity) {
        return worn != null && entity == viewer ? worn : entity;
    }

    /** Blended as one rotation: yaw and roll swap when the face points up or down. */
    private static void headLook(ViewportEvent.ComputeCameraAngles event) {
        double[][] head = worn != null && inside(worn) ? headFrame(worn, (float) event.getPartialTick()) : null;
        if (head != null) {
            Vector3d back = new Vector3d(head[1]).negate(), up = new Vector3d(head[2]);
            LOOK.setFromNormalized(new Matrix3d(new Vector3d(up).cross(back), up, back));
            lookAt = System.nanoTime();
        }
        float dt = seconds(turnAt);
        turnAt = System.nanoTime();
        boolean on = head != null || worn != null && inside(worn) && HEAD.at != null && seconds(lookAt) < BRIDGE;
        turn = Math.clamp(turn + (on ? dt / TURN : -dt / TURN_BACK), 0, 1);
        if (turn == 0) {
            return;
        }
        Vector3d e = new Quaterniond()
                .rotationYXZ(Math.PI - Math.toRadians(event.getYaw()), -Math.toRadians(event.getPitch()), -Math.toRadians(event.getRoll()))
                .slerp(LOOK, turn * turn * (3 - 2 * turn)).getEulerAnglesYXZ(new Vector3d());
        event.setYaw((float) (180 - Math.toDegrees(e.y)));
        event.setPitch((float) -Math.toDegrees(e.x));
        event.setRoll((float) -Math.toDegrees(e.z));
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
        if (!Minecraft.getInstance().options.getCameraType().isFirstPerson()) {
            turn = 0;
            return;
        }
        event.setRoll(event.getRoll() + rollO + (roll - rollO) * (float) event.getPartialTick());
        headLook(event);
    }

    /** Third person pivot over the lowest body part; chest height => any step behind a lying body squeezes the camera into it. */
    private static final double PIVOT = 1.5, CEILING = 0.2;

    private static void raise(Entity body, float pt, double[] at) {
        Vec3 chest = Vec3.ZERO.add(at[0], at[1], at[2]);
        double top = Math.max(at[1], Mth.lerp(pt, body.yo, body.getY()) + PIVOT);
        Vec3 roof = Levels.clip(body.level(), chest, chest.add(0, top + CEILING - at[1], 0)).getLocation();
        at[1] = Math.max(at[1], roof.y - CEILING);
    }

    /** Head centre / pivot over the chest for the camera at render time and its weight, < 1 while released; null => not ragdolled. */
    public static @Nullable double[] view(Entity entity, float pt, boolean head) {
        Entity body = seen(entity);
        RagdollStore.Track track = RagdollStore.of(true).track(body.getId());
        Held held = worn == null || entity != viewer ? null : head ? HEAD : CHEST;
        if (track == null || track.empty()) {
            return held != null && held.at != null && seconds(held.since) < BRIDGE ? held.at.clone() : null;
        }
        double[] out = {0, 0, 0, track.weight(pt)};
        track.sample(pt).bodyCentre(RagdollServer.skeleton(), head ? Skeleton.HEAD : Skeleton.CHEST, out);
        if (!head) {
            raise(body, pt, out);
        }
        if (held != null) {
            held.at = track.released() ? null : out.clone();
            held.since = System.nanoTime();
        }
        return out;
    }
}
