package com.wf.wflib.round.api.client;

import com.wf.wflib.core.api.Turn;
import com.wf.wflib.core.api.OrderedRegistry;
import com.wf.wflib.fx.api.FlywheelEffectManager;
import com.wf.wflib.round.api.KineticPreset;
import com.wf.wflib.round.api.KineticPresets;
import com.wf.wflib.round.api.RoundEnd;
import com.wf.wflib.round.RoundPacket;
import com.wf.wflib.round.api.RoundEnded;
import com.wf.wflib.round.api.RoundPierce;
import com.wf.wflib.round.api.RoundRicochet;
import com.wf.wflib.round.api.RoundSpawn;
import com.wf.wflib.round.api.RoundSurface;
import com.wf.wflib.round.api.Rounds;
import com.wf.wflib.round.api.BlockPen;
import com.wf.wflib.round.pen.PenTable;
import com.wf.wflib.round.api.Ricochet;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import com.wf.wflib.round.client.RoundsEffect;
import com.wf.wflib.core.api.WFLib;

/** Client copies of the server's rounds: same recurrence, no collision; removed by the server's end batch. */
@EventBusSubscriber(modid = WFLib.MODID, value = Dist.CLIENT)
public final class ClientRounds {

    private static final Long2ObjectMap<Round> LIVE = new Long2ObjectOpenHashMap<>();
    /** Shooter-side predictions awaiting their server round, alive or already ended on a block. */
    private static final List<Round> PREDICTED = new ArrayList<>();
    /** Server keys whose adopted prediction already ended locally: their later spawn/end syncs are ignored. */
    private static final LongOpenHashSet ENDED_LOCALLY = new LongOpenHashSet();
    private static long nextLocalKey = -1;
    /** Observers see every round, own shots included (filter on {@link Round#shooterId}). Client thread. */
    public static final OrderedRegistry<RoundObserver> OBSERVERS = OrderedRegistry.create("round", "round observers");
    private static ClientLevel effectLevel;

    private ClientRounds() {
    }

    public static final class Round {
        long key;
        final KineticPreset preset;
        final int shooter;
        final int seq;
        double x, y, z, px, py, pz, vx, vy, vz;
        /** First known position (spawn / prediction): a tracer never streaks behind it. */
        double ox, oy, oz;
        int life;
        boolean resting;
        /** Stepped by a client tick at least once. */
        boolean ticked;
        /** Ended before its first client tick: that tick flies straight here, then ends. */
        RoundEnded pendingEnd;
        /** Shooter-side prediction (or one adopted by its server round): client block clip, own end. */
        boolean local;
        /** Unadopted prediction: ticks left to meet its server round. */
        int adoptTicks = -1;
        boolean ended;
        /** Ticks stepped. */
        int age;
        /** > 0 => tumbling. */
        int ricochets;
        /** Launch velocity (a prediction's direction vs its server round's). */
        double ivx, ivy, ivz;
        /** Position correction per tick for {@link #corrTicks} more ticks (prediction re-aimed onto its server round). */
        double cx, cy, cz;
        int corrTicks;
        private Vec3 visualOffset = Vec3.ZERO;

        Round(long key, KineticPreset preset, int shooter, int seq, Vec3 pos, Vec3 vel, int life) {
            this.key = key;
            this.preset = preset;
            this.shooter = shooter;
            this.seq = seq;
            this.x = this.px = this.ox = pos.x;
            this.y = this.py = this.oy = pos.y;
            this.z = this.pz = this.oz = pos.z;
            this.vx = this.ivx = vel.x;
            this.vy = this.ivy = vel.y;
            this.vz = this.ivz = vel.z;
            this.life = life;
        }

        Round(long key, KineticPreset preset, RoundSpawn s) {
            this.shooter = s.shooter();
            this.seq = s.seq();
            this.key = key;
            this.preset = preset;
            this.ox = s.x();
            this.oy = s.y();
            this.oz = s.z();
            this.ivx = s.vx();
            this.ivy = s.vy();
            this.ivz = s.vz();
            this.sync(s);
        }

        /** Server state replaces the prediction (spawn, landing, burrowing); snaps, no interpolation. */
        void sync(RoundSpawn s) {
            this.x = this.px = s.x();
            this.y = this.py = s.y();
            this.z = this.pz = s.z();
            this.vx = s.vx();
            this.vy = s.vy();
            this.vz = s.vz();
            this.life = s.life();
            this.resting = s.resting();
            this.ricochets = s.ricochets();
        }

        public long key() {
            return this.key;
        }

        public KineticPreset preset() {
            return this.preset;
        }

        /** Shooter entity id; -1 none. */
        public int shooterId() {
            return this.shooter;
        }

        /** Shot sequence; {@code Rounds.NO_SEQ} none. */
        public int seq() {
            return this.seq;
        }

        public Vec3 position() {
            return new Vec3(this.x, this.y, this.z);
        }

        /** Position before the last step. */
        public Vec3 previous() {
            return new Vec3(this.px, this.py, this.pz);
        }

        /** First known position. */
        public Vec3 origin() {
            return new Vec3(this.ox, this.oy, this.oz);
        }

        public Vec3 velocity() {
            return new Vec3(this.vx, this.vy, this.vz);
        }

        public boolean resting() {
            return this.resting;
        }

        public boolean ended() {
            return this.ended;
        }

        /** Client ticks flown. */
        public int age() {
            return this.age;
        }

        /** > 0 => tumbling. */
        public int ricochets() {
            return this.ricochets;
        }

        public double x() {
            return this.x;
        }

        public double y() {
            return this.y;
        }

        public double z() {
            return this.z;
        }

        public double vx() {
            return this.vx;
        }

        public double vy() {
            return this.vy;
        }

        public double vz() {
            return this.vz;
        }

        public double ox() {
            return this.ox;
        }

        public double oy() {
            return this.oy;
        }

        public double oz() {
            return this.oz;
        }

        public int life() {
            return this.life;
        }

        public boolean local() {
            return this.local;
        }

        public double ix(float pt) {
            return this.px + (this.x - this.px) * pt;
        }

        public double iy(float pt) {
            return this.py + (this.y - this.py) * pt;
        }

        public double iz(float pt) {
            return this.pz + (this.z - this.pz) * pt;
        }

        /** Render-only correction from the drawn muzzle; never changes flight or collision. */
        public Vec3 renderPosition(float pt) {
            float blend = Math.max(0, Math.min(1, 1 - (this.age - 1 + pt)));
            return new Vec3(ix(pt), iy(pt), iz(pt)).add(this.visualOffset.scale(blend));
        }

        void crossed(Turn t) {
            Vec3 at = t.point(position());
            Vec3 before = t.point(previous());
            Vec3 first = t.point(origin());
            Vec3 v = t.direction(velocity());
            Vec3 launch = t.direction(new Vec3(this.ivx, this.ivy, this.ivz));
            Vec3 c = t.direction(new Vec3(this.cx, this.cy, this.cz));
            this.x = at.x;
            this.z = at.z;
            this.px = before.x;
            this.pz = before.z;
            this.ox = first.x;
            this.oz = first.z;
            this.vx = v.x;
            this.vz = v.z;
            this.ivx = launch.x;
            this.ivz = launch.z;
            this.cx = c.x;
            this.cz = c.z;
            this.visualOffset = t.direction(this.visualOffset);
            if (this.pendingEnd != null) {
                this.pendingEnd = new RoundEnded(this.key, t.x(this.pendingEnd.x(), this.pendingEnd.z()),
                        this.pendingEnd.y(), t.z(this.pendingEnd.x(), this.pendingEnd.z()), this.pendingEnd.reason());
            }
        }

        void visualFrom(@Nullable Vec3 drawnFrom) {
            if (drawnFrom != null && drawnFrom.distanceToSqr(position()) <= 1) {
                this.visualOffset = drawnFrom.subtract(position());
            }
        }
    }

    /**
     * Shooter-side prediction of a shot the server has yet to launch: flies the same recurrence at once against
     * loaded blocks (ends there, or pierces them as the server would). The first server spawn with this {@code shooterId} + {@code seq} adopts it (keeps
     * this flight, takes the server key and end); none within {@code adoptTicks} => removed. Client thread.
     */
    public static void predict(ResourceLocation preset, int shooterId, int seq, Vec3 pos, Vec3 velocity,
                               int adoptTicks) {
        predict(preset, shooterId, seq, pos, velocity, adoptTicks, null);
    }

    public static void predict(ResourceLocation preset, int shooterId, int seq, Vec3 pos, Vec3 velocity,
                               int adoptTicks, @Nullable Vec3 drawnFrom) {
        KineticPreset p = KineticPresets.get(preset);
        if (p == null) {
            throw new IllegalArgumentException("unknown preset " + preset);
        }
        Round r = new Round(nextLocalKey--, p, shooterId, seq, pos, velocity, p.lifeTicks());
        r.visualFrom(drawnFrom);
        r.local = true;
        r.adoptTicks = adoptTicks;
        LIVE.put(r.key, r);
        PREDICTED.add(r);
    }

    /**
     * Server spawn of a predicted shot: rekeys the prediction; true => spawn consumed. Launched along another line
     * (server-side spread): re-aimed onto the server round's flight at its own age (velocity at once, position over
     * {@link #CORRECT_TICKS}); already ended locally => the server round flies on its own.
     */
    private static boolean adopt(RoundSpawn s) {
        for (int i = 0; i < PREDICTED.size(); i++) {
            Round r = PREDICTED.get(i);
            if (r.shooter != s.shooter() || r.seq != s.seq()) {
                continue;
            }
            PREDICTED.remove(i);
            boolean same = sameLaunch(r, s);
            if (r.ended) {
                if (same) {
                    ENDED_LOCALLY.add(s.key());
                }
                return same;
            }
            LIVE.remove(r.key);
            RoundRenderer renderer = RoundRenderers.get(r.preset.id());
            if (renderer != null) {
                renderer.ended(r.key);
            }
            r.key = s.key();
            r.adoptTicks = -1;
            if (!same) {
                Vec3 before = r.position();
                reaim(r, s);
                resynced(r, before);
            }
            LIVE.put(r.key, r);
            return true;
        }
        return false;
    }

    static final int CORRECT_TICKS = 2;
    /** Launch directions closer than this (radians) are one line. */
    static final double SAME_LINE = 1.0E-3;

    private static boolean sameLaunch(Round r, RoundSpawn s) {
        double a = Math.sqrt(r.ivx * r.ivx + r.ivy * r.ivy + r.ivz * r.ivz);
        double b = Math.sqrt(s.vx() * s.vx() + s.vy() * s.vy() + s.vz() * s.vz());
        if (a < 1.0E-9 || b < 1.0E-9) {
            return a < 1.0E-9 && b < 1.0E-9;
        }
        double cos = (r.ivx * s.vx() + r.ivy * s.vy() + r.ivz * s.vz()) / (a * b);
        return cos > Math.cos(SAME_LINE);
    }

    /** Server flight {@code r.age} steps from its spawn (no collision, dry), then eased onto. */
    private static void reaim(Round r, RoundSpawn s) {
        double x = s.x(), y = s.y(), z = s.z(), vx = s.vx(), vy = s.vy(), vz = s.vz();
        for (int k = 0; k < r.age; k++) {
            x += vx;
            y += vy;
            z += vz;
            double decay = Ricochet.decay(r.preset, Math.sqrt(vx * vx + vy * vy + vz * vz), s.ricochets() > 0);
            vx *= decay;
            vy = vy * decay - r.preset.gravity();
            vz *= decay;
        }
        r.vx = vx;
        r.vy = vy;
        r.vz = vz;
        r.cx = (x - r.x) / CORRECT_TICKS;
        r.cy = (y - r.y) / CORRECT_TICKS;
        r.cz = (z - r.z) / CORRECT_TICKS;
        r.corrTicks = CORRECT_TICKS;
    }

    /** Live rounds of one shot (pellets share a seq): predicted-tracer adoption. */
    public static List<Round> byShot(int shooterId, int seq) {
        List<Round> out = new ArrayList<>(1);
        for (Round r : LIVE.values()) {
            if (r.shooter == shooterId && r.seq == seq) {
                out.add(r);
            }
        }
        return out;
    }

    public static void accept(List<RoundSpawn> spawns, List<RoundEnded> ends, List<RoundPierce> pierces,
                              List<RoundRicochet> ricochets) {
        apply(new RoundPacket(spawns, ends, pierces, ricochets));
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null && level != effectLevel && FlywheelEffectManager.isAvailable(level)) {
            effectLevel = level;
            FlywheelEffectManager.spawn(new RoundsEffect(level));
        }
    }

    static void apply(RoundPacket pkt) {
        LongOpenHashSet glanced = null;
        for (RoundRicochet rc : pkt.ricochets()) {
            if (rc.surface() == RoundSurface.ENTITY) {
                if (glanced == null) {
                    glanced = new LongOpenHashSet();
                }
                glanced.add(rc.key());
            }
        }
        for (RoundSpawn s : pkt.spawns()) {
            if (ENDED_LOCALLY.contains(s.key())) {
                continue;
            }
            Round known = LIVE.get(s.key());
            if (known != null) {
                // Local rounds fly blocks themselves; entities (armour glances) are the server's alone.
                if (!known.local || glanced != null && glanced.contains(s.key())) {
                    Vec3 before = known.position();
                    known.sync(s);
                    resynced(known, before);
                }
                continue;
            }
            if (s.seq() != Rounds.NO_SEQ && !PREDICTED.isEmpty() && adopt(s)) {
                continue;
            }
            KineticPreset preset = KineticPresets.get(s.preset());
            if (preset != null) {
                LIVE.put(s.key(), new Round(s.key(), preset, s));
            }
        }
        for (RoundPierce p : pkt.pierces()) {
            if (p.exited() && ENDED_LOCALLY.contains(p.key())) {
                revive(pkt, p.key());
            }
            Round known = LIVE.get(p.key());
            if (!ENDED_LOCALLY.contains(p.key()) && (known == null || !known.local)) {
                for (RoundObserver o : OBSERVERS.values()) {
                    o.pierced(p);
                }
            }
        }
        for (RoundRicochet rc : pkt.ricochets()) {
            if (ENDED_LOCALLY.contains(rc.key())) {
                revive(pkt, rc.key());
            }
            Round known = LIVE.get(rc.key());
            if (!ENDED_LOCALLY.contains(rc.key())
                    && (known == null || !known.local || rc.surface() == RoundSurface.ENTITY)) {
                for (RoundObserver o : OBSERVERS.values()) {
                    o.ricocheted(rc);
                }
            }
        }
        for (RoundEnded e : pkt.ends()) {
            if (ENDED_LOCALLY.remove(e.key())) {
                continue;
            }
            Round r = LIVE.get(e.key());
            if (r == null) {
                continue;
            }
            if (!r.ticked) {
                r.pendingEnd = e;
            } else {
                LIVE.remove(e.key());
                ended(r, e.position(), e.reason());
            }
        }
    }

    /** Prediction stopped where its server round went on (pierced, skipped): latest spawn => plain round. */
    private static void revive(RoundPacket pkt, long key) {
        for (int k = pkt.spawns().size() - 1; k >= 0; k--) {
            RoundSpawn s = pkt.spawns().get(k);
            KineticPreset preset = KineticPresets.get(s.preset());
            if (s.key() == key && preset != null) {
                ENDED_LOCALLY.remove(key);
                LIVE.put(key, new Round(key, preset, s));
                return;
            }
        }
    }

    private static void resynced(Round r, Vec3 before) {
        for (RoundObserver o : OBSERVERS.values()) {
            o.resynced(r, before);
        }
    }

    /** The local player went over an edge of the ground. Client thread. */
    public static void crossed(Turn turn) {
        for (Round r : LIVE.values()) {
            Vec3 before = r.position();
            r.crossed(turn);
            resynced(r, before);
        }
    }

    @Nullable
    public static Round get(long key) {
        return LIVE.get(key);
    }

    public static Collection<Round> live() {
        return LIVE.values();
    }

    public static boolean alive(ClientLevel level) {
        return level == effectLevel;
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            clear();
            return;
        }
        if (mc.isPaused() || !mc.level.tickRateManager().runsNormally()) {
            return;
        }
        tick(mc.level);
    }

    static void tick(ClientLevel level) {
        PREDICTED.removeIf(r -> {
            if (--r.adoptTicks > 0) {
                return false;
            }
            if (!r.ended && LIVE.remove(r.key) != null) {
                ended(r, r.position(), RoundEnd.CLEARED);
            }
            return true;
        });
        LIVE.values().removeIf(r -> {
            RoundEnded end = r.pendingEnd;
            if (end != null) {
                r.px = r.x;
                r.py = r.y;
                r.pz = r.z;
                r.x = end.x();
                r.y = end.y();
                r.z = end.z();
                ticked(r);
                ended(r, end.position(), end.reason());
                return true;
            }
            Vec3 stop = step(level, r);
            if (stop == EXPIRED) {
                r.ended = true;
                ended(r, r.position(), RoundEnd.EXPIRED);
                return true;
            }
            if (stop != null) {
                r.x = stop.x;
                r.y = stop.y;
                r.z = stop.z;
                r.ended = true;
                if (r.adoptTicks < 0) {
                    ENDED_LOCALLY.add(r.key);
                }
                ticked(r);
                ended(r, r.position(), RoundEnd.BLOCK);
                return true;
            }
            ticked(r);
            return false;
        });
    }

    private static void ticked(Round r) {
        r.ticked = true;
        RoundRenderer renderer = RoundRenderers.get(r.preset.id());
        if (renderer != null) {
            renderer.tick(r.key, new Vec3(r.x, r.y, r.z), new Vec3(r.vx, r.vy, r.vz), r.resting);
        }
        for (RoundObserver o : OBSERVERS.values()) {
            o.tick(r);
        }
    }

    private static void ended(Round r, Vec3 at, RoundEnd reason) {
        RoundRenderer renderer = RoundRenderers.get(r.preset.id());
        if (renderer != null) {
            renderer.ended(r.key);
        }
        for (RoundObserver o : OBSERVERS.values()) {
            o.ended(r, at, reason);
        }
    }

    private static void clear() {
        for (Round r : LIVE.values()) {
            ended(r, r.position(), RoundEnd.CLEARED);
        }
        LIVE.clear();
        PREDICTED.clear();
        ENDED_LOCALLY.clear();
    }

    /** {@link #step} result: life spent. */
    private static final Vec3 EXPIRED = new Vec3(Double.NaN, Double.NaN, Double.NaN);

    /** One tick of the server recurrence. @return null flying, {@link #EXPIRED}, else a local round's block stop */
    @Nullable
    private static Vec3 step(ClientLevel level, Round r) {
        if (--r.life <= 0) {
            return EXPIRED;
        }
        r.px = r.x;
        r.py = r.y;
        r.pz = r.z;
        r.age++;
        if (r.corrTicks > 0) {
            r.corrTicks--;
            r.x += r.cx;
            r.y += r.cy;
            r.z += r.cz;
        }
        if (r.resting) {
            return null;
        }
        boolean wet = !level.getFluidState(BlockPos.containing(r.x, r.y, r.z)).isEmpty();
        if (r.local) {
            Vec3 stop = fly(level, r, wet);
            if (stop != null) {
                return stop;
            }
        } else {
            r.x += r.vx;
            r.y += r.vy;
            r.z += r.vz;
        }
        double decay = Ricochet.decay(r.preset, Math.sqrt(r.vx * r.vx + r.vy * r.vy + r.vz * r.vz),
                r.ricochets > 0);
        float gravity = r.preset.gravity();
        if (wet) {
            decay = (double) (1.0f - Math.max(r.preset.waterDrag(), 0.0f));
            gravity *= r.preset.waterGravityFactor();
        }
        r.vx *= decay;
        r.vy = r.vy * decay - gravity;
        r.vz *= decay;
        return null;
    }

    /**
     * Local round's segment against loaded blocks, pierced and skipped ({@link Ricochet}: water, blocks) as the server
     * does ({@code Rounds}: same {@link BlockPen#pass}, shot seed). @return block stop point; null => moved (velocity
     * replaced on a pierce / ricochet)
     */
    @Nullable
    private static Vec3 fly(ClientLevel level, Round r, boolean wet) {
        Vec3 from = new Vec3(r.x, r.y, r.z);
        Vec3 v = new Vec3(r.vx, r.vy, r.vz);
        Vec3 to = from.add(v);
        long shot = BlockPen.shot(r.shooter, r.seq);
        boolean skips = r.preset.blockPen() > 0.0f && r.preset.penetration() == 0;
        int pierced = 0;
        boolean moved = false;
        while (true) {
            BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (skips && !wet && v.y < 0.0 && r.ricochets < Ricochet.MAX) {
                BlockHitResult water = Ricochet.water(level, from,
                        hit.getType() == HitResult.Type.BLOCK ? hit.getLocation() : to);
                Vec3 out = water == null ? null : Ricochet.bounce(v, Ricochet.UP, Ricochet.WATER, true,
                        BlockPen.seed(shot, water.getBlockPos()));
                if (out != null) {
                    bounced(r, water.getLocation(), Ricochet.UP, RoundSurface.WATER, water.getBlockPos());
                    double left = Math.max(0.0, from.distanceTo(to) - from.distanceTo(water.getLocation()))
                            / v.length();
                    v = out;
                    from = water.getLocation().add(Ricochet.UP.scale(Ricochet.OFF));
                    to = from.add(v.scale(left));
                    moved = true;
                    continue;
                }
            }
            if (hit.getType() != HitResult.Type.BLOCK) {
                break;
            }
            if (r.preset.blockPen() <= 0.0f || pierced >= BlockPen.MAX_PER_STEP) {
                return hit.getLocation();
            }
            BlockPos pos = hit.getBlockPos();
            BlockState state = level.getBlockState(pos);
            VoxelShape shape = state.getCollisionShape(level, pos);
            double capacity = BlockPen.capacity(r.preset.blockPen() * (r.ricochets > 0 ? Ricochet.TUMBLE_PEN : 1.0f),
                    r.preset.muzzleSpeed(), v.length());
            if (skips && r.ricochets < Ricochet.MAX
                    && (pierced == 0 || from.distanceTo(hit.getLocation()) > Ricochet.OFF)
                    && Ricochet.holds(capacity, PenTable.resistance(state), shape, hit.getDirection(), v)) {
                Vec3 n = Vec3.atLowerCornerOf(hit.getDirection().getNormal());
                Vec3 out = Ricochet.bounce(v, n, PenTable.ricochet(state), false, BlockPen.seed(shot, pos));
                if (out != null) {
                    bounced(r, hit.getLocation(), n, RoundSurface.BLOCK, pos);
                    double left = Math.max(0.0, from.distanceTo(to) - from.distanceTo(hit.getLocation())) / v.length();
                    v = out;
                    from = hit.getLocation().add(n.scale(Ricochet.OFF));
                    to = from.add(v.scale(left));
                    moved = true;
                    continue;
                }
            }
            BlockPen.Pass pass = BlockPen.pass(shape, pos, hit.getLocation(), v, PenTable.resistance(state), capacity,
                    BlockPen.seed(shot, pos));
            RoundPierce event = new RoundPierce(r.key, pos.asLong(), hit.getLocation().x,
                    hit.getLocation().y, hit.getLocation().z, hit.getDirection(), pass.point().x, pass.point().y,
                    pass.point().z, pass.exited());
            for (RoundObserver o : OBSERVERS.values()) {
                o.pierced(event);
            }
            if (!pass.exited()) {
                return pass.point();
            }
            double left = Math.max(0.0, from.distanceTo(to) - from.distanceTo(pass.point())) / v.length();
            v = pass.velocity();
            from = BlockPen.resume(pass.point(), v);
            to = from.add(v.scale(left));
            pierced++;
            moved = true;
        }
        if (moved) {
            r.x = to.x;
            r.y = to.y;
            r.z = to.z;
            r.vx = v.x;
            r.vy = v.y;
            r.vz = v.z;
        } else {
            r.x += r.vx;
            r.y += r.vy;
            r.z += r.vz;
        }
        return null;
    }

    private static void bounced(Round r, Vec3 at, Vec3 n, RoundSurface surface, BlockPos pos) {
        r.ricochets++;
        RoundRicochet event = new RoundRicochet(r.key, at.x, at.y, at.z, (float) n.x, (float) n.y,
                (float) n.z, surface, pos.asLong());
        for (RoundObserver o : OBSERVERS.values()) {
            o.ricocheted(event);
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
        effectLevel = null;
    }
}
