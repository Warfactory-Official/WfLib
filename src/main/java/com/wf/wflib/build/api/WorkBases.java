package com.wf.wflib.build.api;

import com.wf.wflib.core.api.Ground;
import com.wf.wflib.drone.api.DroneEntity;
import com.wf.wflib.drone.api.DroneMission;
import com.wf.wflib.drone.api.DroneState;
import com.wf.wflib.work.api.WorkAssignment;
import com.wf.wflib.work.api.WorkData;
import com.wf.wflib.work.api.WorkJob;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import net.minecraft.world.Container;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Loaded {@link WorkBase}s and the drones that belong to them. Any thread. */
public final class WorkBases {

    private static final double CATCH = 4;
    /** A drone that set down beside a base that had moved on. */
    private static final double COLLECT = 16;
    private static final long SEEN = 40;
    private static final double FOLLOW = 1.5;

    private static final class Entry {
        volatile WorkBase base;
        final Map<UUID, Long> drones = new ConcurrentHashMap<>();
        final Map<UUID, Integer> lanes = new ConcurrentHashMap<>();
    }

    private static final Map<UUID, Entry> BASES = new ConcurrentHashMap<>();

    private WorkBases() {
    }

    public static void put(WorkBase base) {
        BASES.computeIfAbsent(base.id(), k -> new Entry()).base = base;
    }

    public static void remove(UUID id) {
        BASES.remove(id);
    }

    public static void clear() {
        BASES.clear();
    }

    @Nullable
    static WorkBase get(@Nullable UUID id) {
        Entry entry = id == null ? null : BASES.get(id);
        return entry == null ? null : entry.base;
    }

    /** Drones of this base in the world, seen in the last two seconds. */
    public static Set<UUID> drones(ServerLevel level, UUID id) {
        Entry entry = BASES.get(id);
        if (entry == null) {
            return Set.of();
        }
        long now = level.getGameTime();
        entry.drones.values().removeIf(at -> now - at > SEEN);
        return Set.copyOf(entry.drones.keySet());
    }

    /** Send one drone up. The thread that owns the ground there. */
    public static UUID launch(ServerLevel level, WorkBase base, WorkJob job, double altitude) {
        return launch(level, base, job, altitude, new DroneMission()).getUUID();
    }

    /** {@code mission}: airframe, battery and stock; the rest is filled in. */
    public static DroneEntity launch(ServerLevel level, WorkBase base, WorkJob job, double altitude, DroneMission mission) {
        mission.destination = Vec3.atCenterOf(job.centre());
        mission.cruiseAltitude = altitude;
        mission.jobId = job.id();
        Entry entry = BASES.computeIfAbsent(base.id(), k -> new Entry());
        entry.lanes.keySet().retainAll(entry.drones.keySet());
        int lane = 1;
        while (lane < WorkAssignment.LANES && entry.lanes.containsValue(lane)) {
            lane++;
        }
        DroneEntity drone = mission.spawn(level, base.pad(lane), 0L, 0, 1);
        drone.orders().setBase(base.id());
        drone.orders().setLane(lane);
        entry.drones.put(drone.getUUID(), level.getGameTime());
        entry.lanes.put(drone.getUUID(), lane);
        return drone;
    }

    /** The base's next open job, or null. */
    @Nullable
    static WorkJob next(ServerLevel level, UUID base) {
        for (WorkJob job : jobs(level, base)) {
            if (job.workable()) {
                return job;
            }
        }
        return null;
    }

    /** Its own, then those it {@link WorkBase#takes}. */
    public static List<WorkJob> jobs(ServerLevel level, UUID id) {
        WorkBase base = get(id);
        List<WorkJob> out = new ArrayList<>();
        List<WorkJob> taken = new ArrayList<>();
        for (WorkJob job : WorkData.get(level).all()) {
            UUID owner = BuildJobs.baseOf(job);
            if (id.equals(owner)) {
                out.add(job);
            } else if (owner == null && base != null && job.kind().equals(BuildJobs.CONSTRUCT)
                    && job.dimension().equals(level.dimension()) && base.takes(job)) {
                taken.add(job);
            }
        }
        out.addAll(taken);
        return out;
    }

    /** What the job still needs and nobody has claimed, nearest layers first. */
    public static Set<Item> needs(ServerLevel level, WorkJob job) {
        return BuildPilot.shoppingList(level, job).keySet();
    }

    /** {@code stores} hold enough for one block of what the job {@link #needs}. */
    public static boolean supplied(ServerLevel level, WorkJob job, List<? extends Container> stores) {
        return BuildPilot.shoppingList(level, job).entrySet().stream().anyMatch(need ->
                stores.stream().mapToInt(store -> store.countItem(need.getKey())).sum() >= need.getValue());
    }

    /** Per drone with a base, per tick. */
    public static void advance(ServerLevel level, DroneEntity drone) {
        Entry entry = BASES.get(drone.orders().base());
        if (entry == null || entry.base == null) {
            return;
        }
        entry.drones.put(drone.getUUID(), level.getGameTime());
        entry.lanes.put(drone.getUUID(), drone.orders().lane());
        Vec3 pad = entry.base.pad(drone.orders().lane());
        drone.route().setExfil(pad);
        Ground ground = Ground.of(level);
        WorkAssignment work = drone.orders().assignment();
        if (work != null) {
            if (work.hasStation() && ground.distance(work.station(), pad) > FOLLOW) {
                drone.orders().setAssignment(work.withStation(pad));
                drone.route().setDestination(pad);
            }
            return;
        }
        DroneState state = drone.flight().getDroneState();
        double away = ground.seen(pad, drone.position()).subtract(pad).horizontalDistance();
        boolean down = state == DroneState.IDLE;
        if (down && away <= COLLECT || state == DroneState.LANDING && away <= CATCH && drone.getY() <= pad.y + 1) {
            drone.hold().unloadTo(entry.base.stores());
            entry.drones.remove(drone.getUUID());
            entry.base.home(drone);
            drone.discard();
        } else if (down && drone.battery().percent() > 0) {
            drone.flight().setState(DroneState.EXFIL);
        }
    }
}
