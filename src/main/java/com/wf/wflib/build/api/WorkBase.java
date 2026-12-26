package com.wf.wflib.build.api;

import com.wf.wflib.drone.api.DroneEntity;
import com.wf.wflib.work.api.WorkAssignment;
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

    /** Of the drone flying in {@code lane}, 1..{@link WorkAssignment#LANES}. */
    default Vec3 pad(int lane) {
        return pad();
    }

    /** Materials for its jobs; takes back what its drones have left. Called on the thread that ticks the drone. */
    List<? extends Container> stores();

    /** Whether its drones help with an open construction that names no base. */
    default boolean takes(WorkJob job) {
        return false;
    }

    /** One of its drones is back aboard. Same thread as {@link #stores}. */
    void home(UUID drone);

    /** {@link #home(UUID)} of a drone about to be discarded, already unloaded. */
    default void home(DroneEntity drone) {
        home(drone.getUUID());
    }
}
