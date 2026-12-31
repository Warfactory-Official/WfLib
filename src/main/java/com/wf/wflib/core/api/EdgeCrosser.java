package com.wf.wflib.core.api;

/**
 * An entity that keeps positions or directions besides its own position, motion and yaw. Told on both sides, after those
 * three have been turned, each time it is moved over an edge of the ground.
 */
public interface EdgeCrosser {

    /** @param turn from the coordinates it was in to those it is in now */
    void crossed(Turn turn);
}
