package com.wf.wflib.flag.api;

import org.joml.Vector3f;

/** Wind of still air, the same everywhere in a level. */
public final class Breeze {
    /** Blocks per tick. */
    private static final double SPEED = 0.05;
    private static final double TURN = 0.0005;
    /** Common period of the cloth waves (factors 1 and 1.7). */
    private static final double PERIOD = 20 * Math.PI;

    private Breeze() {
    }

    /** World frame, blocks per tick. */
    public static Vector3f at(double gameTime) {
        double turn = gameTime * TURN % (2 * Math.PI);
        return new Vector3f((float) (SPEED * Math.cos(turn)), 0, (float) (SPEED * Math.sin(turn)));
    }

    static double time(long gameTime, float partialTick, int seed) {
        return gameTime + (double) partialTick + (seed & 1023);
    }

    static float phase(double time, double rate) {
        return (float) (time * rate % PERIOD);
    }
}
