package com.wf.wflib.recoil.api;

import java.util.List;

/**
 * One weapon's recoil shape. {@code pitch} / {@code yaw}: per-shot offset curves, deg, before the shot's factors.
 * {@code recoveryDelay} s, {@code recoveryRate} 1/s: decay of the accumulated camera offset after the last shot.
 * {@code wander}: yaw draws smooth-interpolated over this many shots (<= 1 independent). {@code pullFraction}: share of
 * the camera offset the recovery returns. {@code drift}: settled yaw deg added per shot index ({@code time} = shot index,
 * piecewise-linear, last held; empty => none); the camera eases into it over the pitch curve, the weapon leads at once.
 */
public record RecoilProfile(List<CurveKey> pitch, List<CurveKey> yaw, float recoveryDelay, float recoveryRate,
                            float wander, float pullFraction, Flip flip, List<CurveKey> drift) {
    public RecoilProfile {
        if (pitch.isEmpty() || yaw.isEmpty()) {
            throw new IllegalArgumentException("recoil curve without keys");
        }
        pitch = List.copyOf(pitch);
        yaw = List.copyOf(yaw);
        drift = List.copyOf(drift);
    }

    /** time s; offset deg drawn uniformly from {@code [min, max]}. */
    public record CurveKey(float time, float min, float max) {
    }

    /**
     * Weapon-only muzzle flip per shot, added to the weapon's lead (camera untouched): {@code pitch} deg up x
     * {@code shape(t)} (unit gain keys, min = max; last held); {@code yaw} deg signed by the shot's yaw draw. Same
     * factors as the camera kick.
     */
    public record Flip(float pitch, float yaw, List<CurveKey> shape) {
        public static final Flip NONE = new Flip(0, 0, List.of(new CurveKey(0, 0, 0)));

        public Flip {
            if (shape.isEmpty()) {
                throw new IllegalArgumentException("flip shape without keys");
            }
            shape = List.copyOf(shape);
        }
    }
}
