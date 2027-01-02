package com.wf.wflib.ragdoll;

import com.wf.wflib.core.api.RegionLease;
import com.wf.ahf.geometry.Obb;
import com.wf.ahf.hit.AhfHitSource;
import com.wf.ahf.lagcomp.EntityHistory;
import com.wf.ahf.lagcomp.Snapshot;
import com.wf.ahf.part.HitboxPart;
import com.wf.ahf.rig.HumanoidRig;
import com.wf.wflib.physics.api.BoxBuffer;
import com.wf.wflib.physics.api.ChunkCollisionCache;
import com.wf.wflib.damage.api.BodyImpulses;
import com.wf.wflib.ragdoll.api.Ragdolls;
import com.wf.wflib.ragdoll.api.sim.Ragdoll;
import com.wf.wflib.ragdoll.api.sim.RagdollPose;
import com.wf.wflib.ragdoll.api.sim.Skeleton;
import com.wf.wflib.round.api.RoundDamageSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix3d;
import org.joml.Quaterniond;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.joml.Vector3d;

/** Tick slot {@code TickOrder.RAGDOLL}. Tick thread. */
public final class RagdollServer {

    private static final int BLEND_TICKS = 14;
    /** Held impulse lifetime: the hit lands before the medical tick that downs the player. */
    private static final int PENDING_TICKS = 30;
    private static final double MAX_START_SPEED = 30.0;
    /** Round momentum -> sim impulse; cap N s. */
    private static final double ROUND_GAIN = 2.0, ROUND_MAX = 150.0;
    /** Blast knockback, blocks/tick -> throw, m/s. */
    private static final double PUSH_SPEED = 12.0;
    /** Getting up: floor searched this far under the pelvis; free height the squat / standing needs, m. */
    private static final double FOOTING = 1.2, HEADROOM = 1.35, STANDROOM = 1.85;
    /** Sleeping body: ticks between looks for a vehicle. */
    private static final int HULL_WATCH = 5;
    /** Deeper drops all read as high, m. */
    private static final double GROUND_REACH = 6.0;
    /** Rounds carry little momentum; the shove is feel, capped so a limb never whips. */
    private static final double HIT_IMPULSE_PER_DAMAGE = 1.2, HIT_IMPULSE_MAX = 22.0;
    private static final double BLAST_SPEED_PER_DAMAGE = 0.35, BLAST_SPEED_MAX = 14.0;
    /** Carry: lift arc length, ticks; waist on the right shoulder, legs forward tilted up, chest folds down the back. */
    private static final int LIFT_TICKS = 12;
    private static final double LIFT_ARC = 0.3;
    private static final double SHOULDER_Y = 1.40, SHOULDER_SIDE = 0.2, CARRY_TILT = Math.toRadians(15);
    /** Carrier's torso as a world box: limbs hang off its faces; higher / wider props the legs up level. */
    private static final double CARRIER_TOP = 1.15, CARRIER_HALF = 0.15;
    /** Carrier further than this from the lifted body => let go (teleport, knockback). */
    private static final double CARRY_SLIP = 3.0;
    /** Dragged limb's slope toward the mouth, rise per run. */
    private static final double DRAG_RISE = 0.35;
    /** Share of the wrong twist taken out per tick. */
    private static final double DRAG_ROLL = 0.15;

    private static final class Body implements Ragdoll.World {
        final LivingEntity entity;
        /** Corpse: never stands, no fall damage. */
        final boolean inert;
        final Level level;
        final EnumSet<Ragdolls.Reason> reasons = EnumSet.noneOf(Ragdolls.Reason.class);
        Ragdoll sim;
        final BoxBuffer buffer = new BoxBuffer();
        double[] flat = new double[64 * 6];
        ChunkCollisionCache cache;
        final ImpactMeter impact = new ImpactMeter();
        final Reflexes reflexes = new Reflexes();
        boolean flexed;
        long blasted = Long.MIN_VALUE;
        long section = Long.MIN_VALUE;
        boolean sentRest;
        long epoch = -1, support;
        LivingEntity carrier;
        /** Gripped body; {@link Skeleton#TORSO} = shouldered, else dragged by it. */
        int held;
        double reach, height;
        /** Dragged on its back. */
        boolean faceUp;
        /** Non-null: {@link GetUp} writes the sim, physics rests, hits are held. */
        GetUp getUp;
        int lift;
        final double[] liftFrom = new double[7], target = new double[7];
        final Hulls hulls = new Hulls();
        /** Centre of mass velocity before this tick's hits, m/s. */
        final double[] before = new double[3];

        Body(LivingEntity entity, boolean inert) {
            this.entity = entity;
            this.inert = inert;
            this.level = entity.level();
        }

        @Override
        public int collect(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
            buffer.clear();
            AABB bounds = new AABB(minX, minY, minZ, maxX, maxY, maxZ);
            cache.prepare(level, bounds);
            cache.collectBoxes(bounds, buffer);
            int n = buffer.size();
            if (flat.length < (n + 1) * 6) {
                flat = new double[(n + 1) * 12];
            }
            for (int i = 0; i < n; i++) {
                flat[i * 6] = buffer.minX(i);
                flat[i * 6 + 1] = buffer.minY(i);
                flat[i * 6 + 2] = buffer.minZ(i);
                flat[i * 6 + 3] = buffer.maxX(i);
                flat[i * 6 + 4] = buffer.maxY(i);
                flat[i * 6 + 5] = buffer.maxZ(i);
            }
            if (carrier != null && held == Skeleton.TORSO && lift >= LIFT_TICKS) {
                double r = CARRIER_HALF;
                flat[n * 6] = carrier.getX() - r;
                flat[n * 6 + 1] = carrier.getY();
                flat[n * 6 + 2] = carrier.getZ() - r;
                flat[n * 6 + 3] = carrier.getX() + r;
                flat[n * 6 + 4] = carrier.getY() + CARRIER_TOP;
                flat[n * 6 + 5] = carrier.getZ() + r;
                n++;
            }
            return n;
        }

        @Override
        public double[] boxes() {
            return flat;
        }

        @Override
        public int movers() {
            return hulls.count;
        }

        @Override
        public double[] moverData() {
            return hulls.data;
        }
    }

    private enum Kind {HIT, BLAST, RAM, LANDED, TOPPLED}

    private record Pending(long tick, Vec3 at, Vec3 impulse, Kind kind) {
    }

    /** Never held across entity moves, entity queries or damage: on the main thread those wait for regions whose threads queue here. See {@link #unlocked}. */
    private static final ReentrantLock LOCK = new ReentrantLock();
    private static final Map<Integer, Body> BODIES = new ConcurrentHashMap<>();
    private static final Map<Integer, List<Pending>> PENDING = new HashMap<>();
    private static final Random RANDOM = new Random();
    private static volatile Skeleton skeleton;
    private static long stepNanos, steps;
    private static final BlockPos.MutableBlockPos CURSOR = new BlockPos.MutableBlockPos();

    private RagdollServer() {
    }

    /** Awake step cost, cumulative. */
    public static long stepNanos() {
        return stepNanos;
    }

    public static long steps() {
        return steps;
    }

    public static Skeleton skeleton() {
        Skeleton s = skeleton;
        if (s == null) {
            s = new Skeleton(HumanoidRig.baseSpec(HitboxPart.HEAD), HumanoidRig.baseSpec(HitboxPart.TORSO),
                    HumanoidRig.baseSpec(HitboxPart.LEFT_ARM), HumanoidRig.baseSpec(HitboxPart.RIGHT_ARM),
                    HumanoidRig.baseSpec(HitboxPart.LEFT_LEG), HumanoidRig.baseSpec(HitboxPart.RIGHT_LEG));
            skeleton = s;
        }
        return s;
    }

    public static void set(ServerPlayer player, Ragdolls.Reason reason, boolean on) {
        LOCK.lock();
        try {
            int id = player.getId();
            Body body = BODIES.get(id);
            RagdollStore store = RagdollStore.of(false);
            if (on) {
                RagdollStore.Track old = store.track(id);
                if (old != null && old.released()) {
                    store.close(id);
                    body = null;
                }
                if (body == null) {
                    body = new Body(player, false);
                    BODIES.put(id, body);
                }
                body.reasons.add(reason);
                if (reason == Ragdolls.Reason.DOWNED) {
                    fallBack(body);
                }
            } else if (body != null && body.reasons.remove(reason) && body.reasons.isEmpty()) {
                RagdollStore.Track track = store.track(id);
                if (body.sim != null && track != null && !track.released()) {
                    stand(store, body);
                }
            }
        } finally {
            LOCK.unlock();
        }
    }

    public static boolean held(ServerPlayer player) {
        Body body = BODIES.get(player.getId());
        return body != null && !body.reasons.isEmpty();
    }

    public static boolean downed(ServerPlayer player) {
        Body body = BODIES.get(player.getId());
        return body != null && body.reasons.contains(Ragdolls.Reason.DOWNED);
    }

    public static Vec3 velocity(LivingEntity entity) {
        LOCK.lock();
        try {
            Body body = BODIES.get(entity.getId());
            if (body == null || body.sim == null) {
                return null;
            }
            double[] v = new double[3];
            body.sim.drift(v);
            return new Vec3(v[0], v[1], v[2]);
        } finally {
            LOCK.unlock();
        }
    }

    static final BodyImpulses.Listener IMPULSES = new BodyImpulses.Listener() {
        @Override
        public void hit(ServerPlayer victim, Vec3 at, Vec3 impulse) {
            double size = impulse.length() * ROUND_GAIN;
            RagdollServer.impulse(victim, at, impulse.scale(ROUND_GAIN * Math.min(1.0, ROUND_MAX / Math.max(size, 1.0e-6))));
        }

        @Override
        public void blast(ServerPlayer victim, Vec3 push) {
            double speed = Math.min(push.length() * PUSH_SPEED, BLAST_SPEED_MAX);
            if (speed > 1.0e-3) {
                RagdollServer.blast(victim, push.normalize().add(0, 0.35, 0).normalize().scale(speed));
            }
        }

        @Override
        public void ram(ServerPlayer victim, Vec3 at, Vec3 gained) {
            RagdollServer.ram(victim, at, gained);
        }
    };

    private static void ram(LivingEntity entity, Vec3 at, Vec3 gained) {
        LOCK.lock();
        try {
            Body body = BODIES.get(entity.getId());
            if (loose(body)) {
                body.sim.ram(at.y, gained.x, gained.y, gained.z);
                body.reflexes.hit(-1);
                body.impact.pushed();
                body.sentRest = false;
            } else {
                hold(entity, new Pending(entity.level().getGameTime(), at, gained, Kind.RAM));
            }
        } finally {
            LOCK.unlock();
        }
    }

    public static void impulse(LivingEntity entity, Vec3 at, Vec3 impulse) {
        LOCK.lock();
        try {
            Body body = BODIES.get(entity.getId());
            if (loose(body)) {
                body.reflexes.hit(shove(body.sim, at, impulse));
                body.impact.pushed();
                body.sentRest = false;
            } else {
                hold(entity, new Pending(entity.level().getGameTime(), at, impulse, Kind.HIT));
            }
        } finally {
            LOCK.unlock();
        }
    }

    public static void landed(ServerPlayer player) {
        LOCK.lock();
        try {
            hold(player, new Pending(player.level().getGameTime(), Vec3.ZERO, Vec3.ZERO, Kind.LANDED));
        } finally {
            LOCK.unlock();
        }
    }

    public static void toppled(ServerPlayer player, double floor, double height, double vx, double vz) {
        LOCK.lock();
        try {
            hold(player, new Pending(player.level().getGameTime(), new Vec3(height, floor, 0), new Vec3(vx, 0, vz), Kind.TOPPLED));
        } finally {
            LOCK.unlock();
        }
    }

    private static boolean loose(Body body) {
        return body != null && body.sim != null && body.getUp == null;
    }

    /** False: not lying free, no floor or no room to rise. */
    public static boolean getUp(ServerPlayer p, boolean stand) {
        LOCK.lock();
        try {
            Body body = BODIES.get(p.getId());
            RagdollStore.Track track = RagdollStore.of(false).track(p.getId());
            if (!loose(body) || body.reasons.contains(Ragdolls.Reason.DOWNED) || body.carrier != null || track == null || track.released()) {
                return false;
            }
            GetUp way = new GetUp(body.sim, p.getYRot(), stand);
            double ground = ground(body);
            if (Double.isNaN(ground) || (stand || way.route != GetUp.Route.ROLL) && !headroom(body, ground, stand ? STANDROOM : HEADROOM)) {
                return false;
            }
            body.getUp = way;
            return true;
        } finally {
            LOCK.unlock();
        }
    }

    /** Ticks until up, -1 when not getting up. */
    public static int getUpLeft(ServerPlayer p) {
        Body body = BODIES.get(p.getId());
        GetUp way = body == null ? null : body.getUp;
        return way == null ? -1 : way.left();
    }

    public static void fallBack(ServerPlayer p) {
        LOCK.lock();
        try {
            Body body = BODIES.get(p.getId());
            if (body != null) {
                fallBack(body);
            }
        } finally {
            LOCK.unlock();
        }
    }

    /** Back to physics as posed, hits held on the way included. */
    private static void fallBack(Body body) {
        if (body.getUp == null) {
            return;
        }
        body.getUp = null;
        body.sim.wake();
        body.sentRest = false;
        body.impact.clear();
        takeHeld(body, body.entity.getId(), body.level.getGameTime());
        body.impact.pushed();
    }

    /** Highest top under the pelvis, NaN when nothing carries it. */
    private static double ground(Body body) {
        int t = Skeleton.TORSO * 3;
        double x = body.sim.x[t], y = body.sim.x[t + 1], z = body.sim.x[t + 2], top = Double.NaN;
        int n = body.collect(x - 0.1, y - FOOTING, z - 0.1, x + 0.1, y, z + 0.1);
        for (int i = 0; i < n; i++) {
            double h = body.flat[i * 6 + 4];
            if (h <= y && !(h <= top)) {
                top = h;
            }
        }
        return top;
    }

    private static boolean headroom(Body body, double ground, double height) {
        int t = Skeleton.TORSO * 3;
        double x = body.sim.x[t], z = body.sim.x[t + 2];
        int n = body.collect(x - 0.25, ground + 0.6, z - 0.25, x + 0.25, ground + height, z + 0.25);
        for (int i = 0; i < n; i++) {
            if (body.flat[i * 6 + 1] < ground + height && body.flat[i * 6 + 4] > ground + 0.6) {
                return false;
            }
        }
        return true;
    }

    /** Hits of one tick add up; a later tick replaces them. One blast per tick: push and damage both report it. */
    private static void hold(LivingEntity entity, Pending hit) {
        List<Pending> held = PENDING.computeIfAbsent(entity.getId(), k -> new ArrayList<>());
        held.removeIf(p -> p.tick != hit.tick);
        if (hit.kind == Kind.HIT || held.stream().noneMatch(p -> p.kind == hit.kind)) {
            held.add(hit);
        }
    }

    /** World y of a running body's torso, NaN when it is not simulating. */
    public static double torsoY(LivingEntity entity) {
        Body body = BODIES.get(entity.getId());
        return body == null || body.sim == null ? Double.NaN : body.sim.x[Skeleton.TORSO * 3 + 1];
    }

    /**
     * A rope from a running body's torso to {@code anchor}, {@code length} blocks long, for this tick: slack it does nothing,
     * taut it pulls the body like a spring (see {@link Ragdoll#tether}). False when the body is not simulating or is carried.
     */
    public static boolean tether(LivingEntity entity, Vec3 anchor, double length) {
        LOCK.lock();
        try {
            Body body = BODIES.get(entity.getId());
            if (body == null || body.sim == null || body.carrier != null) {
                return false;
            }
            fallBack(body);
            body.sim.tether(anchor.x, anchor.y, anchor.z, length);
            body.sentRest = false;
            return true;
        } finally {
            LOCK.unlock();
        }
    }

    public static void blast(LivingEntity entity, Vec3 velocity) {
        LOCK.lock();
        try {
            Body body = BODIES.get(entity.getId());
            long now = entity.level().getGameTime();
            if (loose(body)) {
                if (body.blasted == now) {
                    return;
                }
                body.blasted = now;
                throwBody(body.sim, velocity);
                body.reflexes.hit(-1);
                body.impact.pushed();
                body.sentRest = false;
            } else {
                hold(entity, new Pending(now, Vec3.ZERO, velocity, Kind.BLAST));
            }
        } finally {
            LOCK.unlock();
        }
    }

    /**
     * {@code corpse} takes over {@code from}'s body: its running sim when ragdolled (pose kept), else a new one from
     * {@code from}'s rig, held hits included. {@code from} is released without a stand-up.
     */
    public static void handOff(LivingEntity from, LivingEntity corpse) {
        LOCK.lock();
        try {
            RagdollStore store = RagdollStore.of(false);
            long now = corpse.level().getGameTime();
            Body old = BODIES.remove(from.getId());
            RagdollStore.Track track = store.track(from.getId());
            Body body = new Body(corpse, true);
            if (old != null && old.sim != null && track != null && !track.released()) {
                body.sim = old.sim;
                body.sim.wake();
                body.cache = old.cache;
                RagdollStore.Track to = store.open(corpse.getId());
                to.push(now).from(body.sim);
                send(body, now, to.newest());
            } else {
                begin(store, body, from, now);
            }
            if (old != null) {
                drop(store, from.getId(), old);
            }
            BODIES.put(corpse.getId(), body);
            place(body, store.track(corpse.getId()).newest());
        } finally {
            LOCK.unlock();
        }
    }

    /** Inert body from {@link #state}. */
    public static void restore(LivingEntity corpse, double[] state) {
        LOCK.lock();
        try {
            Ragdoll sim = new Ragdoll(skeleton());
            System.arraycopy(state, 0, sim.x, 0, sim.x.length);
            System.arraycopy(state, sim.x.length, sim.q, 0, sim.q.length);
            Body body = new Body(corpse, true);
            body.sim = sim;
            body.cache = ChunkCollisionCache.of(corpse.level());
            RagdollStore store = RagdollStore.of(false);
            RagdollStore.Track track = store.open(corpse.getId());
            track.push(corpse.level().getGameTime()).from(sim);
            BODIES.put(corpse.getId(), body);
            place(body, track.newest());
        } finally {
            LOCK.unlock();
        }
    }

    /** Body positions then rotations; null when not simulating. */
    public static double[] state(LivingEntity entity) {
        LOCK.lock();
        try {
            Body body = BODIES.get(entity.getId());
            if (body == null || body.sim == null) {
                return null;
            }
            double[] out = new double[STATE];
            System.arraycopy(body.sim.x, 0, out, 0, body.sim.x.length);
            System.arraycopy(body.sim.q, 0, out, body.sim.x.length, body.sim.q.length);
            return out;
        } finally {
            LOCK.unlock();
        }
    }

    public static final int STATE = Skeleton.BODIES * 7;

    /** {@code carrier} null => let go. Refused: no free running body, already carried, carrier ragdolled. */
    public static boolean carry(LivingEntity entity, LivingEntity carrier) {
        return hold(entity, carrier, Skeleton.TORSO, 0, 0);
    }

    /** {@code part} held by its far end {@code reach} ahead of the carrier, {@code height} up; the rest drags. */
    public static boolean drag(LivingEntity entity, LivingEntity carrier, int part, double reach, double height) {
        return hold(entity, carrier, part, reach, height);
    }

    /** Centre of a running body's {@code part}; null when it is not simulating. */
    public static Vec3 part(LivingEntity entity, int part) {
        Body body = BODIES.get(entity.getId());
        return body == null || body.sim == null ? null
                : new Vec3(body.sim.x[part * 3], body.sim.x[part * 3 + 1], body.sim.x[part * 3 + 2]);
    }

    private static boolean hold(LivingEntity entity, LivingEntity carrier, int part, double reach, double height) {
        LOCK.lock();
        try {
            Body body = BODIES.get(entity.getId());
            if (carrier == null) {
                if (body != null && body.carrier != null) {
                    letGo(body);
                }
                return true;
            }
            RagdollStore.Track track = RagdollStore.of(false).track(entity.getId());
            if (body == null || body.sim == null || body.carrier != null || track == null || track.released()
                    || carrier == entity || BODIES.containsKey(carrier.getId())) {
                return false;
            }
            fallBack(body);
            body.carrier = carrier;
            body.held = part;
            body.reach = reach;
            body.height = height;
            int t = Skeleton.TORSO * 4;
            double[] q = body.sim.q;
            body.faceUp = new Quaterniond(q[t], q[t + 1], q[t + 2], q[t + 3]).transform(new Vector3d(0, 0, -1)).y >= 0;
            body.lift = 0;
            System.arraycopy(body.sim.x, part * 3, body.liftFrom, 0, 3);
            System.arraycopy(body.sim.q, part * 4, body.liftFrom, 3, 4);
            return true;
        } finally {
            LOCK.unlock();
        }
    }

    public static LivingEntity carrier(Entity entity) {
        Body body = BODIES.get(entity.getId());
        return body == null ? null : body.carrier;
    }

    private static void letGo(Body body) {
        body.carrier = null;
        if (body.sim != null) {
            body.sim.release();
        }
    }

    /** Torso target for this tick: lift arc from the pose at pickup, then the shoulder pose. */
    private static void carryTarget(Body body) {
        LivingEntity c = body.carrier;
        double yaw = Math.toRadians(c.yBodyRot);
        double fx = -Math.sin(yaw), fz = Math.cos(yaw), rx = -fz, rz = fx;
        if (body.held != Skeleton.TORSO) {
            dragTarget(body, fx, fz);
            return;
        }
        double ct = Math.cos(CARRY_TILT), st = Math.sin(CARRY_TILT);
        // y (to the feet) forward-up; front (+z, measured: legs only flex toward it) down; x = y cross z.
        Matrix3d m = new Matrix3d(-rx, 0, -rz, fx * ct, st, fz * ct, fx * st, -ct, fz * st);
        Quaterniond rot = m.getNormalizedRotation(new Quaterniond());
        double[] t = body.target;
        t[0] = c.getX() + rx * SHOULDER_SIDE;
        t[1] = c.getY() + SHOULDER_Y + skeleton().half[Skeleton.TORSO][2];
        t[2] = c.getZ() + rz * SHOULDER_SIDE;
        t[3] = rot.x;
        t[4] = rot.y;
        t[5] = rot.z;
        t[6] = rot.w;
        if (body.lift >= LIFT_TICKS) {
            return;
        }
        double k = (body.lift + 1) / (double) LIFT_TICKS, s = k * k * (3 - 2 * k), r = 1 - s;
        double[] f = body.liftFrom;
        double sign = f[3] * t[3] + f[4] * t[4] + f[5] * t[5] + f[6] * t[6] < 0 ? -1 : 1;
        for (int i = 0; i < 3; i++) {
            t[i] = f[i] * r + t[i] * s;
        }
        t[1] += LIFT_ARC * Math.sin(Math.PI * s);
        double n = 0;
        for (int i = 3; i < 7; i++) {
            t[i] = f[i] * r * sign + t[i] * s;
            n += t[i] * t[i];
        }
        n = 1 / Math.sqrt(n);
        for (int i = 3; i < 7; i++) {
            t[i] *= n;
        }
    }

    /** Far end of the held limb in the carrier's mouth, limb turned the short way onto the pull. Its front eased up / down: any other twist props the torso upright. */
    private static void dragTarget(Body body, double fx, double fz) {
        LivingEntity c = body.carrier;
        double[] q = body.sim.q, t = body.target;
        int o = body.held * 4;
        double ease = Math.min(1, (body.lift + 1) / (double) LIFT_TICKS);
        Quaterniond rot = new Quaterniond(q[o], q[o + 1], q[o + 2], q[o + 3]);
        Vector3d down = rot.transform(new Vector3d(0, 1, 0));
        Vector3d pull = new Vector3d(-fx, DRAG_RISE, -fz).normalize();
        new Quaterniond().rotationTo(down, pull).slerp(new Quaterniond(), 1 - ease * 0.5).mul(rot, rot).normalize();
        rot.transform(0, 1, 0, down);
        Vector3d front = rot.transform(new Vector3d(0, 0, -1));
        Vector3d want = new Vector3d(0, body.faceUp ? 1 : -1, 0);
        want.fma(-want.dot(down), down);
        if (want.lengthSquared() > 1.0e-4) {
            double twist = front.angleSigned(want.normalize(), down);
            new Quaterniond().rotationAxis(twist * DRAG_ROLL, down.x, down.y, down.z).mul(rot, rot).normalize();
        }
        double half = skeleton().half[body.held][1];
        double[] at = {c.getX() + fx * body.reach - down.x * half, c.getY() + body.height - down.y * half,
                c.getZ() + fz * body.reach - down.z * half};
        for (int i = 0; i < 3; i++) {
            t[i] = body.liftFrom[i] + (at[i] - body.liftFrom[i]) * ease;
        }
        t[3] = rot.x;
        t[4] = rot.y;
        t[5] = rot.z;
        t[6] = rot.w;
    }

    /** @return the body hit */
    private static int shove(Ragdoll sim, Vec3 at, Vec3 impulse) {
        int best = Skeleton.TORSO;
        double bestD = Double.MAX_VALUE;
        for (int i = 0; i < Skeleton.BODIES; i++) {
            double d = Mth.lengthSquared(sim.x[i * 3] - at.x, sim.x[i * 3 + 1] - at.y, sim.x[i * 3 + 2] - at.z);
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        sim.impulse(best, at.x, at.y, at.z, impulse.x, impulse.y, impulse.z);
        return best;
    }

    /** Feet resist the push on the ground, arms lag it: rotational kick per limb on top of the linear throw. */
    private static void throwBody(Ragdoll sim, Vec3 velocity) {
        sim.kick(velocity.x, velocity.y, velocity.z);
        double speed = velocity.length();
        if (speed < 1.0e-3) {
            return;
        }
        Vec3 dir = velocity.scale(1.0 / speed);
        Vec3 up = new Vec3(0, 1, 0);
        Vec3 armAxis = dir.cross(up);
        double arm = speed * 0.9, leg = speed * 0.45;
        for (int limb : new int[]{Skeleton.LEFT_ARM, Skeleton.RIGHT_ARM, Skeleton.LEFT_FOREARM, Skeleton.RIGHT_FOREARM}) {
            double k = arm * (0.5 + RANDOM.nextDouble());
            sim.spin(limb, armAxis.x * k, armAxis.y * k, armAxis.z * k);
        }
        for (int limb : new int[]{Skeleton.LEFT_LEG, Skeleton.RIGHT_LEG, Skeleton.LEFT_SHIN, Skeleton.RIGHT_SHIN}) {
            double k = -leg * (0.5 + RANDOM.nextDouble());
            sim.spin(limb, armAxis.x * k, armAxis.y * k, armAxis.z * k);
        }
    }

    static void tick(ServerLevel level) {
        LOCK.lock();
        try {
            long now = level.getGameTime();
            if (!PENDING.isEmpty()) {
                PENDING.values().removeIf(held -> now - held.getFirst().tick > PENDING_TICKS);
            }
            if (BODIES.isEmpty()) {
                return;
            }
            RagdollStore store = RagdollStore.of(false);
            for (Iterator<Map.Entry<Integer, Body>> it = BODIES.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<Integer, Body> e = it.next();
                Body body = e.getValue();
                LivingEntity p = body.entity;
                if (body.level != level) {
                    continue;
                }
                if (p.level() != level || p.isRemoved() || p.isSpectator() || p.isPassenger() && body.sim != null) {
                    drop(store, e.getKey(), body);
                    it.remove();
                    continue;
                }
                RagdollStore.Track track = store.track(e.getKey());
                if (track != null && track.released()) {
                    track.tickBlend();
                    if (track.blendDone()) {
                        store.close(e.getKey());
                        it.remove();
                    }
                    continue;
                }
                if (body.sim == null) {
                    if (body.reasons.isEmpty()) {
                        it.remove();
                    } else if (!p.isPassenger()) {
                        begin(store, body, p, now);
                    }
                    continue;
                }
                if (body.carrier != null && !holds(body.carrier, body)) {
                    letGo(body);
                }
                step(level, store, body, now);
            }
        } finally {
            LOCK.unlock();
        }
    }

    private static boolean holds(LivingEntity c, Body body) {
        Body own = BODIES.get(c.getId());
        return !c.isRemoved() && c.isAlive() && !c.isSpectator() && c.level() == body.level && (own == null || own.sim == null)
                && (body.lift < LIFT_TICKS || c.distanceToSqr(body.entity) < Mth.square(CARRY_SLIP + body.reach));
    }

    /** Pose + velocity + held hits from {@code p}; the track is {@code body}'s. */
    private static void begin(RagdollStore store, Body body, LivingEntity p, long now) {
        Ragdoll sim = new Ragdoll(skeleton());
        HumanoidRig.LocalRig rig = HumanoidRig.compute(p);
        double yaw = Math.toRadians(p.yBodyRot);
        double fx = -Math.sin(yaw), fz = Math.cos(yaw), rx = -fz, rz = fx;
        Matrix3d m = new Matrix3d();
        Quaterniond out = new Quaterniond();
        for (HumanoidRig.LocalRig.Slot slot : HumanoidRig.LocalRig.SLOTS) {
            Obb o = slot.get(rig);
            int i = slot.ordinal();
            Vec3 c = o.center();
            sim.x[i * 3] = p.getX() + c.x * rx + c.z * fx;
            sim.x[i * 3 + 1] = p.getY() + c.y;
            sim.x[i * 3 + 2] = p.getZ() + c.x * rz + c.z * fz;
            m.setColumn(0, world(o.axisX(), rx, rz, fx, fz));
            m.setColumn(1, world(o.axisY(), rx, rz, fx, fz));
            m.setColumn(2, world(o.axisZ(), rx, rz, fx, fz));
            m.getNormalizedRotation(out);
            sim.q[i * 4] = out.x;
            sim.q[i * 4 + 1] = out.y;
            sim.q[i * 4 + 2] = out.z;
            sim.q[i * 4 + 3] = out.w;
        }
        Snapshot back = EntityHistory.snapshot(p, now - 3);
        if (back != null) {
            Vec3 v = p.position().subtract(back.pos()).scale(20.0 / 3.0);
            double speed = v.length();
            if (speed > MAX_START_SPEED) {
                v = v.scale(MAX_START_SPEED / speed);
            }
            sim.kick(v.x, v.y, v.z);
        }
        sim.drift(body.before);
        body.sim = sim;
        takeHeld(body, p.getId(), now);
        body.cache = ChunkCollisionCache.of(p.level());
        RagdollStore.Track track = store.open(body.entity.getId());
        track.push(now).from(sim);
        send(body, now, track.newest());
    }

    private static void takeHeld(Body body, int id, long now) {
        Ragdoll sim = body.sim;
        for (Pending pending : Objects.requireNonNullElse(PENDING.remove(id), List.<Pending>of())) {
            if (now - pending.tick > PENDING_TICKS) {
                continue;
            }
            switch (pending.kind) {
                case BLAST -> throwBody(sim, pending.impulse);
                case RAM -> sim.ram(pending.at.y, pending.impulse.x, pending.impulse.y, pending.impulse.z);
                case HIT -> body.reflexes.hit(shove(sim, pending.at, pending.impulse));
                case LANDED -> body.impact.charged();
                case TOPPLED -> {
                    sim.topple(pending.at.y, pending.at.x, pending.impulse.x, pending.impulse.z);
                    body.reflexes.alert();
                }
            }
        }
    }

    private static Vector3d world(Vec3 axis, double rx, double rz, double fx, double fz) {
        return new Vector3d(axis.x * rx + axis.z * fx, axis.y, axis.x * rz + axis.z * fz);
    }

    private static void step(ServerLevel level, RagdollStore store, Body body, long now) {
        LivingEntity p = body.entity;
        Ragdoll sim = body.sim;
        RagdollStore.Track track = store.track(p.getId());
        if (body.getUp != null) {
            double ground = ground(body);
            if (Double.isNaN(ground)) {
                fallBack(body);
            } else {
                body.getUp.step(sim, p.getYRot(), ground, body);
                GetUp.keepOut(sim, body);
                Arrays.fill(body.before, 0);
                publish(level, track, body, now);
                return;
            }
        }
        if (body.carrier != null) {
            carryTarget(body);
            sim.grip(body.held, body.target);
            body.lift++;
        }
        if (body.carrier != null) {
            body.hulls.clear();
        } else if (!sim.asleep || (now + p.getId()) % HULL_WATCH == 0) {
            unlocked(() -> body.hulls.gather(level, p, sim, body.before));
            if (gone(body, sim)) {
                return;
            }
            if (sim.asleep && body.hulls.stirred()) {
                sim.wake();
            }
        }
        if (sim.asleep) {
            long epoch = body.cache.epoch();
            if (epoch == body.epoch) {
                return;
            }
            body.epoch = epoch;
            long support = support(body);
            if (support == body.support) {
                return;
            }
            body.support = support;
            sim.wake();
        }
        double tx = sim.x[Skeleton.TORSO * 3], tz = sim.x[Skeleton.TORSO * 3 + 2];
        if (body.inert && sim.x[Skeleton.TORSO * 3 + 1] < level.getMinBuildHeight()) {
            return;
        }
        if (!level.hasChunksAt(Mth.floor(tx - 3), Mth.floor(tz - 3), Mth.floor(tx + 3), Mth.floor(tz + 3))) {
            return;
        }
        for (int i = 0; i < Skeleton.BODIES; i++) {
            CURSOR.set(Mth.floor(sim.x[i * 3]), Mth.floor(sim.x[i * 3 + 1]), Mth.floor(sim.x[i * 3 + 2]));
            FluidState fluid = level.getFluidState(CURSOR);
            sim.submerged[i] = fluid.isEmpty() || !fluid.is(FluidTags.WATER) && !fluid.is(FluidTags.LAVA) ? 0.0
                    : Mth.clamp((CURSOR.getY() + fluid.getHeight(level, CURSOR) - sim.x[i * 3 + 1]) * 3.0 + 0.5, 0.0, 1.0);
        }
        flex(body);
        long started = System.nanoTime();
        sim.step(body);
        stepNanos += System.nanoTime() - started;
        steps++;
        double y = sim.x[Skeleton.TORSO * 3 + 1];
        if (!Double.isFinite(y) || !Double.isFinite(sim.x[Skeleton.TORSO * 3])) {
            throw new IllegalStateException("ragdoll of " + p.getScoreboardName() + " diverged at " + now);
        }
        if (!body.inert) {
            impact(body);
            if (gone(body, sim)) {
                return;
            }
        }
        sim.drift(body.before);
        publish(level, track, body, now);
        if (sim.asleep) {
            body.epoch = body.cache.epoch();
            body.support = support(body);
        }
    }

    private static void publish(ServerLevel level, RagdollStore.Track track, Body body, long now) {
        LivingEntity p = body.entity;
        RagdollPose pose = track.push(now);
        pose.from(body.sim);
        place(body, pose);
        long section = SectionPos.asLong(p.blockPosition());
        if (section != body.section) {
            body.section = section;
            if (p instanceof ServerPlayer sp && !(p instanceof FakePlayer)) {
                unlocked(() -> RegionLease.moveOnMain(level, sp));
            }
        }
        if (!gone(body, body.sim)) {
            send(body, now, pose);
        }
    }

    /** Died, respawned or handed over during {@link #unlocked}: a pose sent now outlives its stop, and the respawned player keeps the id. */
    private static boolean gone(Body body, Ragdoll sim) {
        return BODIES.get(body.entity.getId()) != body || body.sim != sim;
    }

    /** Awake and only knocked down => reflexes; unconscious, dead or carried => limp. */
    private static void flex(Body body) {
        Ragdoll sim = body.sim;
        if (body.inert || body.carrier != null || !body.reasons.contains(Ragdolls.Reason.KNOCKDOWN)
                || body.reasons.contains(Ragdolls.Reason.DOWNED)) {
            if (body.flexed) {
                body.flexed = false;
                sim.relax();
            }
            return;
        }
        body.flexed = true;
        int c = Skeleton.CHEST * 3;
        double x = sim.x[c], y = sim.x[c + 1], z = sim.x[c + 2], ground = y - GROUND_REACH;
        int n = body.collect(x - 0.05, ground, z - 0.05, x + 0.05, y, z + 0.05);
        for (int i = 0; i < n; i++) {
            double top = body.flat[i * 6 + 4];
            if (top <= y) {
                ground = Math.max(ground, top);
            }
        }
        body.reflexes.tick(sim, y - ground);
    }

    private static void impact(Body body) {
        if (body.carrier != null || body.sim.submerged[Skeleton.TORSO] > 0) {
            body.impact.clear();
            return;
        }
        double[] v = new double[3];
        body.sim.drift(v);
        double height = body.impact.take(v);
        if (height > 0) {
            unlocked(() -> body.entity.causeFallDamage((float) height, 1.0F, body.entity.damageSources().fall()));
        }
    }

    private static void unlocked(Runnable work) {
        int holds = LOCK.getHoldCount();
        for (int i = 0; i < holds; i++) {
            LOCK.unlock();
        }
        try {
            work.run();
        } finally {
            for (int i = 0; i < holds; i++) {
                LOCK.lock();
            }
        }
    }

    private static void place(Body body, RagdollPose pose) {
        LivingEntity p = body.entity;
        Vec3 at = p instanceof ServerPlayer sp && body.getUp != null && body.getUp.upright(Ragdolls.STANCE_LEAD + 2)
                ? risenSpot(sp, body, pose) : new Vec3(pose.x, pose.y - pose.footDrop, pose.z);
        unlocked(() -> p.setPos(at));
        p.setDeltaMovement(Vec3.ZERO);
        p.fallDistance = 0;
    }

    /** Hash of the block boxes around the body; a level-wide edit counter alone would wake every sleeper on any edit. */
    private static long support(Body body) {
        double x = body.sim.x[Skeleton.TORSO * 3], y = body.sim.x[Skeleton.TORSO * 3 + 1], z = body.sim.x[Skeleton.TORSO * 3 + 2];
        int n = body.collect(x - 2, y - 2, z - 2, x + 2, y + 2, z + 2);
        long h = n;
        for (int i = 0; i < n * 6; i++) {
            h = h * 31 + Double.doubleToLongBits(body.flat[i]);
        }
        return h;
    }

    /**
     * Stands up where the body lies: first free spot around the torso; vanilla pushes out anything left. At release, not
     * next tick: a posture lock released with the entity at the body's low point reads no room and forces prone.
     */
    private static void stand(RagdollStore store, Body body) {
        ServerPlayer p = (ServerPlayer) body.entity;
        letGo(body);
        RagdollPose pose = store.track(p.getId()).newest();
        Vec3 spot = body.getUp == null ? standSpot(p, pose) : risenSpot(p, body, pose);
        body.getUp = null;
        p.setDeltaMovement(Vec3.ZERO);
        p.fallDistance = 0;
        p.yBodyRot = p.getYRot();
        p.yBodyRotO = p.getYRot();
        unlocked(() -> {
            if (p instanceof FakePlayer || p.connection == null) {
                p.setPos(spot);
            } else {
                // View relative: the owner has looked on for a round trip since.
                p.connection.teleport(spot.x, spot.y, spot.z, p.getYRot(), p.getXRot(), RelativeMovement.ROTATION);
            }
        });
        store.track(p.getId()).release(BLEND_TICKS);
        broadcastStop(p, BLEND_TICKS);
    }

    private static Vec3 risenSpot(ServerPlayer p, Body body, RagdollPose pose) {
        double[] at = body.getUp.spot(body.sim);
        Vec3 spot = new Vec3(at[0], pose.y - pose.footDrop + 0.01, at[1]);
        return free(p, p.getDimensions(body.getUp.upright(Integer.MAX_VALUE) ? Pose.STANDING : p.getPose()).makeBoundingBox(spot)) ? spot : standSpot(p, pose);
    }

    private static boolean free(ServerPlayer p, AABB box) {
        boolean[] free = new boolean[1];
        unlocked(() -> free[0] = p.level().noCollision(p, box));
        return free[0];
    }

    private static Vec3 standSpot(ServerPlayer p, RagdollPose pose) {
        double feet = pose.y - pose.footDrop;
        double[][] rings = {{0, 0}, {0.5, 0}, {-0.5, 0}, {0, 0.5}, {0, -0.5}, {0.7, 0.7}, {-0.7, 0.7}, {0.7, -0.7}, {-0.7, -0.7}};
        for (Pose as : new Pose[]{Pose.STANDING, Pose.SWIMMING}) {
            AABB box = p.getDimensions(as).makeBoundingBox(0, 0, 0);
            for (double[] ring : rings) {
                for (double up = 0.01; up <= 1.26; up += 0.25) {
                    Vec3 at = new Vec3(pose.x + ring[0], feet + up, pose.z + ring[1]);
                    if (free(p, box.move(at))) {
                        return at;
                    }
                }
            }
        }
        return new Vec3(pose.x, feet, pose.z);
    }

    private static void drop(RagdollStore store, int id, Body body) {
        store.close(id);
        if (body.sim != null) {
            broadcastStop(body.entity, 0);
        }
    }

    private static void send(Body body, long stamp, RagdollPose pose) {
        RagdollPackets.Pose packet = RagdollPackets.Pose.of(body.entity.getId(), stamp, body.sim.asleep, pose);
        PacketDistributor.sendToPlayersTrackingEntity(body.entity, packet);
        if (body.entity instanceof ServerPlayer sp && !(sp instanceof FakePlayer)) {
            PacketDistributor.sendToPlayer(sp, packet);
        }
    }

    private static void broadcastStop(LivingEntity e, int blend) {
        RagdollPackets.Stop packet = new RagdollPackets.Stop(e.getId(), blend);
        PacketDistributor.sendToPlayersTrackingEntity(e, packet);
        if (e instanceof ServerPlayer sp && !(sp instanceof FakePlayer)) {
            PacketDistributor.sendToPlayer(sp, packet);
        }
    }

    static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof LivingEntity target && event.getEntity() instanceof ServerPlayer viewer) {
            RagdollStore.Track track = RagdollStore.of(false).track(target.getId());
            Body body = BODIES.get(target.getId());
            if (track != null && body != null && body.sim != null && !track.empty()) {
                PacketDistributor.sendToPlayer(viewer, RagdollPackets.Pose.of(target.getId(),
                        target.level().getGameTime(), body.sim.asleep, track.newest()));
            }
        }
    }

    /** Observes even when another handler later cancels: medical turns most damage into its own model. */
    static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && !(event.getSource() instanceof RoundDamageSource)) {
            react(p, event.getSource(), event.getAmount());
        }
    }

    /** Blast throw or round shove for a hit of {@code damage}. */
    public static void react(LivingEntity p, DamageSource source, float damage) {
        LOCK.lock();
        try {
            if (source.is(DamageTypeTags.IS_EXPLOSION)) {
                Vec3 from = source.getSourcePosition();
                if (from != null) {
                    Vec3 away = p.position().add(0, 0.5, 0).subtract(from);
                    double speed = Math.min(damage * BLAST_SPEED_PER_DAMAGE, BLAST_SPEED_MAX);
                    if (away.lengthSqr() > 1.0e-6) {
                        blast(p, away.normalize().add(0, 0.35, 0).normalize().scale(speed));
                    }
                }
                return;
            }
            if (source instanceof AhfHitSource hit) {
                Vec3 along = hit.hitTo().subtract(hit.hitFrom());
                if (along.lengthSqr() > 1.0e-6) {
                    impulse(p, nearestOnSegment(p, hit.hitFrom(), hit.hitTo()),
                            along.normalize().scale(Math.min(damage * HIT_IMPULSE_PER_DAMAGE, HIT_IMPULSE_MAX)));
                }
            }
        } finally {
            LOCK.unlock();
        }
    }

    /** Segment point nearest the torso; the sim then picks the nearest body. */
    private static Vec3 nearestOnSegment(LivingEntity p, Vec3 from, Vec3 to) {
        Body body = BODIES.get(p.getId());
        Vec3 target = body != null && body.sim != null
                ? new Vec3(body.sim.x[Skeleton.TORSO * 3], body.sim.x[Skeleton.TORSO * 3 + 1], body.sim.x[Skeleton.TORSO * 3 + 2])
                : p.position().add(0, 0.9, 0);
        Vec3 d = to.subtract(from);
        double t = Mth.clamp(target.subtract(from).dot(d) / d.lengthSqr(), 0.0, 1.0);
        return from.add(d.scale(t));
    }

    /**
     * The body rests with its low point up to ~0.09 inside the floor (sim contact slop), and mods that spawn something
     * at the death position (Corpse) then see it inside a block and let it fall through a thin floor. Lift it onto the
     * surface before they read the position.
     */
    static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !owned(p)) {
            return;
        }
        AABB probe = new AABB(p.getX() - 0.3, p.getY(), p.getZ() - 0.3, p.getX() + 0.3, p.getY() + 0.01, p.getZ() + 0.3);
        double lift = 0;
        for (VoxelShape shape : p.level().getBlockCollisions(p, probe)) {
            lift = Math.max(lift, shape.max(Direction.Axis.Y) - p.getY());
        }
        if (lift > 0 && lift <= 0.5) {
            p.setPos(p.getX(), p.getY() + lift, p.getZ());
        }
    }

    static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        LOCK.lock();
        try {
            BODIES.remove(event.getEntity().getId());
            RagdollStore.of(false).close(event.getEntity().getId());
        } finally {
            LOCK.unlock();
        }
    }

    /** Pose for the movement mixin: client packets ignored while present. */
    public static boolean owned(Player p) {
        return !BODIES.isEmpty() && BODIES.containsKey(p.getId()) && BODIES.get(p.getId()).sim != null;
    }

    static void stopped() {
        LOCK.lock();
        try {
            BODIES.clear();
            PENDING.clear();
            RagdollStore.of(false).clear();
        } finally {
            LOCK.unlock();
        }
    }

    /** Solver on/off comparison and tests. Null when not simulating. */
    public static Ragdoll simOf(Player p) {
        Body body = BODIES.get(p.getId());
        return body == null ? null : body.sim;
    }
}
