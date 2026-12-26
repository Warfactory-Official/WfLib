package com.wf.wflib.drone.api;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * Remote mission source: PDA dispatch -> nearest permitted dispatcher ({@link DroneDispatchers}). Server side;
 * {@link DroneDispatchers#add} while loaded.
 */
public interface DroneDispatcher {

    BlockPos dispatchPos();

    /** Owning side; null = unclaimed. {@link DroneDispatchers#permits}. */
    @Nullable
    UUID side();

    /** Kinds {@link #dispatch} would accept now, display order. */
    List<DroneTask.Kind> offers();

    /** One-step program {@code kind} at {@code at}; {@code kind} outside {@link #offers} => refusal. */
    DroneMission.Result dispatch(ServerPlayer by, DroneTask.Kind kind, Vec3 at);

    /** Several steps; default = one-step programs only. */
    default DroneMission.Result dispatch(ServerPlayer by, DroneProgram program) {
        DroneTask only = program.tasks().size() == 1 ? program.tasks().getFirst() : null;
        if (only == null || only.at() == null) {
            return new DroneMission.Result(List.of(), 0, "this dispatcher flies single steps only");
        }
        return dispatch(by, only.kind(), only.at());
    }

    /** @param mode {@link ExchangeMode#DIRECT} or {@link ExchangeMode#INDIRECT}; default = direct only */
    default DroneMission.Result dispatch(ServerPlayer by, DroneProgram program, ExchangeMode mode) {
        return mode == ExchangeMode.DIRECT ? dispatch(by, program)
                : new DroneMission.Result(List.of(), 0, "this dispatcher flies direct only");
    }
}
