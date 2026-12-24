package com.wf.wflib.colony.glyphid;

import net.minecraft.util.Mth;

/** One bug's motion state, stepped once a tick on both sides from the same inputs. */
public final class GlyphidAnimator {

    /** Gait radians per tick: cap (feet slip past it), marching on intent alone. */
    private static final double RATE_MAX = 1.6, RATE_INTENT = 0.35;
    /** Shortest stride; blocks per tick at scale 1 for the full one. */
    private static final double STRIDE_MIN = 0.35, STRIDE_SPEED = 0.2;
    private static final double STILL = 0.004;
    /** Yaw degrees per tick: dead zone, full {@link GlyphidMotion#TURN}. */
    private static final double TURN_DEAD = 1.0, TURN_FULL = 10.0;
    private static final float EASE = 0.35F, UNFOLD = 0.12F, FOLD = 0.08F;
    /** Share of the server phase error closed per tick. */
    private static final float PHASE_PULL = 0.25F;
    /** Flinch spring per tick: stiffness, damping, kick at strength 1 (peak ~1); share a limb hit passes to the body. */
    private static final float SPRING = 0.34F, DAMP = 0.55F, KICK = 0.75F, SHARED = 0.4F;
    private static final float FLINCH_MIN = -0.4F, FLINCH_MAX = 1.0F, REST = 0.01F;

    private float gait, gaitO, stride, strideO, turn, turnO, fly, flyO;
    private double rate;
    private float phaseError;
    private final float[] flinch = new float[GlyphidAnatomy.PARTS], flinchO = new float[GlyphidAnatomy.PARTS],
            flinchV = new float[GlyphidAnatomy.PARTS];
    private boolean flinching;

    /**
     * @param moved   blocks this tick at scale 1, negative = backwards
     * @param yawStep body yaw degrees this tick
     * @param intent  walking, whatever the speed
     */
    public void step(double moved, double yawStep, boolean intent, boolean airborne) {
        double speed = Math.abs(moved), wantRate = 0;
        float wantStride = 0, wantTurn = 0;
        if (!airborne) {
            if (speed > STILL) {
                double a = Math.min(1, STRIDE_MIN + (1 - STRIDE_MIN) * speed / STRIDE_SPEED);
                wantStride = (float) Math.copySign(a, moved);
                wantRate = speed * GlyphidMotion.radiansPerBlock(a);
            } else if (intent) {
                wantStride = (float) STRIDE_MIN;
            }
            if (intent) {
                wantRate = Math.max(wantRate, RATE_INTENT);
            }
            double yaw = Math.abs(yawStep);
            if (yaw > TURN_DEAD) {
                double a = Math.max(STRIDE_MIN, Math.min(1, yaw / TURN_FULL));
                wantTurn = (float) Math.copySign(a, yawStep);
                wantRate = Math.max(wantRate, yaw * Math.PI * GlyphidMotion.DUTY / (GlyphidMotion.TURN * a));
            }
        }
        rate += (Math.min(wantRate, RATE_MAX) - rate) * 0.4;
        gaitO = gait;
        gait += (float) rate;
        float pull = phaseError * PHASE_PULL;
        gait += pull;
        phaseError -= pull;
        strideO = stride;
        stride = ease(stride, wantStride);
        turnO = turn;
        turn = ease(turn, wantTurn);
        flyO = fly;
        fly = airborne ? Math.min(1, fly + UNFOLD) : Math.max(0, fly - FOLD);
        if (flinching) {
            stepFlinch();
        }
    }

    private static float ease(float from, float to) {
        float next = from + (to - from) * EASE;
        return Math.abs(next - to) < REST ? to : next;
    }

    private void stepFlinch() {
        flinching = false;
        for (int i = 0; i < flinch.length; i++) {
            flinchO[i] = flinch[i];
            flinchV[i] = (flinchV[i] - SPRING * flinch[i]) * DAMP;
            flinch[i] = Math.clamp(flinch[i] + flinchV[i], FLINCH_MIN, FLINCH_MAX);
            if (Math.abs(flinch[i]) < REST && Math.abs(flinchV[i]) < REST) {
                flinch[i] = 0;
                flinchV[i] = 0;
            }
            flinching |= flinch[i] != 0 || flinchO[i] != 0;
        }
    }

    /** @param parts {@link GlyphidAnatomy.Part#bit} mask; {@code strength} 0..1 */
    public void hit(int parts, float strength) {
        for (int i = 0; i < flinch.length; i++) {
            float k = (parts & 1 << i) != 0 ? strength : i == GlyphidAnatomy.Part.CENTER.ordinal() ? strength * SHARED : 0;
            // Velocity is damped before it moves the part.
            flinchV[i] = Math.max(flinchV[i], k * KICK / DAMP);
        }
        flinching = true;
    }

    /** Client: server's gait radians, mod 2pi. */
    public void phase(float server) {
        phaseError = Mth.wrapDegrees((server - gait) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
    }

    public float gait(float partial) {
        return Mth.lerp(partial, gaitO, gait);
    }

    public float stride(float partial) {
        return Mth.lerp(partial, strideO, stride);
    }

    public float turn(float partial) {
        return Mth.lerp(partial, turnO, turn);
    }

    /** 0 on the ground, wings folded; 1 flying. */
    public float fly(float partial) {
        return Mth.lerp(partial, flyO, fly);
    }

    public boolean flinching() {
        return flinching;
    }

    public float flinch(GlyphidAnatomy.Part part, float partial) {
        return Mth.lerp(partial, flinchO[part.ordinal()], flinch[part.ordinal()]);
    }
}
