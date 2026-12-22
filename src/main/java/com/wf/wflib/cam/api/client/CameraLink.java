package com.wf.wflib.cam.api.client;

import com.wf.wflib.cam.api.CameraMode;
import com.wf.wflib.cam.CameraControlPacket;
import com.wf.wflib.core.api.WFNetwork;

/** The client's end of one operator's control of one camera. */
public final class CameraLink {

    private static int feedId;
    private static boolean active;
    private static float yaw;
    private static float pitch;
    private static float zoom = 1.0f;
    private static CameraMode mode = CameraMode.OPTICAL;
    private static int sinceRenew;
    private static boolean dirty;
    private static double stickRoll;

    private CameraLink() {
    }

    /**
     * Take control of a feed, seeding the operator's intent from wherever the gimbal currently is so that opening a
     * screen does not swing the camera.
     */
    public static void open(int id) {
        feedId = id;
        stickRoll = 0.0;
        active = true;
        sinceRenew = CameraControlPacket.RENEW_INTERVAL;
        var feed = CameraFeedCache.feed(id);
        if (feed != null) {
            yaw = feed.yaw();
            pitch = feed.pitch();
            mode = feed.modeValue();
        }
        dirty = true;
    }

    public static void close() {
        if (!active) {
            return;
        }
        active = false;
        stickRoll = 0.0;
        WFNetwork.sendToServer(new CameraControlPacket(feedId, yaw, pitch, zoom,
                (byte) mode.ordinal(), false));
    }

    /** Roll stick deflection published by the flown round's controller, once per tick. */
    public static void stickRoll(double x) {
        stickRoll = x;
    }

    /** @return horizontal stick deflection for the feed being flown, else 0. */
    public static double stickRoll(int id) {
        return active && id == feedId ? stickRoll : 0.0;
    }

    public static boolean active() {
        return active;
    }

    public static int feedId() {
        return feedId;
    }

    public static float yaw() {
        return yaw;
    }

    public static float pitch() {
        return pitch;
    }

    public static float zoom() {
        return zoom;
    }

    public static CameraMode mode() {
        return mode;
    }

    /** Take control seeded from {@code yaw}/{@code pitch} rather than the last published gimbal. */
    public static void open(int id, float seedYaw, float seedPitch) {
        open(id);
        yaw = seedYaw;
        pitch = seedPitch;
        zoom = 1.0f;
    }

    /** Set the order outright. */
    public static void aim(float newYaw, float newPitch) {
        yaw = newYaw;
        pitch = Math.max(-90.0f, Math.min(90.0f, newPitch));
        dirty = true;
    }

    /** Pan. Pitch is clamped here as well as on the server, so the display does not show an angle it will never get. */
    public static void pan(double dYaw, double dPitch) {
        yaw = (float) (yaw + dYaw);
        pitch = (float) Math.max(-90.0, Math.min(90.0, pitch + dPitch));
        dirty = true;
    }

    /** Zoom. */
    public static void zoomBy(double steps) {
        var feed = CameraFeedCache.feed(feedId);
        float max = feed == null ? 8.0f : Math.max(1.0f, feed.maxZoom());
        zoom = (float) Math.max(1.0, Math.min(max, zoom * Math.pow(1.2, steps)));
        dirty = true;
    }

    /** Ask for the next fitted mode. */
    public static void cycleMode() {
        var feed = CameraFeedCache.feed(feedId);
        for (int i = 1; i <= CameraMode.VALUES.length; i++) {
            CameraMode candidate = CameraMode.byOrdinal(mode.ordinal() + i);
            if (feed == null || feed.fitted(candidate)) {
                mode = candidate;
                dirty = true;
                return;
            }
        }
    }

    /**
     * Send if anything moved, and otherwise keep the subscription alive. Called from the client tick.
     */
    public static void tick() {
        if (!active) {
            return;
        }
        if (!dirty && --sinceRenew > 0) {
            return;
        }
        dirty = false;
        sinceRenew = CameraControlPacket.RENEW_INTERVAL;
        WFNetwork.sendToServer(new CameraControlPacket(feedId, yaw, pitch, zoom,
                (byte) mode.ordinal(), true));
    }
}
