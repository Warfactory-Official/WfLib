package com.wf.wflib.colony.api;

import com.wf.wflib.colony.ColonyConfig;

/** Caste stat record (pack data: {@link GlyphidCaste}) + the swarm-wide pace. */
public final class GlyphidStats {

    /** Scales the caste speed numbers into vanilla {@code MOVEMENT_SPEED} attribute units. */
    static final double MOVEMENT_SPEED_SCALE = 0.25D;

    private GlyphidStats() {
    }

    /** Multiplier on every caste's speed, on top of {@link #MOVEMENT_SPEED_SCALE}. */
    public static double pace() {
        return ColonyConfig.glyphidPace();
    }

    /**
     * One caste's numbers.
     *
     * @param speed                 before {@link #MOVEMENT_SPEED_SCALE}
     * @param thresholdMultForArmor plate unit: DT scale, see {@code GlyphidBodyPlan}
     * @param resistanceMult        DR scale, see {@code GlyphidBodyPlan}
     * @param power                 worth to an equal-strength squad split; explicit, a nuclear is worth more than its
     *                              statline
     */
    public record StatBundle(double health, double speed, double damage, float thresholdMultForArmor,
                             float resistanceMult, double power) {

        public double movementSpeed() {
            return speed * MOVEMENT_SPEED_SCALE * pace();
        }
    }
}
