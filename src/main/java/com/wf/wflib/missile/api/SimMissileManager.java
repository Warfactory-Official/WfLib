package com.wf.wflib.missile.api;

import com.wf.wflib.core.api.Ground;
import com.mojang.logging.LogUtils;
import com.wf.wflib.core.api.ViewRange;
import com.wf.wflib.missile.debug.MissileDebug;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import com.wf.wflib.sim.api.RayMath;
import com.wf.wflib.sim.api.SimWorld;
import com.wf.wflib.sim.api.SimKind;
import com.wf.wflib.sim.api.SimTier;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.missile.CollisionPredictor;
import com.wf.wflib.missile.MissileFlightAudioPacket;
import com.wf.wflib.platform.ids.Ids;

/**
 * Off-world missiles. Advance (worker): positions from gametime deltas, fuel. Resolve (tick thread): listener
 * bookkeeping, audio, fuel-out, interceptions, respawn near the target or a listener.
 */
public final class SimMissileManager implements SimKind<SimMissile> {
    private static final Logger LOGGER = LogUtils.getLogger();

    public static final SimMissileManager KIND = new SimMissileManager();

    private SimMissileManager() {
    }

    public static SimTier<SimMissile> tier(ServerLevel level) {
        return SimWorld.get(level).tier(KIND);
    }

    @Nullable
    public static SimMissile find(ServerLevel level, UUID id) {
        return tier(level).find(sm -> sm.id.equals(id));
    }

    /** Record or swarm member {@code id} -> its whole formation respawned in place. */
    public static boolean onload(ServerLevel level, UUID id) {
        SimTier<SimMissile> tier = tier(level);
        SimMissile sm = tier.find(r -> r.id.equals(id) || r.swarmMembers.stream().anyMatch(m -> m.id.equals(id)));
        if (sm == null || sm.simOnly) {
            return false;
        }
        respawn(level, sm, sm.pos);
        tier.remove(sm);
        return true;
    }

    @Override
    public ResourceLocation id() {
        return Ids.of(WFLib.MODID, "missile");
    }

    @Override
    public CompoundTag save(SimMissile record) {
        return record.save();
    }

    @Override
    public SimMissile load(CompoundTag tag) {
        return SimMissile.load(tag);
    }

    @Override
    public boolean async() {
        return true;
    }

    @Override
    public void advance(SimTier<SimMissile> tier, long now) {
        List<SimMissile> all = tier.passRecords();
        Map<UUID, SimMissile> byId = new HashMap<>();
        for (SimMissile sm : all) {
            byId.put(sm.id, sm);
        }
        for (SimMissile sm : all) {
            sm.prevPos = sm.pos;
            long raw = now - sm.lastGameTime;
            long dt = raw <= 0L ? 0L : Math.min(raw, MissileSimConfig.MAX_SIM_STEP);
            sm.lastGameTime = now;
            if (dt <= 0) {
                continue;
            }
            advance(tier.ground(), sm, dt, byId);
            sm.fuel -= (int) dt;
            if (sm.role == SimMissile.Role.NORMAL && !sm.swarmMembers.isEmpty()) {
                for (SimMissile mem : sm.swarmMembers) {
                    mem.fuel -= (int) dt;
                }
                sm.swarmMembers.removeIf(mem -> mem.fuel <= 0);
            }
        }
    }

    @Override
    public void resolve(ServerLevel level, SimTier<SimMissile> tier) {
        drainOffloads(level);
        long now = level.getGameTime();
        Ground ground = Ground.of(level);
        List<SimMissile> all = new ArrayList<>(tier.view());
        MissileListenerData listeners = MissileListenerData.get(level);
        for (SimMissile sm : all) {
            listeners.noteThreat(ground, sm.pos, now);
        }
        listeners.tickWakeups(level, now);
        DetonationChunkGuard.tick(level, now);
        MissileDebug.tickLatest(level, now);
        if (all.isEmpty()) {
            return;
        }
        Map<UUID, SimMissile> byId = new HashMap<>();
        for (SimMissile sm : all) {
            byId.put(sm.id, sm);
        }
        Set<SimMissile> dead = new HashSet<>();

        // 1) Fuel out, audio
        for (SimMissile sm : all) {
            Vec3 prev = sm.prevPos == null ? sm.pos : sm.prevPos;
            if (sm.role == SimMissile.Role.NORMAL && sm.fuel <= 0) {
                sm.fuel = 0;
                if (sm.simOnly) {
                    dead.add(sm);
                    continue;
                }
                WFTelemetryService.record(sm.id, WFEventType.FUEL_OUT, now, sm.pos, true, "ballistic respawn");
                respawn(level, sm, sm.pos);
                dead.add(sm);
                continue;
            }
            if (sm.role == SimMissile.Role.INTERCEPTOR && sm.fuel <= 0) {
                dead.add(sm);
                continue;
            }
            if (now % MissileFlightAudioPacket.UPDATE_INTERVAL == 0 && sm.pos != prev) {
                MissileFlightAudioPacket.broadcastSim(level, sm, sm.pos.subtract(prev));
            }
        }

        // 2) Interceptions
        for (SimMissile sm : all) {
            if (sm.role != SimMissile.Role.INTERCEPTOR || dead.contains(sm)) {
                continue;
            }
            SimMissile target = sm.interceptTarget == null ? null : byId.get(sm.interceptTarget);
            if (target == null || dead.contains(target)) {
                dead.add(sm);
                continue;
            }
            if (target.simOnly || MissileConfig.interceptMode() == MissileSimConfig.InterceptResolution.CHANCE_ROLL) {
                resolveByChance(level, sm, target, dead);
            } else {
                resolveInWorld(level, sm, target, dead);
            }
        }

        // 3) Terminal / listener respawns
        for (SimMissile sm : all) {
            if (dead.contains(sm) || sm.simOnly || sm.role == SimMissile.Role.INTERCEPTOR) {
                continue;
            }
            double near = MissileConfig.destinationRange();
            if (sm.overshoot == 0.0
                    && ground.horizontalSq(sm.pos.x, sm.pos.z, sm.target.x, sm.target.z) <= near * near) {
                respawn(level, sm, sm.pos);
                dead.add(sm);
                continue;
            }
            Vec3 spawnPos = firstListenerSpawnPos(level, sm.prevPos == null ? sm.pos : sm.prevPos, sm.pos);
            if (spawnPos != null) {
                respawn(level, sm, spawnPos);
                dead.add(sm);
            }
        }
        for (SimMissile sm : dead) {
            tier.remove(sm);
        }
        tier.setDirty();
    }

    private static void advance(Ground ground, SimMissile sm, long dt, Map<UUID, SimMissile> byId) {
        if (sm.role == SimMissile.Role.INTERCEPTOR) {
            SimMissile target = sm.interceptTarget == null ? null : byId.get(sm.interceptTarget);
            if (target == null) {
                return;
            }
            Vec3 to = ground.seen(sm.pos, target.pos).subtract(sm.pos);
            double dist = to.length();
            double step = Math.min(dt * sm.speed, dist);
            if (dist > 1.0E-6) {
                sm.moveTo(ground, sm.pos.add(to.scale(step / dist)));
            }
        } else {
            Vec3 aim = ground.seen(sm.pos, sm.target);
            double dx = aim.x - sm.pos.x;
            double dz = aim.z - sm.pos.z;
            double horiz = Math.sqrt(dx * dx + dz * dz);
            double step = Math.min(dt * sm.speed, horiz);
            if (horiz > 1.0E-6) {
                sm.moveTo(ground, new Vec3(sm.pos.x + dx / horiz * step, sm.simY, sm.pos.z + dz / horiz * step));
            }
        }
    }

    /**
     * CHANCE_ROLL: when the two tracks are within intercept distance, roll for the kill.
     */
    private static void resolveByChance(ServerLevel level, SimMissile interceptor, SimMissile target, Set<SimMissile> dead) {
        double d = MissileSimConfig.INTERCEPT_DISTANCE;
        if (Ground.of(level).distanceSq(interceptor.pos, target.pos) <= d * d) {
            double boosted = target.speed * 2.0; // approximates the evasive boost burst
            double speedFactor = Math.min(1.0, boosted / Math.max(1.0E-3, interceptor.speed));
            float escape = (float) (target.evasion * speedFactor);
            float chance = interceptor.interceptChance * (1.0f - escape);
            boolean hit = level.getRandom().nextFloat() < chance;
            dead.add(interceptor); // spent whether it hits or misses
            if (hit) {
                dead.add(target);
                WFTelemetryService.record(target.id, WFEventType.INTERCEPTED, level.getGameTime(),
                        target.pos, true, "sim intercept");
                LOGGER.debug("[wflib] simulated interception SUCCESS on {}", target.id);
            } else {
                LOGGER.debug("[wflib] simulated interception MISS on {}", target.id);
            }
        }
    }

    /**
     * IN_WORLD: predict the collision area and, once it is imminent, respawn <em>both</em> the target and the
     * interceptor as real entities a short distance back from it, and let the real interceptor's in-world
     * closest-approach roll ({@link MissileEntity#tryIntercept}) play out the kill in the loaded world.
     */
    private static void resolveInWorld(ServerLevel level, SimMissile interceptor, SimMissile target, Set<SimMissile> dead) {
        Ground ground = Ground.of(level);
        CollisionPredictor.Result p = CollisionPredictor.predict(ground, interceptor, target);
        if (p == null || p.ticks() > MissileSimConfig.INTERCEPT_LEAD_TICKS) {
            return; // no imminent collision yet; keep simulating
        }
        Vec3 c = p.point();
        double dist = MissileSimConfig.INTERCEPT_SPAWN_DISTANCE;

        // Target: a short way back along its heading toward the meeting point.
        Vec3 tHeading = horizontalUnit(target.pos, ground.seen(target.pos, target.target));
        Vec3 meet = ground.view(interceptor.pos.x, interceptor.pos.z, target.pos.x, target.pos.z).inverse().point(c);
        Vec3 tSpawn = new Vec3(meet.x - tHeading.x * dist, target.simY, meet.z - tHeading.z * dist);
        respawn(level, target, tSpawn);

        Vec3 toC = c.subtract(interceptor.pos);
        double len = toC.length();
        Vec3 iUnit = len > 1.0E-6 ? toC.scale(1.0 / len) : new Vec3(0.0, 0.0, 1.0);
        Vec3 iSpawn = c.subtract(iUnit.scale(dist));
        interceptor.simY = iSpawn.y;
        interceptor.cruiseAltitude = iSpawn.y;
        respawn(level, interceptor, iSpawn);

        dead.add(interceptor);
        dead.add(target);
        LOGGER.debug("[wflib] in-world interception staged around {} ({} ticks out)", c, p.ticks());
    }

    private static Vec3 horizontalUnit(Vec3 from, Vec3 to) {
        double dx = to.x - from.x;
        double dz = to.z - from.z;
        double h = Math.sqrt(dx * dx + dz * dz);
        return h > 1.0E-6 ? new Vec3(dx / h, 0.0, dz / h) : new Vec3(0.0, 0.0, 1.0);
    }

    private static Vec3 firstListenerSpawnPos(ServerLevel level, Vec3 p0, Vec3 p1) {
        Ground ground = Ground.of(level);
        double bestT = Double.MAX_VALUE;

        for (MissileListenerData.ListenerView l : MissileListenerData.get(level).views()) {
            double t = RayMath.segmentSphereEntry(p0, p1, ground.seen(p1, l.center()), l.range());
            if (!Double.isNaN(t) && t < bestT) {
                bestT = t;
            }
        }
        for (ServerPlayer p : level.players()) {
            double t = RayMath.segmentSphereEntry(p0, p1, ground.seen(p1, p.position()), ViewRange.blocks());
            if (!Double.isNaN(t) && t < bestT) {
                bestT = t;
            }
        }

        if (bestT == Double.MAX_VALUE) {
            return null;
        }

        Vec3 d = p1.subtract(p0);
        double len = d.length();
        if (len < 1.0E-6) {
            return p0;
        }
        double entryDist = bestT * len;
        double spawnDist = Math.max(0.0, entryDist - MissileConfig.listenerSpawnMargin());
        return p0.add(d.scale(spawnDist / len));
    }

    static boolean nearAnyListener(ServerLevel level, Vec3 pos) {
        Ground ground = Ground.of(level);
        for (MissileListenerData.ListenerView l : MissileListenerData.get(level).views()) {
            double r = l.range() + MissileConfig.listenerSpawnMargin();
            if (ground.distanceSq(pos, l.center()) <= r * r) {
                return true;
            }
        }
        for (ServerPlayer p : level.players()) {
            double r = ViewRange.blocks() + MissileConfig.listenerSpawnMargin();
            if (ground.distanceSq(pos, p.position()) <= r * r) {
                return true;
            }
        }
        return false;
    }

    /** Offload requests from region workers, per dimension; set => one request per entity however many ticks it waits. */
    private static final Map<ResourceKey<Level>, Set<MissileEntity>> OFFLOADS = new ConcurrentHashMap<>();

    /** Any thread; offloaded at the next {@link #resolve}. */
    static void requestOffload(MissileEntity missile, ServerLevel level) {
        OFFLOADS.computeIfAbsent(level.dimension(), k -> ConcurrentHashMap.newKeySet()).add(missile);
    }

    private static void drainOffloads(ServerLevel level) {
        Set<MissileEntity> requests = OFFLOADS.get(level.dimension());
        if (requests == null || requests.isEmpty()) {
            return;
        }
        for (Iterator<MissileEntity> it = requests.iterator(); it.hasNext(); ) {
            MissileEntity m = it.next();
            it.remove();
            if (!m.isAlive() || m.isRemoved() || m.level() != level) {
                continue;
            }
            if (m.swarm().getSwarmId() == 0L) {
                startSim(m);
            } else if (m.swarm().isCommander()) {
                List<MissileEntity> subs = m.swarm().offloadableSubordinates(level);
                if (subs != null) {
                    startSimSwarm(m, subs);
                }
            }
        }
    }

    public static void startSim(MissileEntity missile) {
        if (!(missile.level() instanceof ServerLevel level)) {
            return;
        }
        SimMissile sm = SimMissile.fromEntity(missile);
        tier(level).add(sm);
        missile.recordEvent(WFEventType.OFFLOAD, "to sim");
        LOGGER.debug("[wflib] missile {} offloaded to simulation at {}", sm.id, sm.pos);
        missile.leaveWorld();
    }

    /**
     * Offload a coordinated swarm (a commander plus its formation members) as a single simulated object: the
     * commander drives the track; each member rides along as a snapshot at its offset from the commander, and the
     * whole formation rematerializes together (see {@link #respawn}).
     */
    static void startSimSwarm(MissileEntity commander, List<MissileEntity> subordinates) {
        if (!(commander.level() instanceof ServerLevel level)) {
            return;
        }
        SimMissile lead = SimMissile.fromEntity(commander);
        Ground ground = Ground.of(level);
        for (MissileEntity sub : subordinates) {
            SimMissile.fromEntity(sub).join(ground, lead);
        }
        tier(level).add(lead);
        commander.recordEvent(WFEventType.OFFLOAD, "swarm to sim");
        LOGGER.debug("[wflib] swarm {} ({} members) offloaded as one object at {}",
                commander.swarm().getSwarmId(), lead.swarmMembers.size() + 1, lead.pos);
        for (MissileEntity sub : subordinates) {
            sub.leaveWorld();
        }
        commander.leaveWorld();
    }

    /** Lift a respawn point clear of the ground under it, and only ever upward. */
    private static Vec3 clearOfGround(ServerLevel level, SimMissile sm, Vec3 spawnPos) {
        double ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                Mth.floor(spawnPos.x), Mth.floor(spawnPos.z));
        double safe = ground + sm.terrainClearance;
        return spawnPos.y >= safe ? spawnPos : new Vec3(spawnPos.x, safe, spawnPos.z);
    }

    /** @param spawnPos in the coordinates of {@code sm.pos} */
    private static void respawn(ServerLevel level, SimMissile sm, Vec3 spawnPos) {
        Ground ground = Ground.of(level);
        sm.moveTo(ground, spawnPos);
        spawnOne(level, sm, sm.pos);
        for (SimMissile member : sm.swarmMembers) {
            member.pos = sm.pos;
            member.moveTo(ground, sm.pos.add(member.formationOffset));
            spawnOne(level, member, member.pos);
        }
    }

    private static void spawnOne(ServerLevel level, SimMissile sm, Vec3 spawnPos) {
        MissileEntity m = sm.toEntity(level, clearOfGround(level, sm, spawnPos));
        ChunkPos cp = m.chunkPosition();
        MissileListenerData.CHUNK_TICKET.forceChunk(level, m, cp.x, cp.z, true, true);
        level.getChunk(cp.x, cp.z);
        level.addFreshEntity(m);
        WFTelemetryService.record(sm.id, WFEventType.ONLOAD, level.getGameTime(), spawnPos, false, "from sim");
        LOGGER.debug("[wflib] simulated missile {} respawned at {}", sm.id, spawnPos);
    }

    public static void launchInterceptor(ServerLevel level, Vec3 start, UUID targetId) {
        launchInterceptor(level, start, targetId, MissileConfig.defaultInterceptChance());
    }

    public static void launchInterceptor(ServerLevel level, Vec3 start, UUID targetId, float chance) {
        launchInterceptor(level, start, targetId, MissileSimConfig.INTERCEPTOR_SPEED, chance,
                MissileConfig.defaultFuelTicks(), null, null);
    }

    public static UUID launchInterceptor(ServerLevel level, Vec3 start, UUID targetId, double speed, float chance,
                                         int fuelTicks, @Nullable UUID controlId, @Nullable UUID teamId) {
        SimMissile sm = new SimMissile();
        sm.id = UUID.randomUUID();
        sm.pos = start;
        sm.target = start;
        sm.simY = start.y;
        sm.speed = speed;
        sm.lastGameTime = level.getGameTime();
        sm.cruiseMode = MissileEntity.CruiseMode.HIGH_ALTITUDE;
        sm.cruiseAltitude = start.y;
        sm.modelId = MissileModels.DEFAULT;
        sm.role = SimMissile.Role.INTERCEPTOR;
        sm.interceptTarget = targetId;
        sm.interceptChance = chance;
        sm.fuel = fuelTicks;
        sm.fuelCapacity = fuelTicks;
        sm.controlId = controlId;
        sm.teamId = teamId;
        tier(level).add(sm);
        LOGGER.debug("[wflib] interceptor {} launched at target {}", sm.id, targetId);
        return sm.id;
    }
}
