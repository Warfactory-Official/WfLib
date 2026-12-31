package com.wf.wflib.core.api;

import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

/**
 * An entity that may be joined to others: all of them go over an edge of the ground in one tick, once the middle of the
 * whole is past it. Its type belongs in {@code spacecore:seam/crosses_edges_itself}.
 */
public interface EdgeConvoy extends EdgeCrosser {

    /** What carries or pulls this one; null: it leads; itself: it is held where it is and stays. Server. */
    @Nullable
    Entity crossesWith();
}
