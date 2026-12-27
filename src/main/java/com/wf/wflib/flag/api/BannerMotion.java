package com.wf.wflib.flag.api;

import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Cloth hung by its top edge: damped pendulum, columns of {@link ClothMotion#COLUMNS}. Frame: +Y up, +Z out of the picture. Client only. */
public final class BannerMotion {
    /** Blocks per tick -> share of gravity. */
    private static final float DRAG = 1.5f;
    private static final float SPRING = 0.12f;
    private static final float DAMPING = 0.85f;
    private static final float MAX_PITCH = 1.55f;
    private static final float MAX_ROLL = 0.45f;

    private float pitch;
    private float pitchO;
    private float pitchSpeed;
    private float roll;
    private float rollO;
    private float rollSpeed;
    private float flutter;
    private float phase;
    private float phaseO;
    /** +X -> -Y, +Y -> -X, +Z -> -Z. */
    private static final Quaternionf HOIST_UP = new Quaternionf((float) Math.sqrt(0.5), (float) -Math.sqrt(0.5), 0, 0);

    private final Quaternionf turn = new Quaternionf();

    /**
     * @param down world down, banner frame
     * @param wind apparent, banner frame, blocks per tick
     * @param room free height below the top edge / cloth height, <= 1; less => trails backwards over the ground
     */
    public void tick(Vector3f down, Vector3f wind, float room) {
        pitchO = pitch;
        rollO = roll;
        phaseO = phase;
        Vector3f pull = new Vector3f(wind).mul(DRAG).add(down);
        float lift = Math.max(-pull.y, 0.05f);
        float wanted = Mth.clamp((float) Math.atan2(-pull.z, lift), -MAX_PITCH, MAX_PITCH);
        float folded = Math.min((float) Math.acos(Mth.clamp(room, 0, 1)), MAX_PITCH);
        pitchSpeed = (pitchSpeed + (wanted - pitch) * SPRING) * DAMPING;
        pitch += pitchSpeed;
        if (Math.abs(pitch) < folded) {
            pitch = folded;
            pitchSpeed = 0;
        }
        rollSpeed = (rollSpeed + (Mth.clamp((float) Math.atan2(pull.x, lift), -MAX_ROLL, MAX_ROLL) - roll) * SPRING) * DAMPING;
        roll += rollSpeed;
        float speed = wind.length();
        flutter += ((room < 1 ? 0 : 0.03f + 0.15f * speed / (speed + 0.3f)) - flutter) * 0.2f;
        phase += 0.12f + 0.8f * speed;
    }

    public float pitch() {
        return pitch;
    }

    /**
     * As {@link ClothMotion#write}; top edge centred on the origin.
     *
     * @param turned hung by the hoist: the picture's left edge on top, its top edge to the viewer's left (seen from behind)
     */
    public void write(float partialTick, float width, float height, boolean turned, float[] state, int first, int stride) {
        write(Mth.lerp(partialTick, pitchO, pitch), Mth.lerp(partialTick, rollO, roll), flutter,
                Mth.lerp(partialTick, phaseO, phase), width, height, turned, state, first, stride, turn);
    }

    /** Banner that never moves, from the clock alone. */
    public static void writeStill(long gameTime, float partialTick, int seed, float width, float height, boolean turned,
                                  float[] state, int first, int stride) {
        double time = Breeze.time(gameTime, partialTick, seed);
        // Never behind the edge it hangs from: a wall may be there.
        float pitch = (float) (-0.05 - 0.03 * Math.sin(time * 0.037));
        write(pitch, (float) (0.012 * Math.sin(time * 0.023)), 0.04f, Breeze.phase(time, 0.12), width, height, turned, state,
                first, stride, new Quaternionf());
    }

    private static void write(float p, float r, float flutter, float f, float width, float height, boolean turned,
                              float[] state, int first, int stride, Quaternionf turn) {
        Vector3f at = new Vector3f(turned ? -height / 2 : -width / 2, 0, 0);
        Vector3f step = new Vector3f();
        float length = width / (ClothMotion.COLUMNS - 1);
        for (int i = 0; i < ClothMotion.COLUMNS; i++) {
            float s = i / (float) (ClothMotion.COLUMNS - 1);
            turn.rotationZ(r).rotateX(p + flutter * (turned ? s * 2 : 1) * Mth.sin(5 * s - f));
            if (turned) {
                turn.mul(HOIST_UP);
            }
            if (i > 0) {
                at.add(turned ? turn.transform(step.set(length, 0, 0)) : step.set(length, 0, 0));
            }
            int node = (first + i) * stride;
            state[node] = at.x;
            state[node + 1] = at.y;
            state[node + 2] = at.z;
            state[node + 3] = turn.x;
            state[node + 4] = turn.y;
            state[node + 5] = turn.z;
            state[node + 6] = turn.w;
            state[node + 7] = 1;
            state[node + 8] = height;
            state[node + 9] = 1;
        }
    }
}
