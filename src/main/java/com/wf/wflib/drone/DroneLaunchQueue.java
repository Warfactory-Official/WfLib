package com.wf.wflib.drone;

import com.mojang.logging.LogUtils;
import com.wf.wflib.core.api.LevelCache;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import com.wf.wflib.drone.api.DroneMission;
import com.wf.wflib.platform.nbt.Nbt;

/** Flights still going up: one drone leaves the pad, then the next, then the next. */
public final class DroneLaunchQueue extends SavedData {

    public static final String NAME = "wflib_drone_launches";

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final LevelCache<DroneLaunchQueue> CACHE = LevelCache.perLevel(NAME,
            new SavedData.Factory<>(DroneLaunchQueue::new, (tag, reg) -> DroneLaunchQueue.load(tag)));

    private final List<Launch> launches = new ArrayList<>();

    public static DroneLaunchQueue get(ServerLevel level) {
        return CACHE.get(level);
    }

    /** Release whatever is due this tick. */
    public static void tick(ServerLevel level) {
        DroneLaunchQueue queue = CACHE.get(level);
        if (queue.launches.isEmpty()) {
            return;
        }
        long now = level.getGameTime();
        boolean changed = false;
        for (Iterator<Launch> it = queue.launches.iterator(); it.hasNext(); ) {
            Launch launch = it.next();
            if (now < launch.dueTick) {
                continue;
            }
            try {
                launch.mission.spawn(level, launch.origin, launch.squadId, launch.next, launch.total);
            } catch (Exception e) {
                LOGGER.error("[wflib] queued drone launch {} of {} failed", launch.next, launch.total, e);
                it.remove();
                changed = true;
                continue;
            }
            launch.next++;
            launch.dueTick = now + launch.interval;
            if (launch.next >= launch.total) {
                it.remove();
            }
            changed = true;
        }
        if (changed) {
            queue.setDirty();
        }
    }

    /**
     * Queue the rest of a flight.
     *
     * @param total how many the mission ordered, leader included
     * @param first the tick the second drone is due
     */
    public void enqueue(DroneMission mission, Vec3 origin, long squadId, int total, long first) {
        if (total <= 1) {
            return;
        }
        Launch launch = new Launch();
        launch.mission = DroneMission.load(mission.save());
        launch.origin = origin;
        launch.squadId = squadId;
        launch.next = 1;
        launch.total = total;
        launch.interval = Math.max(1, DroneMission.clampInterval(mission.launchInterval));
        launch.dueTick = first;
        launches.add(launch);
        setDirty();
    }

    /**
     * @return how many drones are still waiting to go up across all flights. Reported by
     *      {@code /wflib drone list} so a squad that looks short-handed can be told apart from one that is
     *      still launching.
     */
    public int pending() {
        int total = 0;
        for (Launch launch : launches) {
            total += launch.total - launch.next;
        }
        return total;
    }

    /**
     * Abandon everything still queued.
     *
     * @return how many drones will now never launch
     */
    public int clear() {
        int dropped = pending();
        launches.clear();
        setDirty();
        return dropped;
    }

    public static DroneLaunchQueue load(CompoundTag tag) {
        DroneLaunchQueue queue = new DroneLaunchQueue();
        ListTag list = Nbt.getList(tag, "Launches", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag one = Nbt.getCompound(list, i);
            Launch launch = new Launch();
            launch.mission = DroneMission.load(Nbt.getCompound(one, "Mission"));
            launch.origin = new Vec3(Nbt.getDouble(one, "X"), Nbt.getDouble(one, "Y"), Nbt.getDouble(one, "Z"));
            launch.squadId = Nbt.getLong(one, "SquadId");
            launch.next = Nbt.getInt(one, "Next");
            launch.total = Nbt.getInt(one, "Total");
            launch.interval = Math.max(1, Nbt.getInt(one, "Interval"));
            launch.dueTick = Nbt.getLong(one, "DueTick");
            if (launch.next < launch.total) {
                queue.launches.add(launch);
            }
        }
        return queue;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Launch launch : launches) {
            CompoundTag one = new CompoundTag();
            one.put("Mission", launch.mission.save());
            one.putDouble("X", launch.origin.x);
            one.putDouble("Y", launch.origin.y);
            one.putDouble("Z", launch.origin.z);
            one.putLong("SquadId", launch.squadId);
            one.putInt("Next", launch.next);
            one.putInt("Total", launch.total);
            one.putInt("Interval", launch.interval);
            one.putLong("DueTick", launch.dueTick);
            list.add(one);
        }
        tag.put("Launches", list);
        return tag;
    }

    /**
     * One flight part-way off the ground.
     */
    private static final class Launch {
        private DroneMission mission;
        private Vec3 origin;
        private long squadId;
        private int next;
        private int total;
        private int interval;
        private long dueTick;
    }
}
