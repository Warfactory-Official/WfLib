package com.wf.wflib.recon.api;

import com.wf.wflib.core.api.Ground;
import com.wf.wflib.core.api.Turn;
import com.wf.wflib.sim.api.WorldInbox;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Area effects on the recon picture, main thread: RF jammer (RADAR; also cuts {@code Datalink}), fire glare
 * (THERMAL), blast noise (SEISMIC). Applied at collection as a countermeasure on what is in reach; {@code heat > 0}
 * also presents a thermal-only UNKNOWN contact at the centre (decoy, resolves to no entity).
 */
public final class Interference implements TargetSource {

    public enum Scope {
        /** Targets inside the radius present less. */
        TARGET,
        /** Sensors inside the radius hear less of everything. */
        SENSOR
    }

    /**
     * @param factor multiplier on the band's signature
     * @param until game time it lapses
     * @param heat thermal signature of the centre contact; 0 = none
     * @param aim unit axis of a cone from {@code at}; null = sphere
     * @param cosHalfAngle of the cone
     * @param emitter {@link SourceIds} id of what radiates it, never hidden by it; 0 = none
     */
    public record Area(Band band, Scope scope, Vec3 at, double radius, float factor, long until, float heat,
                       @Nullable Vec3 aim, double cosHalfAngle, long emitter) {

        public Area(Band band, Scope scope, Vec3 at, double radius, float factor, long until, float heat) {
            this(band, scope, at, radius, factor, until, heat, null, -1.0, 0L);
        }

        boolean covers(Ground ground, double x, double y, double z) {
            Turn turn = ground.view(this.at.x, this.at.z, x, z);
            double dx = turn.x(x, z) - this.at.x;
            double dy = y - this.at.y;
            double dz = turn.z(x, z) - this.at.z;
            double sq = dx * dx + dy * dy + dz * dz;
            if (sq > this.radius * this.radius) {
                return false;
            }
            return this.aim == null || dx * this.aim.x + dy * this.aim.y + dz * this.aim.z > this.cosHalfAngle * Math.sqrt(sq);
        }
    }

    private record Effect(Ground ground, Area area) implements Countermeasure {

        @Override
        public Band band() {
            return this.area.band;
        }

        @Override
        public Signature modify(Signature in, TargetSnapshot self, SensorSnapshot sensor) {
            if (this.area.scope == Scope.SENSOR && !this.area.covers(this.ground, sensor.x(), sensor.eyeY(), sensor.z())) {
                return in;
            }
            return in.scaled(this.area.band, this.area.factor);
        }
    }

    private static final Map<ResourceKey<Level>, Map<Object, Area>> BY_LEVEL = new HashMap<>();
    private static final Map<Object, Integer> HEAT_IDS = new HashMap<>();
    private static int nextHeatId = 1;

    private record Put(ResourceKey<Level> dimension, Object key, Area area) {
    }

    /** Puts from region workers; drained before every world-thread read or write. */
    private static final WorldInbox<Put> PUTS = new WorldInbox<>();

    private static void drainPuts() {
        PUTS.drain(p -> BY_LEVEL.computeIfAbsent(p.dimension, k -> new LinkedHashMap<>()).put(p.key, p.area));
    }

    /** Adds or replaces {@code key}'s area (a carried jammer re-puts each tick). Any thread. */
    public static void put(ServerLevel level, Object key, Area area) {
        if (WorldInbox.offWorld()) {
            PUTS.post(new Put(level.dimension(), key, area));
            return;
        }
        drainPuts();
        BY_LEVEL.computeIfAbsent(level.dimension(), k -> new LinkedHashMap<>()).put(key, area);
    }

    /** Live areas, lapsed ones pruned. */
    public static List<Area> live(ServerLevel level) {
        drainPuts();
        Map<Object, Area> areas = BY_LEVEL.get(level.dimension());
        if (areas == null || areas.isEmpty()) {
            return List.of();
        }
        long now = level.getGameTime();
        List<Area> out = new ArrayList<>(areas.size());
        for (Iterator<Map.Entry<Object, Area>> it = areas.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Object, Area> e = it.next();
            if (e.getValue().until <= now) {
                it.remove();
                HEAT_IDS.remove(e.getKey());
            } else {
                out.add(e.getValue());
            }
        }
        return out;
    }

    /** Product of every {@code band} TARGET area covering {@code at}. */
    public static float factorAt(ServerLevel level, Band band, Vec3 at) {
        return factorAt(level, band, Scope.TARGET, at, 0L);
    }

    private static float factorAt(ServerLevel level, Band band, Scope scope, Vec3 at, long self) {
        float f = 1.0f;
        Ground ground = Ground.of(level);
        for (Area a : live(level)) {
            if (a.band == band && a.scope == scope && (self == 0L || a.emitter != self) && a.covers(ground, at.x, at.y, at.z)) {
                f *= a.factor;
            }
        }
        return f;
    }

    /** Fraction of a radar's normal range at which it sees something at {@code at} through jamming. */
    public static double radarReach(ServerLevel level, Vec3 at) {
        return reach(factorAt(level, Band.RADAR, at));
    }

    /** {@link #radarReach(ServerLevel, Vec3)} of {@code target}, its own jamming excepted. */
    public static double radarReach(ServerLevel level, Entity target) {
        return reach(factorAt(level, Band.RADAR, Scope.TARGET, target.position(), SourceIds.of(target)));
    }

    /** Fraction of its normal range left to a radar standing at {@code at}: SENSOR areas. */
    public static double radarSight(ServerLevel level, Vec3 at) {
        return reach(factorAt(level, Band.RADAR, Scope.SENSOR, at, 0L));
    }

    private static double reach(float factor) {
        return factor >= 1.0f ? 1.0 : Math.pow(Math.max(0.0f, factor), 0.25);
    }

    /** {@code snapshot} plus every area that reaches it; heat contacts are never their own glare. */
    public static TargetSnapshot apply(Ground ground, List<Area> areas, TargetSnapshot snapshot) {
        if (areas.isEmpty() || SourceIds.isHeat(snapshot.sourceId())) {
            return snapshot;
        }
        List<Countermeasure> extra = null;
        for (Area a : areas) {
            if (a.scope == Scope.SENSOR || (a.emitter == 0L || a.emitter != snapshot.sourceId())
                    && a.covers(ground, snapshot.x(), snapshot.y(), snapshot.z())) {
                if (extra == null) {
                    extra = new ArrayList<>(2);
                }
                extra.add(new Effect(ground, a));
            }
        }
        if (extra == null) {
            return snapshot;
        }
        Countermeasure[] carried = snapshot.countermeasure();
        Countermeasure[] all = new Countermeasure[carried.length + extra.size()];
        System.arraycopy(carried, 0, all, 0, carried.length);
        for (int i = 0; i < extra.size(); i++) {
            all[carried.length + i] = extra.get(i);
        }
        return new TargetSnapshot(snapshot.sourceId(), snapshot.kind(), snapshot.x(), snapshot.y(), snapshot.z(),
                snapshot.vx(), snapshot.vy(), snapshot.vz(), snapshot.signature(), all, snapshot.emcon(),
                snapshot.iffCode(), snapshot.buried(), snapshot.inWater());
    }

    @Override
    public void collect(ServerLevel level, AABB volume, TargetSink sink) {
        drainPuts();
        Map<Object, Area> areas = BY_LEVEL.get(level.dimension());
        if (areas == null) {
            return;
        }
        long now = level.getGameTime();
        for (Map.Entry<Object, Area> e : areas.entrySet()) {
            Area a = e.getValue();
            if (a.heat <= 0.0f || a.until <= now || !volume.contains(a.at)) {
                continue;
            }
            int id = HEAT_IDS.computeIfAbsent(e.getKey(), k -> nextHeatId++);
            sink.accept(new TargetSnapshot(SourceIds.ofHeat(id), ContactClass.UNKNOWN, a.at.x, a.at.y, a.at.z,
                    0, 0, 0, new Signature(0, 0, a.heat, 0, 0), TargetSnapshot.NO_COUNTERMEASURES,
                    EmconState.ACTIVE, 0L, false));
        }
    }

    public static void shutdown() {
        PUTS.clear();
        BY_LEVEL.clear();
        HEAT_IDS.clear();
    }
}
