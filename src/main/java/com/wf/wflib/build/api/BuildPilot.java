package com.wf.wflib.build.api;

import com.wf.wflib.core.api.Ground;
import com.wf.wflib.missile.api.WFEventType;
import com.wf.wflib.compat.api.TerritoryVerdict;
import com.wf.wflib.drone.api.DroneEntity;
import com.wf.wflib.drone.api.StationRecord;
import com.wf.wflib.drone.api.StationData;
import com.wf.wflib.drone.api.StationRole;
import com.wf.wflib.drone.api.TerrainSampler;
import com.wf.wflib.work.api.WorkAssignment;
import com.wf.wflib.work.api.WorkJob;
import com.wf.wflib.work.api.WorkOrder;
import com.wf.wflib.work.api.WorkQueue;
import com.wf.wflib.work.api.WorkData;
import com.wf.wflib.work.api.WorkStatus;
import it.unimi.dsi.fastutil.ints.Int2BooleanMap;
import it.unimi.dsi.fastutil.ints.Int2BooleanOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntPredicate;
import com.wf.wflib.drone.api.DroneState;

public final class BuildPilot {

    /** Resupply look-ahead into the pending queue, deciding what to load. */
    private static final int SHOPPING_HORIZON = 512;
    /** Of each item, a base's drone takes a trip. */
    private static final int BASE_LOAD = 32;
    /** A base's drone works from above whatever stands over the order. */
    private static final double CLEARANCE = 2;

    private BuildPilot() {
    }

    /** Called once per tick, per drone on a job. */
    public static void advance(ServerLevel level, DroneEntity drone) {
        WorkAssignment work = drone.orders().assignment();
        if (work == null) {
            return;
        }
        WorkJob job = WorkData.get(level).byId(work.jobId());
        if (job == null || job.over()) {
            standDown(level, drone, job == null ? "job is gone" : "job finished");
            return;
        }
        if (!worksJobs(drone.flight().getDroneState())) {
            standDown(level, drone, "off the job: " + drone.flight().getDroneState());
            return;
        }
        boolean open = job.workable();
        if (open != work.siteOpen()) {
            work = work.withSiteOpen(open);
            drone.orders().setAssignment(work);
        }
        if (!open) {
            // abandon() is free: the order wasn't at fault, the ground changed under it.
            standDown(level, drone, "standing down: " + job.suspended());
            return;
        }
        if (work.hasOrder()) {
            WorkQueue.Claim claim = job.queue().claimOf(work.orderId());
            if (claim != null && claim.worker().equals(drone.getUUID())) {
                if (drone.orders().base() != null) {
                    // The deck of a bridge may be laid over its piers meanwhile.
                    drone.orders().setAssignment(work.withClear(above(level, work.order())));
                }
                return;
            }
            clearOrder(drone);
        } else if (work.hasStation()) {
            return;
        }
        assign(level, drone, job);
    }

    private static void assign(ServerLevel level, DroneEntity drone, WorkJob job) {
        boolean building = job.kind().equals(BuildJobs.CONSTRUCT);
        if (!building && drone.hold().cargoFull()) {
            // Delivering what's held beats holding out for more.
            sendToStation(level, drone, job, "cargo full");
            return;
        }
        Vec3 from = Ground.of(level).seen(Vec3.atCenterOf(job.centre()), drone.position());
        // Nearest first regardless => two drones, each with what the other lacks, claim and release until flat.
        WorkOrder order = building ? job.queue().claim(drone.getUUID(), from, drone.flight().getCruiseSpeed(),
                level.getGameTime(), carried(level, drone, job)) : null;
        if (order == null) {
            order = job.queue().claim(drone.getUUID(), from, drone.flight().getCruiseSpeed(),
                    level.getGameTime());
        }
        if (order == null) {
            if (job.queue().finished()) {
                WorkJob next = drone.orders().base() == null ? null : WorkBases.next(level, drone.orders().base());
                if (next != null) {
                    drone.orders().setAssignment(BuildJobs.joining(next.id(), level));
                    return;
                }
                detach(drone, "nothing left to do");
                return;
            }
            sendToStation(level, drone, job, "waiting for the next layer");
            return;
        }
        if (building) {
            BlockState state = stateFor(level, job, order.data());
            Item item = state == null ? null : WorkPlan.itemFor(state);
            if (item == null) {
                job.queue().release(drone.getUUID(), order.id(), true);
                return;
            }
            if (drone.hold().count(item) < WorkPlan.costOf(state)) {
                job.queue().release(drone.getUUID(), order.id(), false);
                sendToStation(level, drone, job, "out of " + item.getDescription().getString());
                return;
            }
        }
        drone.orders().setAssignment(drone.orders().assignment().withOrder(order.at(), order.id(), order.data())
                .withStation(null).withClear(drone.orders().base() == null ? Double.NEGATIVE_INFINITY : above(level, order.at())));
        drone.route().setDestination(Vec3.atCenterOf(order.at()));
    }

    private static IntPredicate carried(ServerLevel level, DroneEntity drone, WorkJob job) {
        Int2BooleanMap known = new Int2BooleanOpenHashMap();
        return data -> known.computeIfAbsent(data, kind -> {
            BlockState state = stateFor(level, job, kind);
            Item item = state == null ? null : WorkPlan.itemFor(state);
            return item != null && drone.hold().count(item) >= WorkPlan.costOf(state);
        });
    }

    private static double above(ServerLevel level, BlockPos at) {
        return TerrainSampler.groundY(level, at.getX(), at.getZ(), at.getY()) + CLEARANCE;
    }

    private static void sendToStation(ServerLevel level, DroneEntity drone, WorkJob job, String why) {
        Vec3 station = stationFor(level, drone, job);
        if (station == null) {
            detach(drone, why + ", and no station to go to");
            return;
        }
        drone.orders().setAssignment(drone.orders().assignment().withOrder(null, -1, 0).withStation(station));
        drone.route().setDestination(station);
        drone.recordEvent(WFEventType.EXFIL, why + ", heading for the station");
    }

    /** Named station first, else the nearest of the right role. */
    @Nullable
    private static Vec3 stationFor(ServerLevel level, DroneEntity drone, WorkJob job) {
        WorkBase base = WorkBases.get(drone.orders().base());
        if (base != null) {
            return base.pad(drone.orders().lane());
        }
        StationData stations = StationData.get(level);
        String named = BuildJobs.stationOf(job);
        if (named != null) {
            StationRecord record = stations.byCode(named);
            if (record != null && record.dimension().equals(level.dimension())) {
                return record.launchPoint();
            }
        }
        StationRole wanted = job.kind().equals(BuildJobs.CONSTRUCT)
                ? StationRole.MATERIALS : StationRole.DEPOT;
        var candidates = stations.withRole(level, BlockPos.containing(drone.position()), wanted);
        return candidates.isEmpty() ? null : candidates.get(0).launchPoint();
    }

    public static void finish(ServerLevel level, DroneEntity drone, BlockPos at) {
        WorkAssignment work = drone.orders().assignment();
        if (work == null || !work.hasOrder() || !work.order().equals(at)) {
            return;
        }
        WorkJob job = WorkData.get(level).byId(work.jobId());
        if (job == null) {
            detach(drone, "job is gone");
            return;
        }
        WorkQueue.Claim claim = job.queue().claimOf(work.orderId());
        if (claim == null || !claim.worker().equals(drone.getUUID())) {
            clearOrder(drone);
            return;
        }
        TerritoryVerdict verdict = SiteRules.mayTouch(level, BuildJobs.factionOf(job), at);
        if (!verdict.allowed()) {
            job.queue().release(drone.getUUID(), work.orderId(), false);
            if (job.suspend(verdict.reason())) {
                drone.recordEvent(WFEventType.MISSION_COMPLETE, "stood down: " + verdict.reason());
            }
            clearOrder(drone);
            return;
        }

        boolean done;
        if (job.kind().equals(BuildJobs.CONSTRUCT)) {
            BlockState state = stateFor(level, job, work.data());
            done = state != null && drone.hold().placeFromCargo(level, at, state);
        } else {
            done = drone.hold().breakIntoCargo(level, at);
        }
        if (done) {
            job.queue().complete(drone.getUUID(), work.orderId());
        } else {
            job.queue().release(drone.getUUID(), work.orderId(), true);
        }
        clearOrder(drone);
        // The planner samples before the drone's next tick; an empty assignment => EXFIL.
        advance(level, drone);
    }

    public static void exchange(ServerLevel level, DroneEntity drone) {
        WorkAssignment work = drone.orders().assignment();
        if (work == null || !work.hasStation()) {
            return;
        }
        WorkJob job = WorkData.get(level).byId(work.jobId());
        if (job == null) {
            detach(drone, "job is gone");
            return;
        }
        int moved;
        Map<Item, Integer> wanted = shoppingList(level, job);
        if (job.kind().equals(BuildJobs.CONSTRUCT)) {
            WorkBase base = WorkBases.get(drone.orders().base());
            moved = base != null ? drone.hold().loadFrom(base.stores(), wanted.keySet(), BASE_LOAD)
                    : drone.hold().loadFromStation(level, work.station(), wanted.keySet());
            drone.recordEvent(WFEventType.CARGO_PICKUP, "loaded " + moved + " item(s)");
        } else {
            WorkBase base = WorkBases.get(drone.orders().base());
            moved = base != null ? drone.hold().handOver(base.stores())
                    : drone.hold().unloadToStation(level, work.station());
            drone.recordEvent(WFEventType.CARGO_DROP, "handed over " + moved + " item(s)");
        }
        drone.orders().setAssignment(work.withStation(null));
        if (moved == 0 && job.kind().equals(BuildJobs.CONSTRUCT)
                && wanted.entrySet().stream().noneMatch(e -> drone.hold().count(e.getKey()) >= e.getValue())) {
            detach(drone, "the supplier has nothing this job needs");
            return;
        }
        advance(level, drone);
    }

    /** To the fewest one block takes. Order = queue order, not frequency: that's what's coming up next. */
    static Map<Item, Integer> shoppingList(ServerLevel level, WorkJob job) {
        Map<Item, Integer> wanted = new LinkedHashMap<>();
        if (!job.kind().equals(BuildJobs.CONSTRUCT)) {
            return wanted;
        }
        WorkQueue queue = job.queue();
        int looked = 0;
        for (int id = queue.first(); id < queue.size() && looked < SHOPPING_HORIZON; id++) {
            if (queue.statusOf(id) != WorkStatus.PENDING) {
                continue;
            }
            looked++;
            BlockState state = stateFor(level, job, queue.order(id).data());
            Item item = state == null ? null : WorkPlan.itemFor(state);
            if (item != null) {
                wanted.merge(item, WorkPlan.costOf(state), Math::min);
            }
        }
        return wanted;
    }

    /** Null: blueprint no longer readable. */
    @Nullable
    private static BlockState stateFor(ServerLevel level, WorkJob job, int paletteIndex) {
        BlockState placed = BuildJobs.placed(level, job, paletteIndex);
        if (placed != null) {
            return placed;
        }
        String name = BuildJobs.blueprintOf(job);
        if (name == null) {
            return null;
        }
        try {
            List<BlockState> palette = BlueprintLibrary.palette(level.getServer(), name);
            return paletteIndex > 0 && paletteIndex < palette.size()
                    ? palette.get(paletteIndex).rotate(BuildJobs.turnOf(job)) : null;
        } catch (BlueprintFormat.BlueprintException e) {
            return null;
        }
    }

    private static void clearOrder(DroneEntity drone) {
        WorkAssignment work = drone.orders().assignment();
        if (work != null) {
            drone.orders().setAssignment(work.withOrder(null, -1, 0));
        }
    }

    /** False: headed home, landed, or falling. IDLE: not yet off the pad. */
    private static boolean worksJobs(DroneState state) {
        return switch (state) {
            case IDLE, TAKEOFF, MUSTER, TRANSIT, WORK, SUPPLY -> true;
            default -> false;
        };
    }

    /** Off the job; abandon() is unpenalised. */
    static void standDown(ServerLevel level, DroneEntity drone, String why) {
        WorkJob job = drone.orders().assignment() == null ? null
                : WorkData.get(level).byId(drone.orders().assignment().jobId());
        if (job != null) {
            job.queue().abandon(drone.getUUID());
        }
        drone.orders().setAssignment(null);
        // Kept, it would deliver its building material there.
        drone.route().setDestination(null);
        drone.recordEvent(WFEventType.MISSION_COMPLETE, why);
    }

    /** No live claim at this point (unlike standDown): nothing to release. */
    public static void detach(DroneEntity drone, String why) {
        drone.orders().setAssignment(null);
        drone.route().setDestination(null);
        drone.recordEvent(WFEventType.MISSION_COMPLETE, why);
    }
}
