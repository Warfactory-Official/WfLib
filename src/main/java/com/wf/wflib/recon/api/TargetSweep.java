package com.wf.wflib.recon.api;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** One tick's targets, collected once for all networks. */
final class TargetSweep {

    private record Area(AABB volume, List<TargetSnapshot> targets) {
    }

    private final ServerLevel level;
    private final Collection<ReconNetwork> networks;
    private final List<Area> areas = new ArrayList<>();
    private boolean gathered;

    TargetSweep(ServerLevel level, Collection<ReconNetwork> networks) {
        this.level = level;
        this.networks = networks;
    }

    /** Shared, read only; holds targets out of this sensor's reach too. */
    List<TargetSnapshot> around(SensorHandle handle, long gameTime) {
        if (!gathered) {
            gathered = true;
            gather(gameTime);
        }
        AABB box = box(handle);
        for (Area area : areas) {
            if (area.volume.minmax(box).equals(area.volume)) {
                return area.targets;
            }
        }
        return collect(box);
    }

    private void gather(long gameTime) {
        List<AABB> apart = new ArrayList<>();
        for (ReconNetwork network : networks) {
            for (SensorHandle handle : network.sensorHandles()) {
                if (handle.sweepDue(gameTime)) {
                    join(apart, box(handle));
                }
            }
        }
        apart.forEach(this::collect);
    }

    private static void join(List<AABB> apart, AABB box) {
        for (int i = 0; i < apart.size(); i++) {
            if (apart.get(i).intersects(box)) {
                box = box.minmax(apart.remove(i));
                i = -1;
            }
        }
        apart.add(box);
    }

    private List<TargetSnapshot> collect(AABB volume) {
        List<TargetSnapshot> targets = ReconTargets.collect(level, volume);
        areas.add(new Area(volume, targets));
        return targets;
    }

    private static AABB box(SensorHandle handle) {
        return new AABB(handle.pos()).inflate(handle.spec().searchRange());
    }
}
