package com.wf.wflib.drone.api;

import java.util.function.UnaryOperator;
import com.wf.wflib.missile.api.WFEventType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** A world change the brain decided on but is not allowed to perform itself. */
public sealed interface DroneAction {

    default DroneAction mapped(UnaryOperator<Vec3> positions) {
        return switch (this) {
            case DropCargo drop -> new DropCargo(positions.apply(drop.at()));
            case DropPayload drop -> new DropPayload(positions.apply(drop.aim()));
            case LayMine lay -> new LayMine(positions.apply(lay.aim()));
            case Retarget retarget -> new Retarget(positions.apply(retarget.destination()));
            case PickUpCargo pick -> new PickUpCargo(positions.apply(pick.at()));
            case FinishWork work -> new FinishWork(BlockPos.containing(positions.apply(Vec3.atCenterOf(work.at()))));
            case CompleteMission ignored -> this;
            case AdvanceLeg ignored -> this;
            case AdvanceTask ignored -> this;
            case AbortProgram ignored -> this;
            case ExchangeSupplies ignored -> this;
            case Log ignored -> this;
        };
    }

    /**
     * Release the slung crate so it falls to the ground at {@code at}.
     */
    record DropCargo(Vec3 at) implements DroneAction {
    }

    /**
     * Pickle the explosive payload.
     *
     * @param aim the point the release was solved for, for telemetry
     */
    record DropPayload(Vec3 aim) implements DroneAction {
    }

    /**
     * Put one mine out of the rack down.
     *
     * @param aim where this one was meant to land, for telemetry
     */
    record LayMine(Vec3 aim) implements DroneAction {
    }

    /**
     * The mission is over: clear the destination so the drone stays parked.
     */
    record CompleteMission(String reason) implements DroneAction {
    }

    /**
     * Fly somewhere else instead (battery abort, retasking).
     */
    record Retarget(Vec3 destination) implements DroneAction {
    }

    /**
     * Pick up a crate lying at {@code at}. The collecting half of a handshake.
     */
    record PickUpCargo(Vec3 at) implements DroneAction {
    }

    /**
     * This staging waypoint has been reached; move on to the next one, or to the real destination if that was the
     * last.
     */
    record AdvanceLeg() implements DroneAction {
    }

    /** This step of the program is done; move on to the next one and take its destination. */
    record AdvanceTask() implements DroneAction {
    }

    /** Abandon everything still queued. */
    record AbortProgram(String reason) implements DroneAction {
    }

    /** The drone is on station over the block it claimed and has stopped moving: do the work. */
    record FinishWork(BlockPos at) implements DroneAction {
    }

    /** The drone is on station over its supply station: move items, whichever way this job moves them. */
    record ExchangeSupplies() implements DroneAction {
    }

    /** Append an entry to this drone's telemetry timeline. */
    record Log(WFEventType type, String detail) implements DroneAction {
    }
}
