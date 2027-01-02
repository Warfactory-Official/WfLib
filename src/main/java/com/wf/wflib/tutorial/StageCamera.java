package com.wf.wflib.tutorial;

import com.wf.wflib.tutorial.api.Tutorials;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/** Orbit view of a scene as matrices; zoom 1 = the whole scene in the picture. */
public final class StageCamera {
    private static final float FOV = (float) Math.toRadians(28);
    private static final float CLOSEST = 0.5f;

    public final Matrix4f view = new Matrix4f();
    public final Matrix4f projection = new Matrix4f();
    private final Matrix4f both = new Matrix4f();
    private final Vector4f point = new Vector4f();

    /** {@code far}: pushed out if the scene needs more. */
    public void set(float[] v, Script script, float near, float far) {
        float radius = (float) Math.sqrt(script.sizeX() * script.sizeX() + script.sizeY() * script.sizeY()
                + script.sizeZ() * script.sizeZ()) / 2;
        float distance = radius / (float) Math.sin(FOV / 2) / v[CameraTrack.ZOOM];
        double yaw = Math.toRadians(v[CameraTrack.YAW]);
        double pitch = Math.toRadians(v[CameraTrack.PITCH]);
        float fx = v[CameraTrack.FOCUS], fy = v[CameraTrack.FOCUS + 1], fz = v[CameraTrack.FOCUS + 2];
        view.setLookAt(fx + (float) (Math.sin(yaw) * Math.cos(pitch)) * distance, fy + (float) Math.sin(pitch) * distance,
                fz + (float) (Math.cos(yaw) * Math.cos(pitch)) * distance, fx, fy, fz, 0, 1, 0);
        projection.setPerspective(FOV, Tutorials.ASPECT, near, Math.max(far, distance + radius * 4));
        projection.mul(view, both);
    }

    /** Picture position 0..1, y down; false behind the camera. */
    public boolean project(float x, float y, float z, float[] out) {
        both.transform(point.set(x, y, z, 1));
        if (point.w <= CLOSEST) {
            return false;
        }
        out[0] = (point.x / point.w + 1) / 2;
        out[1] = (1 - point.y / point.w) / 2;
        return true;
    }
}
