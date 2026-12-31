package com.wf.wflib.missile.api;

import java.util.ArrayList;
import com.wf.wflib.core.api.Turn;
import com.wf.wflib.core.api.Ground;
import com.wf.wflib.compat.api.WarforgeCompat;
import com.wf.wflib.recon.api.ContactClass;
import com.wf.wflib.recon.api.ReconNet;
import com.wf.wflib.recon.api.ReconNetwork;
import com.wf.wflib.core.api.ChunkTicketOps;
import com.wf.wflib.recon.api.SensorHandle;
import com.wf.wflib.recon.api.SensorSpec;
import com.wf.wflib.recon.api.TrackResolver;
import com.wf.wflib.recon.api.IffState;
import com.wf.wflib.recon.api.Track;
import com.wf.wflib.recon.api.TrackPicture;
import com.wf.wflib.recon.api.TrackQuality;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;


public final class InterceptBattery {

    public static final Set<ContactClass> ENGAGED_CLASSES = EnumSet.of(ContactClass.MISSILE, ContactClass.DRONE);
    public static final double MAX_TRACK_ERROR = 32.0;
    public static final int CLAIM_TICKS = 120;
    private static final double LISTENER_MARGIN = 80.0;
    private static final int SWEEP_TICKS = 4;
    private static final int LAY_TIMEOUT = 100;


    public record Settings(double range, boolean organic, double mast, int salvo, int spacing, int cooldown,
                           boolean early) {

        public Settings(double range, boolean organic, double mast, int salvo, int spacing, int cooldown) {
            this(range, organic, mast, salvo, spacing, cooldown, false);
        }
    }

    /** In the battery's coordinates. A track-derived early shot: the target's identity and the meeting point solved from the network picture. */
    public record EarlyShot(UUID targetId, Vec3 targetPos, Vec3 targetVel, long observedTick, Vec3 meetPoint) {
    }

    public interface Mount {

        Vec3 muzzle();

        UUID controlId();

        @Nullable
        UUID team();

        long netId();

        double interceptorSpeed();

        boolean lay(Vec3 aimPoint);

        boolean fire(InterceptTarget target);

        /** Fires an interceptor at a network-tracked target at {@code shot.meetPoint()}; false if not supported. */
        default boolean fireEarly(EarlyShot shot) {
            return false;
        }

        boolean valid();
    }

    public enum State {
        IDLE, NO_ROUND, NO_PICTURE, LAYING, FIRED, COOLDOWN
    }

    private final Mount mount;
    private final long claimant;
    private final Object listenerKey;
    private final Listener listener = new Listener();
    private double listenRange;
    @Nullable
    private UUID target;
    @Nullable
    private ReconNetwork targetNet;
    @Nullable
    private Track targetTrack;
    private int left;
    private int wait;
    private int laying;
    @Nullable
    private BlockPos sensorAt;
    private long sensorNet;
    @Nullable
    private volatile SensorHandle sensor;

    public InterceptBattery(Mount mount, long claimant, Object listenerKey) {
        this.mount = mount;
        this.claimant = claimant;
        this.listenerKey = listenerKey;
    }

    @Nullable
    public UUID target() {
        return this.target;
    }

    public State tick(ServerLevel sl, Settings settings) {
        this.listenRange = settings.range() + LISTENER_MARGIN;
        MissileListenerData.get(sl).register(this.listenerKey, this.listener);
        long net = this.mount.netId();
        if (settings.organic()) {
            BlockPos at = BlockPos.containing(this.mount.muzzle());
            if (this.sensorAt != null && (!this.sensorAt.equals(at) || this.sensorNet != net)) {
                ReconNet.unregisterSensor(sl, this.sensorAt, this.sensorNet);
                this.sensor = null;
            }
            UUID side = this.mount.team();
            SensorSpec spec = SensorSpec.surveillanceRadar(net, settings.range())
                    .withMast(settings.mast()).withSweep(SWEEP_TICKS)
                    .withIff(side == null ? net : ReconNet.netId(side));
            SensorHandle held = ReconNet.touchSensor(sl, this.sensor, at, spec);
            if (held != null) {
                this.sensor = held;
            } else {
                this.sensor = null;
                ChunkTicketOps.run(sl, () -> {
                    if (this.sensorAt != null && this.sensorAt.equals(at) && this.sensorNet == net) {
                        this.sensor = ReconNet.registerSensor(sl, at, spec);
                    }
                });
            }
            this.sensorAt = at;
            this.sensorNet = net;
        } else {
            this.dropSensor(sl);
        }
        if (settings.early()) {
            return this.tickEarly(sl, settings);
        }
        if (this.wait > 0) {
            this.wait--;
            return this.target == null ? State.COOLDOWN : State.LAYING;
        }
        double speed = this.mount.interceptorSpeed();
        if (Double.isNaN(speed)) {
            this.forget();
            return State.NO_ROUND;
        }
        InterceptTarget engaged = this.engaged(sl);
        if (engaged == null) {
            ReconNetwork picture = ReconNet.existing(sl, net);
            if (picture == null) {
                return State.NO_PICTURE;
            }
            engaged = this.acquire(sl, picture, settings.range());
            if (engaged == null) {
                return State.IDLE;
            }
            this.left = settings.salvo();
            this.laying = 0;
        }
        this.targetNet.claim(this.targetTrack.id(), this.claimant, sl.getGameTime(), CLAIM_TICKS);
        Entity e = engaged.interceptEntity();
        Vec3 muzzle = this.mount.muzzle();
        Turn there = Ground.of(sl).view(muzzle.x, muzzle.z, e.getX(), e.getZ());
        Vec3 at = there.point(e.position());
        Vec3 velocity = there.direction(e.getDeltaMovement());
        double t = Lead.time(at.subtract(muzzle), velocity, speed);
        if (!this.mount.lay(t > 0.0 ? at.add(velocity.scale(t)) : at)) {
            if (++this.laying > LAY_TIMEOUT) {
                this.forget();
            }
            return State.LAYING;
        }
        if (!this.mount.fire(engaged)) {
            return State.LAYING;
        }
        if (--this.left > 0) {
            this.wait = settings.spacing();
        } else {
            this.forget();
            this.wait = settings.cooldown();
        }
        return State.FIRED;
    }

    /** The current target, still worth a shot, or null (forgotten). */
    @Nullable
    private InterceptTarget engaged(ServerLevel sl) {
        if (this.target == null) {
            return null;
        }
        InterceptTarget t = InterceptTargets.of(sl.getEntity(this.target));
        if (t != null && this.engageable(t)) {
            return t;
        }
        this.forget();
        return null;
    }

    private void forget() {
        this.target = null;
        this.targetNet = null;
        this.targetTrack = null;
    }

    /** Early fire: engage any hostile network track the battery can solve a meeting point for. */
    private State tickEarly(ServerLevel sl, Settings settings) {
        if (this.wait > 0) {
            this.wait--;
            return this.target == null ? State.COOLDOWN : State.LAYING;
        }
        double speed = this.mount.interceptorSpeed();
        if (Double.isNaN(speed)) {
            this.forget();
            return State.NO_ROUND;
        }
        ReconNetwork net = ReconNet.existing(sl, this.mount.netId());
        if (net == null) {
            return State.NO_PICTURE;
        }
        long now = sl.getGameTime();
        Track track = this.earlyEngaged(sl, net, now);
        if (track == null) {
            UUID id = this.acquireEarly(sl, net, now);
            if (id == null) {
                return State.IDLE;
            }
            track = this.targetTrack;
            this.target = id;
            this.targetNet = net;
            this.left = settings.salvo();
            this.laying = 0;
        }
        net.claim(track.id(), this.claimant, now, CLAIM_TICKS);
        Vec3 muzzle = this.mount.muzzle();
        Track seen = track.seenFrom(Ground.of(sl), muzzle.x, muzzle.z);
        Vec3 tPos = Vec3.ZERO.add(seen.predictedX(now), seen.predictedY(now), seen.predictedZ(now));
        Vec3 tVel = Vec3.ZERO.add(seen.vx(), seen.vy(), seen.vz());
        double t = Lead.time(tPos.subtract(muzzle), tVel, speed);
        if (t <= 0.0) {
            this.forget();
            return State.IDLE;
        }
        Vec3 meet = tPos.add(tVel.scale(t));
        if (!this.mount.lay(meet)) {
            if (++this.laying > LAY_TIMEOUT) {
                this.forget();
            }
            return State.LAYING;
        }
        if (!this.mount.fireEarly(new EarlyShot(this.target, tPos, tVel, now, meet))) {
            return State.LAYING;
        }
        if (--this.left > 0) {
            this.wait = settings.spacing();
        } else {
            this.forget();
            this.wait = settings.cooldown();
        }
        return State.FIRED;
    }

    @Nullable
    private Track earlyEngaged(ServerLevel sl, ReconNetwork net, long now) {
        if (this.target == null || this.targetTrack == null || !this.targetExists(sl, this.target)) {
            this.forget();
            return null;
        }
        TrackPicture picture = net.picture();
        List<Track> tracks = picture.tracks();
        for (int i = 0; i < tracks.size(); i++) {
            Track t = tracks.get(i);
            if (t.id().equals(this.targetTrack.id())) {
                if (!this.trackEngageable(t)) {
                    this.forget();
                    return null;
                }
                this.targetTrack = t;
                this.targetNet = net;
                return t;
            }
        }
        this.forget();
        return null;
    }

    @Nullable
    private UUID acquireEarly(ServerLevel sl, ReconNetwork net, long now) {
        Vec3 m = this.mount.muzzle();
        Ground ground = Ground.of(sl);
        List<Track> candidates = net.picture().tracks().stream()
                .filter(t -> this.trackEngageable(t)
                        && !net.claimedByOther(t.id(), this.claimant, now))
                .sorted(Comparator.comparingDouble(t -> distanceSq(ground, t, m)))
                .toList();
        for (Track track : candidates) {
            UUID id = this.resolveEarlyTarget(sl, track, now);
            if (id != null) {
                this.targetNet = net;
                this.targetTrack = track;
                return id;
            }
        }
        return null;
    }

    private static double distanceSq(Ground ground, Track t, Vec3 from) {
        return t.seenFrom(ground, from.x, from.z).distanceSqTo(from.x, from.y, from.z);
    }

    private boolean trackEngageable(Track t) {
        return (t.guess() == ContactClass.UNKNOWN || ENGAGED_CLASSES.contains(t.guess()))
                && t.quality().atLeast(TrackQuality.CONFIRMED)
                && t.iff() != IffState.FRIENDLY;
    }

    @Nullable
    private UUID resolveEarlyTarget(ServerLevel sl, Track track, long now) {
        double error = Math.max(MAX_TRACK_ERROR, track.predictedError(now) + 16.0);
        double px = track.predictedX(now);
        double py = track.predictedY(now);
        double pz = track.predictedZ(now);
        Ground ground = Ground.of(sl);
        SimMissile best = null;
        double bestSq = error * error;
        for (SimMissile sm : SimMissileManager.tier(sl).view()) {
            if (!this.hostileSim(sm)) {
                continue;
            }
            double dy = sm.simY - py;
            double dsq = ground.horizontalSq(px, pz, sm.pos.x, sm.pos.z) + dy * dy;
            if (dsq <= bestSq) {
                bestSq = dsq;
                best = sm;
            }
        }
        if (best != null) {
            return best.id;
        }
        Entity resolved = TrackResolver.resolve(sl, Entity.class, track, error, e -> {
            InterceptTarget t = InterceptTargets.of(e);
            return t != null && this.engageable(t);
        });
        return resolved == null ? null : resolved.getUUID();
    }

    private boolean hostileSim(SimMissile sm) {
        return sm.role == SimMissile.Role.NORMAL
                && !this.mount.controlId().equals(sm.controlId)
                && !this.mount.controlId().equals(sm.id)
                && !WarforgeCompat.areFactionsFriendly(this.mount.team(), sm.teamId);
    }

    private boolean targetExists(ServerLevel sl, UUID id) {
        Entity e = sl.getEntity(id);
        if (e != null) {
            InterceptTarget t = InterceptTargets.of(e);
            return t != null && this.engageable(t);
        }
        SimMissile sm = SimMissileManager.find(sl, id);
        return sm != null && this.hostileSim(sm);
    }


    @Nullable
    private InterceptTarget acquire(ServerLevel sl, ReconNetwork net, double range) {
        long now = sl.getGameTime();
        Vec3 m = this.mount.muzzle();
        Ground ground = Ground.of(sl);
        double r2 = range * range;
        List<Track> candidates = net.picture().tracks().stream()
                .filter(t -> (t.guess() == ContactClass.UNKNOWN || ENGAGED_CLASSES.contains(t.guess()))
                        && t.quality().atLeast(TrackQuality.CONFIRMED)
                        && t.iff() != IffState.FRIENDLY
                        && distanceSq(ground, t, m) <= r2
                        && !net.claimedByOther(t.id(), this.claimant, now))
                .sorted(Comparator.comparingDouble(t -> distanceSq(ground, t, m)))
                .toList();
        for (Track track : candidates) {
            Entity resolved = TrackResolver.resolve(sl, Entity.class, track, MAX_TRACK_ERROR,
                    e -> {
                        InterceptTarget t = InterceptTargets.of(e);
                        return t != null && this.engageable(t);
                    });
            if (resolved != null) {
                this.target = resolved.getUUID();
                this.targetNet = net;
                this.targetTrack = track;
                return InterceptTargets.of(resolved);
            }
        }
        return null;
    }

    private boolean engageable(InterceptTarget t) {
        return t.interceptEngageable() && hostile(t, this.mount.controlId(), this.mount.team());
    }

    public static boolean hostile(InterceptTarget t, UUID controlId, @Nullable UUID team) {
        return !controlId.equals(t.interceptEntity().getUUID()) && !controlId.equals(t.interceptControlId())
                && !WarforgeCompat.areFactionsFriendly(team, t.interceptTeamId());
    }

    public static void arm(MissileEntity interceptor, UUID controlId, @Nullable UUID team, Entity target) {
        interceptor.setControlId(controlId);
        interceptor.setTeamId(team);
        interceptor.interceptor().setLock(target.getUUID());
    }


    @Nullable
    public static Entity lockCandidate(Level level, Vec3 eye, Vec3 look, double range, double cone,
                                       Predicate<Entity> filter) {
        Vec3 dir = look.normalize();
        Vec3 end = eye.add(dir.scale(range));
        double cos = Math.cos(cone);
        Entity best = null;
        double bestCos = cos;
        Ground ground = Ground.of(level);
        List<Entity> found = new ArrayList<>();
        for (AABB area : ground.areas(new AABB(eye, end).inflate(range * Math.tan(cone) + 1.0))) {
            found.addAll(level.getEntities((Entity) null, area, e -> {
                InterceptTarget t = InterceptTargets.of(e);
                return t != null && t.interceptEngageable() && filter.test(e);
            }));
        }
        for (Entity e : found) {
            Vec3 to = ground.seen(eye, e.getBoundingBox().getCenter()).subtract(eye);
            double len = to.length();
            if (len < 1.0e-3 || len > range) {
                continue;
            }
            double c = to.dot(dir) / len;
            if (c > bestCos) {
                bestCos = c;
                best = e;
            }
        }
        return best;
    }

    /** Leave the world: listener, organic sensor. */
    public void release(ServerLevel sl) {
        MissileListenerData.get(sl).deregister(this.listenerKey);
        this.dropSensor(sl);
        this.forget();
    }

    private void dropSensor(ServerLevel sl) {
        if (this.sensorAt != null) {
            ReconNet.unregisterSensor(sl, this.sensorAt, this.sensorNet);
            this.sensorAt = null;
            this.sensor = null;
        }
    }

    private final class Listener implements IMissileListener {

        @Override
        public Vec3 listenerCenter() {
            return InterceptBattery.this.mount.muzzle();
        }

        @Override
        public double listenerRange() {
            return InterceptBattery.this.listenRange;
        }

        @Override
        public boolean listenerValid() {
            return InterceptBattery.this.mount.valid();
        }
    }
}
