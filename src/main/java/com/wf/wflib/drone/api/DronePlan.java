package com.wf.wflib.drone.api;

import com.wf.wflib.core.api.Ground;
import com.wf.wflib.core.api.Turn;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import com.wf.wflib.geom.api.flight.FlightAttitude;
import java.util.UUID;

/**
 * A worker's answer for one drone: where to move this tick, how it is leaning to do it, which way to face, whether
 * to change state, and anything that has to happen in the world.
 *
 * @param sourceGameTime the tick the snapshot was taken on; a plan older than
 *      {@code DroneAiScheduler#MAX_PLAN_AGE} is dropped and the drone coasts instead
 * @param from where the drone was in the level then; everything else here is in the coordinates of that place
 * @param attitude the lean and throttle the flight model settled on. Carried through rather than
 *      recomputed on the world thread because it is state, not decoration: next tick's
 *      physics starts from the attitude this tick ended at
 * @param nextState the state to switch into, or null to stay put
 * @param desired guidance setpoint before the flight model; bodies with their own physics fly this
 * @param feedForward guidance reference acceleration, blocks/tick²
 */
public record DronePlan(UUID droneId, long sourceGameTime, Vec3 from, Vec3 velocity, FlightAttitude attitude,
                        float yaw, @Nullable DroneState nextState, List<DroneAction> actions,
                        Vec3 desired, Vec3 feedForward) {

    public static DronePlan of(DroneSnapshot self, Vec3 velocity, FlightAttitude attitude, float yaw,
                               @Nullable DroneState nextState, List<DroneAction> actions, Vec3 desired,
                               Vec3 feedForward) {
        return new DronePlan(self.id(), self.gameTime(), self.pos(), velocity, attitude, yaw, nextState, actions, desired,
                feedForward);
    }

    public DronePlan turned(Turn turn) {
        return turn.isNone() ? this : new DronePlan(droneId, sourceGameTime, turn.point(from), turn.direction(velocity),
                attitude.turned(turn), turn.heading(yaw), nextState,
                actions.stream().map(action -> action.mapped(turn::point)).toList(), turn.direction(desired),
                turn.direction(feedForward));
    }

    /**
     * This plan for a drone that is at {@code at} by now: directions in its present coordinates, the positions its
     * actions name as the level has them.
     */
    public DronePlan at(Ground ground, Vec3 at) {
        if (ground.flat()) {
            return this;
        }
        DronePlan here = turned(ground.view(at.x, at.z, from.x, from.z));
        return new DronePlan(droneId, sourceGameTime, here.from, here.velocity, here.attitude, here.yaw, nextState,
                here.actions.stream().map(action -> action.mapped(p -> ground.real(at, p))).toList(), here.desired,
                here.feedForward);
    }

    /**
     * @return a plan that changes nothing, used when a drone has no handler for its state.
     */
    public static DronePlan idle(DroneSnapshot self) {
        return new DronePlan(self.id(), self.gameTime(), self.pos(), Vec3.ZERO, self.attitude(), self.yaw(), null, List.of(),
                Vec3.ZERO, Vec3.ZERO);
    }
}
