package com.wf.wflib.build.api;

import com.wf.wflib.work.api.WorkJob;
import net.minecraft.world.Container;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;

/** A station that moves: its drones fly from it, restock from it and come back to it. {@link WorkBases#put} while loaded. */
public interface WorkBase {

    UUID id();

    /** Where its drones start and land. */
    Vec3 pad();

    /** Materials for its jobs; takes back what its drones have left. Called on the thread that ticks the drone. */
    List<? extends Container> stores();

    /** Whether its drones help with an open construction that names no base. */
    default boolean takes(WorkJob job) {
        return false;
    }

    /** One of its drones is back aboard. Same thread as {@link #stores}. */
    void home(UUID drone);
}
