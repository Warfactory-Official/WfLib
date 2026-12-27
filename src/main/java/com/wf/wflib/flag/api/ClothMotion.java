package com.wf.wflib.flag.api;

import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Closed-form cloth: rigid vertical columns along the top edge, heading = streaming direction + travelling wave.
 * Pole frame: +Y up the pole, cloth along +X at yaw 0. Client only, one per flag.
 */
public final class ClothMotion {
    /** Joints of {@code models/effect/flag.glb}. */
    public static final int COLUMNS = 13;
    /** Pole length / cloth height. */
    public static final float POLE = 2.3f;
    /** Bare pole below the cloth / cloth height: limit of the sag. */
    private static final float CLEAR = 1.2f;
    /** Blocks per tick at which the cloth is half taut. */
    private static final float HALF_WIND = 0.15f;
    private static final float WAVES = 7.8f;

    private float taut;
    private float tautO;
    private float yaw;
    private float yawO;
    private float phase;
    private float phaseO;
    private final Quaternionf turn = new Quaternionf();

    /** @param wind apparent, pole frame, blocks per tick */
    public void tick(Vector3f wind, boolean still) {
        tautO = taut;
        yawO = yaw;
        phaseO = phase;
        float speed = (float) Math.sqrt(wind.x * wind.x + wind.z * wind.z);
        float target = still ? 0 : speed / (speed + HALF_WIND);
        taut += (target - taut) * 0.15f;
        if (still) {
            return;
        }
        if (speed > 1e-4f) {
            float turnBy = Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-wind.z, wind.x) - yaw));
            yaw += (float) Math.toRadians(turnBy) * (0.05f + 0.3f * taut);
        }
        phase += 0.05f + 0.9f * taut;
    }

    public float taut() {
        return taut;
    }

    public float yaw() {
        return yaw;
    }

    /** Columns into {@code state} (translation 3, rotation 4, scale 3 per node) from node {@code first}. */
    public void write(float partialTick, float width, float height, float[] state, int first, int stride) {
        write(Mth.lerp(partialTick, tautO, taut), Mth.lerp(partialTick, yawO, yaw), Mth.lerp(partialTick, phaseO, phase),
                width, height, state, first, stride, turn);
    }

    /**
     * Cloth on a pole that never moves, from the clock alone.
     *
     * @param seed offsets the wave between neighbours
     * @param heading streaming direction, pole frame, radians
     */
    public static void writeStill(long gameTime, float partialTick, int seed, float heading, float width, float height,
                                  float[] state, int first, int stride) {
        double time = Breeze.time(gameTime, partialTick, seed);
        float gust = (float) (0.3 + 0.12 * Math.sin(time * 0.013) + 0.06 * Math.sin(time * 0.041));
        write(gust, heading, Breeze.phase(time, 0.28), width, height, state, first, stride, new Quaternionf());
    }

    private static void write(float t, float heading, float f, float width, float height, float[] state, int first,
                              int stride, Quaternionf turn) {
        float loose = 1 - t;
        float sag = Math.min((float) Math.toRadians(80) * loose * (float) Math.sqrt(loose),
                (float) Math.asin(Math.min(1, CLEAR * height / width)));
        float swing = 0.45f + 0.35f * loose;
        float step = width / (COLUMNS - 1);
        float x = 0;
        float y = POLE * height;
        float z = 0;
        for (int i = 0; i < COLUMNS; i++) {
            float s = i / (float) (COLUMNS - 1);
            float grip = Math.min(1, s * 3);
            float wave = swing * grip * (Mth.sin(WAVES * s - f) + 0.35f * Mth.sin(2.3f * WAVES * s - 1.7f * f + 1));
            float down = sag * grip;
            float angle = heading + wave;
            if (i > 0) {
                x += step * Mth.cos(down) * Mth.cos(angle);
                y -= step * Mth.sin(down);
                z -= step * Mth.cos(down) * Mth.sin(angle);
            }
            turn.rotationY(angle).rotateZ(-0.25f * down).rotateX(0.18f * grip * Mth.sin(WAVES * s - f + 1.2f));
            int at = (first + i) * stride;
            state[at] = x;
            state[at + 1] = y;
            state[at + 2] = z;
            state[at + 3] = turn.x;
            state[at + 4] = turn.y;
            state[at + 5] = turn.z;
            state[at + 6] = turn.w;
            state[at + 7] = 1;
            state[at + 8] = height;
            state[at + 9] = 1;
        }
    }
}
