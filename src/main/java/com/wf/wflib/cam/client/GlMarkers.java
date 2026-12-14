package com.wf.wflib.cam.client;

import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.KHRDebug;

/** KHR_debug groups: name feed work in apitrace / RenderDoc captures. No-op without the extension (macOS). */
public final class GlMarkers {

    private static final StringBuilder NAME = new StringBuilder(64);

    private static Boolean available;

    private GlMarkers() {
    }

    /** Render thread only: names are built in one shared buffer, and not at all without the extension. */
    public static void push(String name) {
        if (available()) {
            KHRDebug.glPushDebugGroup(KHRDebug.GL_DEBUG_SOURCE_APPLICATION, 0, name);
        }
    }

    public static void push(String prefix, long n, String suffix) {
        if (available()) {
            NAME.setLength(0);
            KHRDebug.glPushDebugGroup(KHRDebug.GL_DEBUG_SOURCE_APPLICATION, 0,
                    NAME.append(prefix).append(n).append(suffix));
        }
    }

    public static void push(String prefix, String tail) {
        if (available()) {
            NAME.setLength(0);
            KHRDebug.glPushDebugGroup(KHRDebug.GL_DEBUG_SOURCE_APPLICATION, 0, NAME.append(prefix).append(tail));
        }
    }

    public static void pop() {
        if (available()) {
            KHRDebug.glPopDebugGroup();
        }
    }

    private static boolean available() {
        if (available == null) {
            available = GL.getCapabilities().GL_KHR_debug;
        }
        return available;
    }
}
