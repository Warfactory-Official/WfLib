package com.wf.wflib.core.api;

import net.minecraft.world.entity.Entity;
import org.joml.Quaterniondc;

import java.util.List;

/** A vehicle that goes between a planet and space with all that is joined to it, in one tick. */
public interface SpaceCrosser {

    /** false: flown from the ground, stays in the planet's level at any height. Asked of what a player rides. Server. */
    boolean crossesToSpace();

    /** All that goes, this one included; each is a {@link SpaceCrosser}, what carries comes before what it carries; empty: it stays. Server. */
    List<? extends Entity> crossesSpaceWith();

    /**
     * Turns whatever has a direction, attitude included, but the motion. Just before it leaves, and with the inverse if
     * it was refused. Server.
     *
     * @param turn from the axes it was in to those it goes to
     */
    void turnForSpace(Quaterniondc turn);
}
