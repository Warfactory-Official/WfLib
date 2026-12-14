package com.wf.wflib.missile.client;

import com.wf.wflib.missile.api.MissileSeeker;
import com.wf.wflib.missile.api.MissileEntity;
import com.wf.wflib.cam.api.client.CameraFeedCache;
import com.wf.wflib.cam.api.client.CameraLink;
import com.wf.wflib.cam.api.client.CameraTarget;
import com.wf.wflib.cam.api.client.FeedGimbal;
import net.minecraft.util.Mth;
import com.wf.wflib.cam.api.CameraFeed;
import com.wf.wflib.pda.api.client.PdaClient;
import com.wf.wflib.missile.tv.TvConnectPacket;
import com.wf.wflib.missile.tv.TvLinkPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.pda.api.PdaAlert;
import com.wf.wflib.pda.api.client.PdaAlerts;

/** Operator end of a TV link: which round, mouse -> seeker gimbal ({@link CameraLink}), view mode. */
@EventBusSubscriber(modid = WFLib.MODID, value = Dist.CLIENT)
public final class TvClient {


    /** Seeker gimbal limit off the round's heading, degrees. Mouse past it winds nothing up. */
    static final double GIMBAL_LIMIT = 60.0;
    /** Ticks the signal-lost card stays after the round is gone. */
    private static final int LOST_HOLD = 20;
    /** Mouse turn units ({@code LocalPlayer.turn} scale) for full stick deflection. */
    private static final double STICK_RANGE = 60.0;
    /** Aim slew at full deflection and 1x zoom, degrees/tick. */
    private static final double MAX_SLEW = 2.5;
    /** Share of the stick returning to centre per tick. */
    private static final double STICK_RETURN = 0.02;
    /** Expo blend: 0 linear, 1 quadratic. */
    private static final double EXPO = 0.5;
    /** Desired-heading marker stays inside this fraction of the half-picture. */
    private static final double MARKER_LIMIT = 0.85;

    private static int missileId;
    private static boolean full = true;
    private static int lostTicks;
    private static int linkedTicks;
    private static double stickX;
    private static double stickY;

    private TvClient() {
    }

    /** @return true while the mouse flies a round. */
    public static boolean active() {
        return missileId != 0 && lostTicks == 0;
    }

    static int missileId() {
        return missileId;
    }

    static boolean full() {
        return full;
    }

    static boolean lost() {
        return lostTicks > 0;
    }

    public static void accept(TvLinkPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (packet.lost()) {
            if (packet.missileId() == missileId) {
                lose();
            }
            return;
        }
        if (packet.missileId() == 0) {
            if (mc.player != null) {
                mc.player.displayClientMessage(Component.translatable("wflib.tv.none"), true);
            }
            return;
        }
        link(packet.missileId());
    }

    private static void link(int id) {
        Minecraft mc = Minecraft.getInstance();
        missileId = id;
        lostTicks = 0;
        linkedTicks = 0;
        stickX = 0.0;
        stickY = 0.0;
        Vec3 seed = heading(mc.level == null ? null : mc.level.getEntity(id));
        if (seed == null) {
            CameraLink.open(id, mc.player.getYRot(), mc.player.getXRot());
        } else {
            CameraLink.open(id, yawOf(seed), pitchOf(seed));
        }
    }

    private static void lose() {
        CameraLink.close();
        lostTicks = LOST_HOLD;
        PdaAlerts.post(Component.translatable(
                "wflib.pda.alert.tv_lost"), PdaAlert.Tier.WARNING);
    }

    private static void unlink() {
        if (CameraLink.active() && CameraLink.feedId() == missileId) {
            CameraLink.close();
        }
        missileId = 0;
        lostTicks = 0;
        stickX = 0.0;
        stickY = 0.0;
    }

    /** Raw stick, unit disc; +x right, +y down. */
    static double stickX() {
        return stickX;
    }

    static double stickY() {
        return stickY;
    }

    /** Desired heading in picture NDC (+x right), clamped inside {@link #MARKER_LIMIT}. */
    static double markerX() {
        return marker(true);
    }

    /** Desired heading in picture NDC (+y up), clamped inside {@link #MARKER_LIMIT}. */
    static double markerY() {
        return marker(false);
    }

    private static double marker(boolean horizontal) {
        CameraFeed feed = CameraFeedCache.feed(missileId);
        if (feed == null || !CameraLink.active()) {
            return 0.0;
        }
        double yaw = Math.toRadians(FeedGimbal.yaw(feed));
        double pitch = Math.toRadians(FeedGimbal.pitch(feed));
        Vec3 forward = new Vec3(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
        Vec3 right = new Vec3(-Math.cos(yaw), 0.0, -Math.sin(yaw));
        Vec3 want = MissileSeeker.sight(CameraLink.yaw(), CameraLink.pitch());
        double depth = Math.max(want.dot(forward), 0.05);
        double half = Math.tan(Math.toRadians(FeedGimbal.fov(feed)) / 2.0);
        double ndc = horizontal ? want.dot(right) / (depth * half * CameraTarget.ASPECT)
                : want.dot(right.cross(forward)) / (depth * half);
        return Mth.clamp(ndc, -MARKER_LIMIT, MARKER_LIMIT);
    }

    /** Mouse turn, as {@code LocalPlayer.turn} would take it: moves the stick. @return true if the TV link consumed it. */
    public static boolean steer(double yaw, double pitch) {
        if (!active()) {
            return false;
        }
        stickX += yaw / STICK_RANGE;
        stickY += pitch / STICK_RANGE;
        double len = Math.hypot(stickX, stickY);
        if (len > 1.0) {
            stickX /= len;
            stickY /= len;
        }
        return true;
    }

    private static double expo(double v) {
        return v * (1.0 - EXPO + EXPO * Math.abs(v));
    }

    private static void slewAim() {
        CameraLink.stickRoll(stickX);
        if (stickX == 0.0 && stickY == 0.0) {
            return;
        }
        double gain = MAX_SLEW / Math.max(1.0, CameraLink.zoom());
        double len = Math.hypot(stickX, stickY);
        double shaped = expo(len) / len;
        CameraLink.pan(stickX * shaped * gain, stickY * shaped * gain);
        stickX *= 1.0 - STICK_RETURN;
        stickY *= 1.0 - STICK_RETURN;
    }

    /** Keep the order inside {@link #GIMBAL_LIMIT} of the heading the client sees. */
    private static void clampToGimbal() {
        Minecraft mc = Minecraft.getInstance();
        Vec3 heading = heading(mc.level == null ? null : mc.level.getEntity(missileId));
        if (heading == null) {
            return;
        }
        Vec3 aim = MissileSeeker.sight(CameraLink.yaw(), CameraLink.pitch());
        double cos = Math.max(-1.0, Math.min(1.0, heading.dot(aim)));
        double limit = Math.toRadians(GIMBAL_LIMIT);
        if (Math.acos(cos) <= limit) {
            return;
        }
        Vec3 side = aim.subtract(heading.scale(cos));
        if (side.lengthSqr() < 1.0E-10) {
            return;
        }
        Vec3 clamped = heading.scale(Math.cos(limit)).add(side.normalize().scale(Math.sin(limit)));
        CameraLink.aim(yawOf(clamped), pitchOf(clamped));
    }

    private static Vec3 heading(Entity entity) {
        if (!(entity instanceof MissileEntity missile)) {
            return null;
        }
        Vec3 v = missile.getDeltaMovement();
        return v.lengthSqr() < 1.0E-6 ? null : v.normalize();
    }

    private static float yawOf(Vec3 dir) {
        return (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
    }

    private static float pitchOf(Vec3 dir) {
        return (float) Math.toDegrees(-Math.asin(Math.max(-1.0, Math.min(1.0, dir.y))));
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        boolean pda = PdaClient.carried();
        while (TvKeys.LINK.consumeClick()) {
            if (!pda) {
                continue;
            }
            if (missileId != 0) {
                unlink();
            } else {
                PacketDistributor.sendToServer(new TvConnectPacket());
            }
        }
        while (TvKeys.VIEW.consumeClick()) {
            if (pda) {
                full = !full;
            }
        }
        if (lostTicks > 0) {
            if (--lostTicks == 0) {
                missileId = 0;
            }
            return;
        }
        if (missileId == 0) {
            return;
        }
        // Another screen took the gimbal (a drone feed), the operator died or dropped the PDA.
        if (!pda || !mc.player.isAlive() || !CameraLink.active() || CameraLink.feedId() != missileId) {
            unlink();
            return;
        }
        linkedTicks++;
        CameraFeed feed = CameraFeedCache.feed(missileId);
        long age = feed == null ? linkedTicks : mc.level.getGameTime() - feed.gameTime();
        if (age > CameraFeed.STALE_TICKS) {
            lose();
            return;
        }
        slewAim();
        clampToGimbal();
    }

    @SubscribeEvent
    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        if (active() && Minecraft.getInstance().screen == null && event.getScrollDeltaY() != 0.0) {
            CameraLink.zoomBy(event.getScrollDeltaY());
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        missileId = 0;
        lostTicks = 0;
        stickX = 0.0;
        stickY = 0.0;
    }

}
