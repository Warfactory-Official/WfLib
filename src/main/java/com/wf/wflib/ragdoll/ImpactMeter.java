package com.wf.wflib.ragdoll;

import java.util.ArrayDeque;

/** Speed lost against the world, charged as the fall that ends at it. A landing spreads over ticks as the body folds => fastest of the window - now, at its peak. */
final class ImpactMeter {

    private static final double G2 = 2 * 9.81;
    /** Vanilla's 3 free blocks. */
    private static final double SAFE = Math.sqrt(G2 * 3.0);
    private static final int WINDOW = 6;

    private final ArrayDeque<Double> speeds = new ArrayDeque<>();
    private double peak;
    private int deaf;

    /** A push from outside is no impact; a landing already seen still counts. */
    void pushed() {
        speeds.clear();
    }

    /** The landing under way was charged elsewhere. */
    void charged() {
        clear();
        deaf = 2 * WINDOW;
    }

    void clear() {
        speeds.clear();
        peak = 0;
    }

    /** @param v centre of mass velocity after the tick; @return equivalent fall, blocks, once its peak has passed; else 0 */
    double take(double[] v) {
        if (deaf > 0) {
            deaf--;
            return 0;
        }
        double speed = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        double lost = 0;
        for (double s : speeds) {
            lost = Math.max(lost, s - speed);
        }
        speeds.addLast(speed);
        if (speeds.size() > WINDOW) {
            speeds.removeFirst();
        }
        if (lost > SAFE && lost > peak) {
            peak = lost;
            return 0;
        }
        if (peak == 0) {
            return 0;
        }
        double height = peak * peak / G2;
        peak = 0;
        speeds.clear();
        return height;
    }
}
