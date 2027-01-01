package com.wf.wflib.orbital.api;

import net.minecraft.world.phys.Vec3;

/** Client motion of a body on a synced velocity: dead reckoning, corrected towards the last server position. */
public final class SatReckoning {

    /** One tick of packet jitter = 10 blocks at LEO speed: over vanilla's 3 steps it shows as a speed wobble. */
    private static final int CORRECTION_TICKS = 20;

    private Vec3 target = Vec3.ZERO;
    private int steps;

    /** A server position arrived. */
    public void correct(double x, double y, double z) {
        this.target = new Vec3(x, y, z);
        this.steps = CORRECTION_TICKS;
    }

    /** One client tick from {@code from}. */
    public Vec3 step(Vec3 from, Vec3 velocity) {
        Vec3 next = from.add(velocity);
        if (this.steps > 0) {
            this.target = this.target.add(velocity);
            next = next.add(this.target.subtract(next).scale(1.0 / this.steps--));
        }
        return next;
    }
}
