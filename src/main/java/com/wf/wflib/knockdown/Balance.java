package com.wf.wflib.knockdown;

/**
 * Rigid upright body pivoting at the feet: topple ratio = angular impulse / the one that lifts the centre of mass over
 * the edge of the feet.
 */
final class Balance {

    static final double MASS = 80.0;
    static final double STAGGER = 0.6, FALL = 1.0;
    /** Unbraced, startled body against the rigid ideal; sized so .50 BMG stopped by a plate at 400 m/s floors, 7.62x51 at the muzzle does not stagger. */
    static final double GAIN = 2.0;
    /** Half support length, m. */
    static final double STANDING_BASE = 0.15, LOW_BASE = 0.3;
    /** Blast push (blocks/tick) that floors. */
    static final double BLAST_FALL = 0.35;
    /** Speed a ramming body forces on a standing one, m/s, that floors; below {@link #STAGGER} of it they step along. */
    static final double RAM_FALL = 2.0;
    static final double AIRBORNE = 1.5;
    private static final double GRAVITY = 9.81;
    private static final double RECOVERY = 0.95;

    /** Off-balance left over from earlier hits; hits under {@link #STAGGER} never add to it. */
    private double carried;

    /** Angular impulse, N m s, that topples a body {@code height} tall on a support {@code base}. */
    static double capacity(double height, double base) {
        double centre = height * 0.5;
        double rise = Math.sqrt(centre * centre + base * base) - centre;
        return Math.sqrt(2.0 * MASS * GRAVITY * rise * MASS * height * height / 3.0);
    }

    /** One tick's topple ratio in, load to judge out. */
    double take(double ratio) {
        double load = carried + ratio;
        carried = carried * RECOVERY + Math.max(0.0, ratio - STAGGER);
        return load;
    }

    boolean steady() {
        return carried < 0.01;
    }
}
