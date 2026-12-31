package com.wf.wflib.orbital;

import com.wf.wflib.core.api.Ground;
import net.minecraft.core.SectionPos;
import com.wf.wflib.missile.api.DetonationChunkGuard;
import com.wf.wflib.missile.api.SimMissileManager;
import com.wf.wflib.round.api.Rounds;
import com.wf.wflib.sim.api.SimTier;
import com.wf.wflib.core.api.WorldThread;
import com.wf.wflib.recon.api.ReconBound;
import com.wf.wflib.recon.api.ReconNet;
import com.wf.wflib.recon.api.ReconNetwork;
import com.wf.wflib.recon.api.ReconOwners;
import com.wf.wflib.missile.api.SimMissile;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import com.wf.wflib.orbital.api.SatPayloads;
import com.wf.wflib.orbital.api.Satellite;
import java.util.Map;

public final class OrbitalManager {

    private static final int APPROACH_TICKS = 100;
    /** Blast + what a moving target covers while it is brought back. */
    private static final float APPROACH_REACH = 48.0f;

    private OrbitalManager() {
    }

    public static void tick(ServerLevel level) {
        WorldThread.assertOn("orbital tick");
        long now = level.getGameTime();
        OrbitalData registry = OrbitalData.get(level);
        if (registry.isEmpty() && OrbitalCommandBus.pendingCount(level) == 0 && OrbitalDescentData.get(level).isEmpty()) {
            return;
        }
        if (now % OrbitalConfig.SLOW_TICK == 0) {
            housekeeping(level, registry, now);
        }
        OrbitalCommandBus.deliver(level, registry, now);
        descend(level);
    }

    private static void descend(ServerLevel level) {
        OrbitalDescentData descents = OrbitalDescentData.get(level);
        if (descents.isEmpty()) {
            return;
        }
        SimTier<SimMissile> missiles = SimMissileManager.tier(level);
        for (Map.Entry<UUID, OrbitalDescentData.Descent> entry : descents.entries()) {
            SimMissile flying = SimMissileManager.find(level, entry.getKey());
            if (flying == null) {
                descents.remove(entry.getKey());
                continue;
            }
            OrbitalDescentData.Descent descent = entry.getValue();
            double away = Ground.of(level).horizontalSq(descent.aimX(), descent.aimZ(), flying.pos.x, flying.pos.z);
            approach(level, descent, Math.sqrt(away) / flying.speed);
            if (away > OrbitalDrop.IMPACT_RANGE * OrbitalDrop.IMPACT_RANGE) {
                continue;
            }
            missiles.remove(flying);
            descents.remove(entry.getKey());
            OrbitalImpact.apply(level, descent.aimX(), descent.aimZ(), descent.effect(),
                    descent.faction(), entry.getKey());
        }
    }

    private static void approach(ServerLevel level, OrbitalDescentData.Descent descent, double ticksLeft) {
        if (ticksLeft > APPROACH_TICKS) {
            return;
        }
        Vec3 aim = new Vec3(descent.aimX(), OrbitalDrop.groundAt(level, descent.aimX(), descent.aimZ()), descent.aimZ());
        if (ticksLeft > APPROACH_TICKS - 1) {
            DetonationChunkGuard.hold(level, aim, OrbitalImpact.PRELOAD_CHUNK_RADIUS, 2 * APPROACH_TICKS);
        }
        Rounds.awaited(level, aim, APPROACH_REACH);
    }

    private static void housekeeping(ServerLevel level, OrbitalData registry, long now) {
        List<Satellite> birds = new ArrayList<>(registry.all());
        if (birds.isEmpty()) {
            return;
        }
        Ground ground = Ground.of(level);
        for (Satellite sat : birds) {
            capture(level, sat);
            Vec3 at = sat.position(ground, now);
            boolean jammed = GroundStations.jammedAt(level, sat.netId(), at.x, at.z);
            sat.setJammed(jammed);
            sat.setContact(!jammed && GroundStations.inView(level, sat.netId(), at.x, at.z,
                    OrbitalConfig.contactRangeFor(sat.elements().altitude())), 0);
        }
        relayContact(ground, birds, now);

        boolean day = level.isDay();
        double slow = OrbitalConfig.SLOW_TICK;
        for (Satellite sat : birds) {
            if (day) {
                sat.charge(sat.solarRate() * slow);
            }
            sat.drain(OrbitalConfig.IDLE_POWER_PER_TICK * slow);
            if (sat.parked() && !sat.spendFuel(OrbitalConfig.PARK_FUEL_PER_TICK * slow)) {
                sat.unpark(now);
                sat.setReply("station lost: dry tank");
            }
            sat.payload().tick(level, sat);
        }
        survey(level, registry, birds, now);
        registry.setDirty();
    }

    private static void relayContact(Ground ground, List<Satellite> birds, long now) {
        for (Satellite sat : birds) {
            if (sat.inContact()) {
                continue;
            }
            Vec3 at = sat.position(ground, now);
            for (Satellite other : birds) {
                if (other == sat || other.netId() != sat.netId() || sat.jammed()
                        || !other.inContact() || other.contactHops() != 0
                        || !SatPayloads.RELAY.equals(other.payloadId())) {
                    continue;
                }
                Vec3 relay = other.position(ground, now);
                double reach = OrbitalConfig.relayReachFor(other.elements().altitude());
                if (ground.horizontalSq(at.x, at.z, relay.x, relay.z) <= reach * reach) {
                    sat.setContact(true, 1);
                    break;
                }
            }
        }
    }

    private static void capture(ServerLevel level, Satellite sat) {
        BlockPos station = sat.station();
        if (station == null) {
            return;
        }
        UUID claim = ReconOwners.owningAt(level, station);
        if (claim != null) {
            if (!claim.equals(sat.owner())) {
                sat.setOwner(claim);
                sat.setNetId(ReconNet.netId(claim));
                sat.setReply("station taken: now flying for " + claim);
            }
            return;
        }
        if (level.hasChunk(SectionPos.blockToSectionCoord(station.getX()), SectionPos.blockToSectionCoord(station.getZ()))
                && level.getBlockEntity(station) instanceof ReconBound bound
                && bound.netId() != sat.netId()) {
            sat.setNetId(bound.netId());
        }
    }

    private static void survey(ServerLevel level, OrbitalData registry, List<Satellite> birds, long now) {
        List<ReconNetwork> nets = ReconNet.networks(level);
        if (nets.isEmpty()) {
            return;
        }
        Ground ground = Ground.of(level);
        for (ReconNetwork net : nets) {
            if (net.grid().rootCount() == 0) {
                continue;
            }
            for (Satellite sat : birds) {
                if (sat.netId() == net.netId()) {
                    continue;
                }
                Vec3 at = sat.position(ground, now);
                if (GroundStations.inView(level, net.netId(), at.x, at.z, OrbitalConfig.SURVEILLANCE_RANGE)) {
                    registry.observe(net.netId(), sat, now);
                }
            }
        }
    }
}
