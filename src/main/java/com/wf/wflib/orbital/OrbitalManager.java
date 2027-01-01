package com.wf.wflib.orbital;

import com.wf.wflib.core.api.Ground;
import com.wf.wflib.missile.api.DetonationChunkGuard;
import com.wf.wflib.missile.api.SimMissileManager;
import com.wf.wflib.round.api.Rounds;
import com.wf.wflib.sim.api.SimTier;
import com.wf.wflib.core.api.WorldThread;
import com.wf.wflib.missile.api.SimMissile;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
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
        apply(level, registry);
        if (OrbitalCommandBus.pendingCount(level) == 0 && OrbitalDescentData.get(level).isEmpty()) {
            return;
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

    /** The pass's world effects. */
    private static void apply(ServerLevel level, OrbitalData registry) {
        SatPass pass = SimSatellites.KIND.take(level);
        if (pass == null) {
            return;
        }
        if (pass.slow) {
            Set<Satellite> held = new HashSet<>(registry.all());
            for (Satellite sat : pass.birds) {
                if (sat.alive() && sat.condition().instrument() && held.contains(sat)) {
                    sat.payload().tick(level, sat);
                }
            }
            for (SatPass.Sighting sighting : pass.sightings) {
                if (held.contains(sighting.sat())) {
                    registry.observe(sighting.netId(), sighting.sat(), pass.at);
                }
            }
            registry.setDirty();
        }
        SatBodies.update(level, registry, pass.near);
    }
}
