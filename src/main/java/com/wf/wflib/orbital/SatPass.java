package com.wf.wflib.orbital;

import com.wf.wflib.core.api.Ground;
import com.wf.wflib.orbital.api.SatCondition;
import com.wf.wflib.orbital.api.SatPayloads;
import com.wf.wflib.orbital.api.Satellite;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * One tick's pass over a level's satellites: inputs filled on the tick thread, {@link #run} without world access,
 * outputs applied by {@link OrbitalManager}.
 */
final class SatPass {

    /** 3D blocks from a watcher within which a satellite has a body. */
    static final double NEAR = 256.0;

    record Jammer(long netId, double x, double z) {
    }

    record Station(long netId, double x, double z) {
    }

    record Sighting(long netId, Satellite sat) {
    }

    record Near(Satellite sat, Vec3 pos, Vec3 velocity) {
    }

    /** Game time the pass is computed for. */
    final long at;
    /** Housekeeping tick. */
    final boolean slow;
    boolean day;
    /** Online roots of every network. */
    final List<Station> stations = new ArrayList<>();
    final List<Jammer> jammers = new ArrayList<>();
    /** Networks with a catalogue of their own. */
    final List<Long> observers = new ArrayList<>();
    final List<Vec3> watchers = new ArrayList<>();

    final List<Satellite> birds = new ArrayList<>();
    final List<Sighting> sightings = new ArrayList<>();
    final List<Near> near = new ArrayList<>();

    SatPass(long at, boolean slow) {
        this.at = at;
        this.slow = slow;
    }

    void run(Ground ground, List<Satellite> records) {
        if (this.slow) {
            this.birds.addAll(records);
            housekeeping(ground);
        }
        if (this.watchers.isEmpty()) {
            return;
        }
        for (Satellite sat : records) {
            Vec3 pos = sat.position(ground, this.at);
            if (watched(ground, pos)) {
                this.near.add(new Near(sat, pos, velocity(ground, sat, pos)));
            }
        }
    }

    private boolean watched(Ground ground, Vec3 pos) {
        for (Vec3 watcher : this.watchers) {
            if (ground.distanceSq(watcher, pos) <= NEAR * NEAR) {
                return true;
            }
        }
        return false;
    }

    /** Blocks per tick; backward difference where the next tick wraps the track. */
    private Vec3 velocity(Ground ground, Satellite sat, Vec3 pos) {
        if (sat.parked()) {
            return Vec3.ZERO;
        }
        double limit = 2.0 * sat.elements().groundSpeed();
        Vec3 ahead = ground.seen(pos, sat.position(ground, this.at + 1)).subtract(pos);
        return ahead.lengthSqr() <= limit * limit ? ahead
                : pos.subtract(ground.seen(pos, sat.position(ground, this.at - 1)));
    }

    private void housekeeping(Ground ground) {
        Vec3[] at = new Vec3[this.birds.size()];
        for (int i = 0; i < at.length; i++) {
            Satellite sat = this.birds.get(i);
            at[i] = sat.position(ground, this.at);
            if (!sat.alive()) {
                continue;
            }
            boolean jammed = jammed(ground, sat.netId(), at[i]);
            sat.setJammed(jammed);
            double range = OrbitalConfig.contactRangeFor(sat.elements().altitude());
            sat.setContact(!jammed && inView(ground, sat.netId(), at[i],
                    sat.condition().dish() ? range : range * SatCondition.OVERHEAD_SHARE), 0);
        }
        relayContact(ground, at);

        double slowTick = OrbitalConfig.SLOW_TICK;
        for (int i = 0; i < at.length; i++) {
            Satellite sat = this.birds.get(i);
            if (!sat.alive()) {
                continue;
            }
            if (this.day) {
                sat.charge(sat.solarRate() * sat.condition().solar() * slowTick);
            }
            sat.drain(OrbitalConfig.IDLE_POWER_PER_TICK * slowTick);
            if (sat.parked() && !sat.spendFuel(OrbitalConfig.PARK_FUEL_PER_TICK * slowTick)) {
                sat.unpark(this.at);
                sat.setReply("station lost: dry tank");
            }
        }

        for (long netId : this.observers) {
            for (int i = 0; i < at.length; i++) {
                Satellite sat = this.birds.get(i);
                if (sat.netId() != netId && inView(ground, netId, at[i], OrbitalConfig.SURVEILLANCE_RANGE)) {
                    this.sightings.add(new Sighting(netId, sat));
                }
            }
        }
    }

    private void relayContact(Ground ground, Vec3[] at) {
        for (int i = 0; i < at.length; i++) {
            Satellite sat = this.birds.get(i);
            if (!sat.alive() || sat.inContact() || !sat.condition().dish()) {
                continue;
            }
            for (int j = 0; j < at.length; j++) {
                Satellite other = this.birds.get(j);
                if (other == sat || other.netId() != sat.netId() || sat.jammed()
                        || !other.inContact() || other.contactHops() != 0 || !other.condition().instrument()
                        || !SatPayloads.RELAY.equals(other.payloadId())) {
                    continue;
                }
                double reach = OrbitalConfig.relayReachFor(other.elements().altitude());
                if (ground.horizontalSq(at[i].x, at[i].z, at[j].x, at[j].z) <= reach * reach) {
                    sat.setContact(true, 1);
                    break;
                }
            }
        }
    }

    private boolean inView(Ground ground, long netId, Vec3 pos, double range) {
        for (Station station : this.stations) {
            if (station.netId() == netId
                    && ground.horizontalSq(pos.x, pos.z, station.x(), station.z()) <= range * range) {
                return true;
            }
        }
        return false;
    }

    private boolean jammed(Ground ground, long netId, Vec3 pos) {
        double range = OrbitalConfig.jammerRange();
        for (Jammer jammer : this.jammers) {
            if (jammer.netId() != netId
                    && ground.horizontalSq(pos.x, pos.z, jammer.x(), jammer.z()) <= range * range) {
                return true;
            }
        }
        return false;
    }
}
