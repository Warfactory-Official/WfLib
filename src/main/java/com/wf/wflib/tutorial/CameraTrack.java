package com.wf.wflib.tutorial;

import java.util.ArrayList;
import java.util.List;

/** Orbit camera over time, eased. View = {@code (yaw, pitch, zoom, focus x, y, z)}; yaw 0 looks from +Z, 90 from +X. */
public final class CameraTrack {
    public static final int YAW = 0, PITCH = 1, ZOOM = 2, FOCUS = 3, SIZE = 6;

    private record Key(int start, int end, float[] from, float[] to) {
    }

    private final float[] initial;
    private final List<Key> keys = new ArrayList<>();

    CameraTrack(float[] initial) {
        this.initial = initial;
    }

    /** NaN in {@code to} = keep. */
    void move(int start, int duration, float[] to) {
        float[] from = new float[SIZE];
        at(start, from);
        for (int i = 0; i < SIZE; i++) {
            if (Float.isNaN(to[i])) {
                to[i] = from[i];
            }
        }
        keys.add(new Key(start, start + duration, from, to));
    }

    public void at(double time, float[] out) {
        Key key = null;
        for (Key k : keys) {
            if (k.start > time) {
                break;
            }
            key = k;
        }
        if (key == null) {
            System.arraycopy(initial, 0, out, 0, SIZE);
            return;
        }
        float t = key.end <= key.start ? 1 : (float) Math.clamp((time - key.start) / (key.end - key.start), 0, 1);
        t = t * t * (3 - 2 * t);
        for (int i = 0; i < SIZE; i++) {
            out[i] = key.from[i] + (key.to[i] - key.from[i]) * t;
        }
    }
}
