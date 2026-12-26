package com.wf.wflib.drone.api;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Fixed drone base; {@link StationRecord#pos} = {@link #dispatchPos}. */
public interface DroneStation extends DroneDispatcher {

    /** Building materials out, salvage in. Called on the thread that ticks the drone. */
    List<? extends Container> stores();

    /** @return null on success, else why no drone went. */
    @Nullable
    String dispatchCollection(Exchange exchange, StationRecord station);

    /** Null: none loaded with its deck at {@code pos}. */
    @Nullable
    static DroneStation at(ServerLevel level, BlockPos pos) {
        return DroneDispatchers.at(level, pos) instanceof DroneStation station ? station : null;
    }
}
