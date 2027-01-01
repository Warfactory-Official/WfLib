package com.wf.wflib.round.api;

import com.wf.wflib.platform.world.Levels;
import com.wf.wflib.core.api.Turn;
import com.wf.wflib.core.api.Ground;
import com.wf.wflib.damage.api.BodyImpulses;
import net.minecraft.core.SectionPos;
import com.mojang.logging.LogUtils;
import com.wf.ahf.config.AhfConfig;
import com.wf.ahf.hit.HitRegistration;
import com.wf.wflib.core.api.ViewRange;
import com.wf.ahf.hit.HitboxApi;
import com.wf.ahf.hit.RayHit;
import com.wf.ahf.lagcomp.EntityHistory;
import com.wf.ahf.lagcomp.Snapshot;
import com.wf.ahf.part.HitboxPart;
import com.wf.ahf.rig.HumanoidRig;
import com.wf.ahf.rig.RigCache;
import com.wf.wflib.round.RoundConfig;
import com.wf.wflib.geom.api.PreciseHitbox;
import com.wf.wflib.damage.api.event.ProjectileStrikeEvent;
import com.wf.wflib.damage.api.Threat;
import com.wf.wflib.damage.api.ThreatKind;
import com.wf.wflib.armor.ArmorSystem;
import com.wf.wflib.armor.api.ArmorResolution;
import com.wf.wflib.armor.api.shield.Shields;
import com.wf.wflib.damage.api.DamageClass;
import com.wf.wflib.damage.api.WFDamage;
import com.wf.wflib.round.pen.BlockDamage;
import com.wf.wflib.round.pen.PenTable;
import com.wf.wflib.round.terrain.AsyncTerrainSource;
import com.wf.wflib.round.terrain.SectionSolidity;
import com.wf.wflib.core.api.ChunkTicketOps;
import com.wf.wflib.sim.api.SimKind;
import com.wf.wflib.sim.api.SimTier;
import com.wf.wflib.sim.api.SimWorld;
import com.wf.wflib.sim.api.WorldInbox;
import com.wf.wflib.warhead.api.Warheads;
import com.wf.wflib.explosion.api.BlastPayload;
import com.wf.wflib.explosion.api.BlastTarget;
import com.wf.wflib.explosion.api.ExplosionCreator;
import com.wf.wflib.explosion.api.FxMute;
import com.wf.wflib.core.api.HitRouter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;
import com.wf.wflib.round.DeferredImpacts;
import com.wf.wflib.round.VirtualGroundEvents;
import com.wf.wflib.round.api.event.RoundImpactEvent;
import com.wf.wflib.round.api.event.RoundNearMissEvent;
import com.wf.wflib.round.api.event.RoundPierceEvent;
import com.wf.wflib.core.api.WFLib;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.Arrays;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.EntityHitResult;
import com.wf.wflib.platform.ids.Ids;

/**
 * Unguided rounds without entities (bullets, shells, bombs): one {@link RoundBatch} per level, stepped on the tick
 * thread after the level tick. Flight contract = {@code KineticPreset}: {@code pos += v; v = v * decay - g}, decay
 * in float. Transient: rounds in flight are not saved; {@link DeferredImpacts} are.
 */
public final class Rounds implements SimKind<RoundBatch> {

    public static final Rounds KIND = new Rounds();

    /** {@code RoundConfig.ammoAccuracy}. */
    public static boolean ammoAccuracy() {
        return RoundConfig.snapshot().ammoAccuracy();
    }

    /** Fraction of kinetic energy landing as damage when the preset names no flat figure. */
    private static final float ENERGY_TO_DAMAGE = 0.1f;
    private static final ResourceLocation SHAPED_CHARGE = Warheads.rl("shaped_charge");
    private static final ResourceLocation INERT = Warheads.rl("inert");
    /** Head = eye height +- this, for {@link KineticPreset#headshot}. */
    private static final double HEAD_HALF_HEIGHT = 0.25;
    /** Pick slack on plain AABB targets, as vanilla's projectile sweep. */
    public static final double PICK_INFLATE = 0.3;
    static final int PRELOAD_WAIT = 100;
    private static final List<ImpactSite> IMPACT_SITES = new CopyOnWriteArrayList<>();
    /** Round key -> ticks spent waiting on a preload. */
    private static final Long2IntOpenHashMap PRELOAD_WAITED =
            new Long2IntOpenHashMap();

    /** Steps per tick for an unwatched round over unloaded ground. */
    private static final int MAX_SUBSTEPS = 16;
    /** Terrain prefetch beyond the segment, ticks of straight travel. */
    private static final int LOOKAHEAD = 8;
    private static final Logger LOGGER = LogUtils.getLogger();
    /** {@link #launch} {@code shooterSeq}: none. */
    public static final int NO_SEQ = -1;
    private static final Comparator<EntityHit> NEAREST = Comparator.comparingDouble(h -> h.distanceSq);
    /**
     * Entity sweep reach beyond the segment: query inflate 1 + entity section lookup's 2 (vanilla
     * {@code EntitySectionStorage.getEntities}).
     */
    private static final double ENTITY_REACH = 3.0;
    /** {@link #walk} scratch; server thread. */
    private static final LongArrayList WALK = new LongArrayList();
    /** Rewound broadphase scratch; server thread, not re-entered. */
    private static final List<LivingEntity> CANDIDATES = new ArrayList<>();

    /** World thread: plain counter. Region workers: atomic, from {@code 1L << 62} => ranges disjoint. */
    private static long nextWorldKey = 1L;
    private static final AtomicLong NEXT_WORKER_KEY = new AtomicLong(1L << 62);

    private static long nextKey() {
        return WorldInbox.offWorld() ? NEXT_WORKER_KEY.getAndIncrement() : nextWorldKey++;
    }

    private record Launch(long key, KineticPreset preset, Vec3 at, Vec3 velocity, @Nullable Entity shooter,
                          @Nullable UUID faction, float damageScale, int rewindTicks, int shooterSeq, float lead) {
    }

    /** Launches from region workers; drained at the top of {@link #resolve}. */
    private static final Map<ResourceKey<Level>, WorldInbox<Launch>> LAUNCHES = new ConcurrentHashMap<>();

    /** Destroy ({@code at == null}) or deflect from region workers; drained at the top of {@link #resolve}. */
    private record Edit(long key, @Nullable Vec3 at, @Nullable Vec3 velocity) {
    }

    private static final Map<ResourceKey<Level>, WorldInbox<Edit>> EDITS = new ConcurrentHashMap<>();
    /** Armour answers of parked strikes, posted from the target owner's thread; drained after {@link #EDITS}. */
    private static final Map<ResourceKey<Level>, WorldInbox<Runnable>> ANSWERS = new ConcurrentHashMap<>();
    private static final Map<ResourceKey<Level>, RoundSnapshot> SNAPSHOTS = new ConcurrentHashMap<>();

    private Rounds() {
    }

    private static WorldInbox<Edit> edits(ServerLevel level) {
        return EDITS.computeIfAbsent(level.dimension(), k -> new WorldInbox<>());
    }

    private static WorldInbox<Runnable> answers(ServerLevel level) {
        return ANSWERS.computeIfAbsent(level.dimension(), k -> new WorldInbox<>());
    }

    private static RoundSnapshot snapshot(ServerLevel level) {
        RoundSnapshot s = SNAPSHOTS.get(level.dimension());
        if (s == null) {
            s = SNAPSHOTS.computeIfAbsent(level.dimension(), k -> new RoundSnapshot());
        }
        s.demand();
        return s;
    }

    private static void applyEdit(ServerLevel level, Edit e) {
        if (e.at == null) {
            destroy(level, e.key);
        } else {
            deflect(level, e.key, e.at, e.velocity);
        }
    }

    private static RoundBatch batch(ServerLevel level) {
        SimTier<RoundBatch> tier = SimWorld.get(level).tier(KIND);
        List<RoundBatch> view = tier.view();
        if (view.isEmpty()) {
            tier.add(new RoundBatch(Ground.of(level)));
        }
        return view.get(0);
    }

    /**
     * A gun's shot: heading spread by {@code inaccuracy} + the preset's dispersion (degrees), at muzzle speed, plus
     * {@code carrier} velocity.
     * @return the round's key
     */
    public static long fire(ServerLevel level, KineticPreset preset, Vec3 from, Vec3 direction, float inaccuracy,
                            Vec3 carrier, @Nullable Entity shooter, @Nullable UUID faction) {
        Vec3 heading = direction.lengthSqr() < 1.0e-8 ? new Vec3(0.0, 1.0, 0.0) : direction.normalize();
        heading = spread(heading, inaccuracy + preset.dispersion(), level.random);
        return launch(level, preset, from, heading.scale(preset.muzzleSpeed()).add(carrier), shooter, faction);
    }

    /** {@code heading} (unit) scattered by {@code spreadDeg}, as {@link #fire}; unchanged at 0. */
    public static Vec3 spread(Vec3 heading, float spreadDeg, RandomSource random) {
        if (spreadDeg > 0.0f) {
            double s = 0.0172275 * Math.toRadians(spreadDeg) * 40.0;
            return heading.add(random.triangle(0.0, s), random.triangle(0.0, s), random.triangle(0.0, s)).normalize();
        }
        return heading;
    }

    /** A round at {@code at} moving {@code velocity}. @return the round's key */
    public static long launch(ServerLevel level, KineticPreset preset, Vec3 at, Vec3 velocity,
                              @Nullable Entity shooter, @Nullable UUID faction) {
        return launch(level, preset, at, velocity, shooter, faction, 1.0f, 0, NO_SEQ);
    }

    /**
     * {@link #launch(ServerLevel, KineticPreset, Vec3, Vec3, Entity, UUID)}, lag-compensated.
     * @param damageScale direct-hit damage factor
     * @param rewindTicks each step sweeps living targets as broadcast {@code rewindTicks} before the step's
     *                    {@code EntityHistory.broadcastTick} (untracked entities and passengers live); 0 = live
     * @param shooterSeq  on the wire with the shooter id (client tracer adoption); {@link #NO_SEQ} none
     * @return the round's key
     */
    public static long launch(ServerLevel level, KineticPreset preset, Vec3 at, Vec3 velocity,
                              @Nullable Entity shooter, @Nullable UUID faction, float damageScale, int rewindTicks,
                              int shooterSeq) {
        return launch(level, preset, at, velocity, shooter, faction, damageScale, rewindTicks, shooterSeq, 0.0f);
    }

    /**
     * {@link #launch(ServerLevel, KineticPreset, Vec3, Vec3, Entity, UUID, float, int, int)}, fired {@code lead}
     * ticks into the current tick: first step flies {@code 1 - lead} of it, so rounds launched together string out.
     * @param lead {@code [0, 1)}
     */
    public static long launch(ServerLevel level, KineticPreset preset, Vec3 at, Vec3 velocity,
                              @Nullable Entity shooter, @Nullable UUID faction, float damageScale, int rewindTicks,
                              int shooterSeq, float lead) {
        if (rewindTicks < 0 || !(damageScale >= 0.0f) || !(lead >= 0.0f && lead < 1.0f)) {
            throw new IllegalArgumentException("rewind " + rewindTicks + ", damage scale " + damageScale
                    + ", lead " + lead);
        }
        long key = nextKey();
        Launch launch = new Launch(key, preset, at, velocity, shooter, faction, damageScale, rewindTicks,
                shooterSeq, lead);
        if (WorldInbox.offWorld()) {
            LAUNCHES.computeIfAbsent(level.dimension(), k -> new WorldInbox<>()).post(launch);
        } else {
            admit(level, launch);
        }
        return key;
    }

    private static void admit(ServerLevel level, Launch l) {
        RoundBatch b = batch(level);
        int i = b.add(l.key, l.preset, l.at.x, l.at.y, l.at.z, l.velocity.x, l.velocity.y, l.velocity.z,
                l.shooter == null ? -1 : l.shooter.getId(), l.faction, l.damageScale, l.rewindTicks, l.shooterSeq,
                l.lead);
        RoundNetwork.sync(level, b, i);
    }

    public static int count(ServerLevel level) {
        return batch(level).size;
    }

    /** Position of a round in flight; null once it has ended. */
    @Nullable
    public static Vec3 position(ServerLevel level, long key) {
        if (WorldInbox.offWorld()) {
            return snapshot(level).position(key);
        }
        RoundBatch b = batch(level);
        int i = b.indexOf(key);
        return i < 0 ? null : new Vec3(b.x[i], b.y[i], b.z[i]);
    }

    @Nullable
    public static KineticPreset preset(ServerLevel level, long key) {
        if (WorldInbox.offWorld()) {
            return snapshot(level).preset(key);
        }
        RoundBatch b = batch(level);
        int i = b.indexOf(key);
        return i < 0 ? null : b.preset[i];
    }

    /** Ticks of life left; -1 once ended. */
    public static int remainingLife(ServerLevel level, long key) {
        RoundBatch b = batch(level);
        int i = b.indexOf(key);
        return i < 0 ? -1 : b.life[i];
    }

    /** Chunks (packed) whose tickets the round holds; empty for none or ended. */
    public static long[] heldChunks(ServerLevel level, long key) {
        RoundBatch b = batch(level);
        int i = b.indexOf(key);
        return i < 0 ? RoundBatch.NO_CHUNKS : b.chunks[i].clone();
    }

    @Nullable
    public static Vec3 velocity(ServerLevel level, long key) {
        if (WorldInbox.offWorld()) {
            return snapshot(level).velocity(key);
        }
        RoundBatch b = batch(level);
        int i = b.indexOf(key);
        return i < 0 ? null : new Vec3(b.vx[i], b.vy[i], b.vz[i]);
    }

    /** Ricochets so far; -1 once ended. */
    public static int ricochets(ServerLevel level, long key) {
        RoundBatch b = batch(level);
        int i = b.indexOf(key);
        return i < 0 ? -1 : b.ricochets[i];
    }

    /** Shooter of a round in flight, if still loaded; null once ended. */
    @Nullable
    public static Entity shooter(ServerLevel level, long key) {
        if (WorldInbox.offWorld()) {
            int id = snapshot(level).shooterId(key);
            return id < 0 ? null : level.getEntity(id);
        }
        RoundBatch b = batch(level);
        int i = b.indexOf(key);
        return i < 0 || b.shooter[i] < 0 ? null : level.getEntity(b.shooter[i]);
    }

    /** Rounds in {@code box}: keys. */
    public static long[] within(ServerLevel level, AABB box) {
        if (WorldInbox.offWorld()) {
            return snapshot(level).within(box);
        }
        RoundBatch b = batch(level);
        long[] found = new long[b.size];
        int n = 0;
        for (int i = 0; i < b.size; i++) {
            if (box.contains(b.x[i], b.y[i], b.z[i])) {
                found[n++] = b.key[i];
            }
        }
        return Arrays.copyOf(found, n);
    }

    /** Advance one round one tick now (tests, deterministic stepping). @return false once it has ended */
    public static boolean step(ServerLevel level, long key) {
        RoundBatch b = batch(level);
        int i = b.indexOf(key);
        return i >= 0 && step(level, b, i) && b.indexOf(key) >= 0;
    }

    /** Destroy a round in flight (active protection): no warhead. @return false if it had already ended */
    public static boolean destroy(ServerLevel level, long key) {
        if (WorldInbox.offWorld()) {
            edits(level).post(new Edit(key, null, null));
            return true;
        }
        RoundBatch b = batch(level);
        int i = b.indexOf(key);
        if (i < 0) {
            return false;
        }
        end(level, b, i, RoundEnd.DESTROYED);
        return true;
    }

    /**
     * Put a round in flight at {@code at}, moving at {@code velocity} (a Rebounder turning it): its client copy is
     * resynced, as after a ricochet. @return false if it had already ended
     */
    public static boolean deflect(ServerLevel level, long key, Vec3 at, Vec3 velocity) {
        if (WorldInbox.offWorld()) {
            edits(level).post(new Edit(key, at, velocity));
            return true;
        }
        RoundBatch b = batch(level);
        int i = b.indexOf(key);
        if (i < 0) {
            return false;
        }
        b.x[i] = at.x;
        b.y[i] = at.y;
        b.z[i] = at.z;
        b.vx[i] = velocity.x;
        b.vy[i] = velocity.y;
        b.vz[i] = velocity.z;
        RoundNetwork.sync(level, b, i);
        return true;
    }

    @Override
    public ResourceLocation id() {
        return Ids.of(WFLib.MODID, "round");
    }

    @Override
    public boolean persistent() {
        return false;
    }

    @Override
    public CompoundTag save(RoundBatch record) {
        throw new UnsupportedOperationException("transient");
    }

    @Override
    public RoundBatch load(CompoundTag tag) {
        throw new UnsupportedOperationException("transient");
    }

    @Override
    public void resolve(ServerLevel level, SimTier<RoundBatch> tier) {
        this.advance(level, tier);
        RoundSnapshot snapshot = SNAPSHOTS.get(level.dimension());
        if (snapshot != null) {
            List<RoundBatch> view = tier.view();
            snapshot.publish(view.isEmpty() ? null : view.get(0));
        }
    }

    private void advance(ServerLevel level, SimTier<RoundBatch> tier) {
        WorldInbox<Launch> inbox = LAUNCHES.get(level.dimension());
        if (inbox != null) {
            inbox.drain(l -> admit(level, l));
        }
        WorldInbox<Edit> edits = EDITS.get(level.dimension());
        if (edits != null) {
            edits.drain(e -> applyEdit(level, e));
        }
        WorldInbox<Runnable> answered = ANSWERS.get(level.dimension());
        if (answered != null) {
            answered.drain(Runnable::run);
        }
        VirtualGroundEvents.drain(level);
        DeferredImpacts.get(level).apply(level);
        if (tier.view().isEmpty()) {
            return;
        }
        if (!level.tickRateManager().runsNormally()) {
            RoundNetwork.flush(level);
            return;
        }
        RoundBatch b = tier.view().get(0);
        if (b.parked != null && !b.parked.isEmpty()) {
            expireParked(level, b);
        }
        long t0 = System.nanoTime();
        for (int i = 0; i < b.size; ) {
            if (!step(level, b, i)) {
                continue;
            }
            if (b.dark[i] && !watched(level, b, i)) {
                long key = b.key[i];
                for (int n = 1; n < MAX_SUBSTEPS && b.dark[i] && darkAhead(level, b, i); n++) {
                    if (!step(level, b, i)) {
                        break;
                    }
                }
                if (i >= b.size || b.key[i] != key) {
                    continue;
                }
            }
            i++;
        }
        b.resolveNanos = System.nanoTime() - t0;
        RoundNetwork.flush(level);
    }

    /** Wall time of the last tick's round steps in {@code level}, ns. */
    public static long lastResolveNanos(ServerLevel level) {
        return batch(level).resolveNanos;
    }

    /** {@code post_pen} round through an armour answer without a burst point: bursts this far along the line, m. */
    private static final double POST_PEN_DEPTH = 1.0;

    /** Falling this far below the build range => expired (vanilla {@code Entity.checkBelowWorld} depth). */
    public static final int VOID_DEPTH = 64;

    /** Edges one tick of flight can run over. */
    private static final int EDGES = 4;

    /** @return false if round {@code i} ended (the next round now sits at {@code i}) */
    private static boolean step(ServerLevel level, RoundBatch b, int i) {
        if (b.ground.flat() || b.rest[i] >= 0) {
            return fly(level, b, i, 1.0);
        }
        for (int k = 0; k < EDGES; k++) {
            b.cross(i);
            double until = b.until(i);
            if (until >= 1.0) {
                break;
            }
            b.flown = false;
            if (!fly(level, b, i, until)) {
                return false;
            }
            if (!b.flown) {
                return true;
            }
        }
        return fly(level, b, i, 1.0);
    }

    /** {@code until}: fraction of the tick to fly to, from {@link RoundBatch#done}. @return as {@link #step} */
    private static boolean fly(ServerLevel level, RoundBatch b, int i, double until) {
        if (b.parked != null && b.parked.containsKey(b.key[i])) {
            return true;
        }
        KineticPreset preset = b.preset[i];
        b.dark[i] = false;
        boolean fresh = b.done[i] == 0.0;
        double share = until - b.done[i];
        if (fresh && --b.life[i] <= 0 || b.y[i] < level.getMinBuildHeight() - VOID_DEPTH && b.vy[i] <= 0.0) {
            end(level, b, i, RoundEnd.EXPIRED);
            return false;
        }
        boolean waiting = false;
        if (preset.loadsChunks()) {
            waiting = ground(level, b, i, share) == Columns.WAIT;
            if (waiting && (b.rest[i] >= 0 || !strikesBeforeUnloaded(level, b, i, share))) {
                return true;
            }
        } else if (b.rest[i] >= 0 && !loaded(level, b.x[i], b.z[i])) {
            Vec3 at = new Vec3(b.x[i], b.y[i], b.z[i]);
            defer(level, b, i, true, at, Vec3.ZERO, BlockPos.containing(at), Direction.UP, false);
            end(level, b, i, RoundEnd.DEFERRED);
            return false;
        }
        Entity shooter = b.shooter[i] < 0 ? null : level.getEntity(b.shooter[i]);
        if (b.rest[i] >= 0) {
            return rest(level, b, i, shooter);
        }
        long key = b.key[i];
        if (fresh && preset.hasEffects(ImpactTrigger.FLIGHT)) {
            ImpactEffects.fire(new ImpactContext(level, ImpactTrigger.FLIGHT, preset, key, null, shooter,
                    b.faction[i], new Vec3(b.x[i], b.y[i], b.z[i]), new Vec3(b.vx[i], b.vy[i], b.vz[i]), null, null,
                    null, null, null, preset.lifeTicks() - b.life[i]));
            if (i >= b.size || b.key[i] != key) {
                return false;
            }
        }
        Vec3 from = new Vec3(b.x[i], b.y[i], b.z[i]);
        Vec3 to = from.add(b.vx[i], b.vy[i], b.vz[i]);
        boolean led = b.lead[i] > 0.0f;
        if (led) {
            to = from.lerp(to, 1.0 - b.lead[i]);
        }
        if (share < 1.0) {
            to = from.lerp(to, share);
        }
        int span = preset.loadsChunks() ? LOADED : span(level, from, to);
        // Undecoded column ahead: fly the decoded prefix now (targets short of it), wait at its edge.
        boolean partial = waiting || span == PENDING;
        double reached = 0.0;
        if (partial) {
            double t = prefix(level, waiting ? null : AsyncTerrainSource.of(level), from, to);
            if (t <= 0.0) {
                return true;
            }
            to = from.lerp(to, t);
            reached = b.done[i] + share * t;
            if (!waiting) {
                span = span(level, from, to);
            }
        }
        AsyncTerrainSource terrain = span == LOADED ? null : AsyncTerrainSource.of(level);
        int sweep = span;
        int wet = fluid(level, terrain, b.x[i], b.y[i], b.z[i]);
        if (wet < 0) {
            return true;
        }
        Entity shooterRoot = shooter == null ? null : shooter.getRootVehicle();
        Predicate<Entity> canHit = !preset.entityContact() ? e -> false
                : e -> e.isAlive() && !e.isSpectator() && e.canBeHitByProjectile()
                && (shooterRoot == null || e.getRootVehicle() != shooterRoot);
        long when = b.rewind[i] == 0 ? RoundDamageSource.LIVE : EntityHistory.broadcastTick(level) - b.rewind[i];
        Vec3 velocity = new Vec3(b.vx[i], b.vy[i], b.vz[i]);
        List<Entity> struck = null;
        long seed = b.seq[i] != NO_SEQ ? BlockPen.shot(b.shooter[i], b.seq[i]) : key;
        boolean skips = preset.blockPen() > 0.0f && preset.penetration() == 0;
        int pierced = 0;
        boolean bounced = false;
        boolean redirected = false;
        boolean keepPassing = false;
        while (true) {
            BlockHitResult block = clip(level, terrain, from, to);
            if (block == PENDING_HIT) {
                if (pierced == 0 && !bounced) {
                    return true;
                }
                // TODO: deflected remainder over a column still decoding flies as air.
                break;
            }
            Vec3 end = block.getType() == HitResult.Type.MISS ? to : block.getLocation();
            BlockHitResult water = null;
            Vec3 skim = null;
            if (skips && wet == 0 && terrain == null && velocity.y < 0.0 && b.ricochets[i] < Ricochet.MAX) {
                water = Ricochet.water(level, from, end);
                if (water != null) {
                    skim = Ricochet.bounce(velocity, Ricochet.UP, Ricochet.WATER, true,
                            BlockPen.seed(seed, water.getBlockPos()));
                    if (skim != null) {
                        end = water.getLocation();
                    }
                }
            }
            Shields.Struck shield = sweep == DARK || !preset.entityContact() || !ArmorSystem.active() ? null
                    : Shields.first(level, from, end, when, shooterRoot);
            if (shield != null) {
                end = shield.at();
            }
            List<Entity> done = struck;
            // Padded body boxes reach past a raised plate: its holder waits for what comes through.
            Entity covered = shield == null ? null : shield.holder();
            List<EntityHit> hits = sweep == DARK ? List.of() : entityHits(level, from, end,
                    done == null && covered == null ? canHit
                            : e -> e != covered && canHit.test(e) && (done == null || !done.contains(e)), when);
            if (sweep != DARK && !RoundConfig.snapshot().rewindWholeFlight()) {
                // Spent by a step that swept entities: a retried (decoding) or dark step keeps it.
                b.rewind[i] = 0;
            }
            EntityHit glanced = null;
            Vec3 glance = null;
            EntityHit passed = null;
            Vec3 passedVelocity = null;
            for (EntityHit eh : hits) {
                if (eh.entity.getId() == b.passing[i]) {
                    keepPassing = true;
                    if (struck == null) {
                        struck = new ArrayList<>(2);
                    }
                    struck.add(eh.entity);
                    continue;
                }
                if (park(level, b, i, eh, from, end, velocity, shooter)) {
                    return true;
                }
                ProjectileStrikeEvent strike = strike(level, preset, null, key, eh, from, end, velocity,
                        shooter, b.faction[i], b.damageScale[i], b.ricochets[i] < Ricochet.MAX, b.ricochets[i] > 0);
                // Listeners may end this round (destroy => swap-remove); keys are unique.
                if (i >= b.size || b.key[i] != key) {
                    return false;
                }
                if (finish(level, b, i, preset, eh, strike, shooter)) {
                    return false;
                }
                ProjectileStrikeEvent.Outcome outcome = strike.outcome();
                if (struck == null) {
                    struck = new ArrayList<>(2);
                }
                struck.add(eh.entity);
                if (outcome == ProjectileStrikeEvent.Outcome.PROCEED) {
                    keepPassing = true;
                    b.passing[i] = eh.entity.getId();
                }
                if (outcome == ProjectileStrikeEvent.Outcome.RICOCHET) {
                    glanced = eh;
                    glance = strike.ricochet();
                    break;
                }
                if (outcome == ProjectileStrikeEvent.Outcome.THROUGH) {
                    passed = eh;
                    passedVelocity = strike.through();
                    break;
                }
            }
            if (passed != null) {
                keepPassing = true;
                double left = Math.max(0.0, from.distanceTo(to) - from.distanceTo(passed.at)) / velocity.length();
                velocity = passedVelocity;
                from = passed.at;
                to = from.add(velocity.scale(left));
                b.passing[i] = passed.entity.getId();
                redirected = true;
                sweep = span(level, from, to);
                if (sweep != LOADED && terrain == null) {
                    terrain = AsyncTerrainSource.of(level);
                }
                continue;
            }
            if (sweep != DARK && preset.entityContact() && RoundConfig.snapshot().nearMissRadius() > 0.0) {
                nearMiss(level, preset, shooterRoot, from, end, velocity, struck);
            }
            if (shield != null && glanced == null) {
                Vec3 out = throughShield(level, preset, shield, velocity, b.ricochets[i] > 0,
                        BlockPen.mix(seed ^ shield.holder().getId()));
                if (out == null) {
                    if (kinetic(preset)) {
                        end(level, b, i, shield.at(), RoundEnd.ENTITY);
                    } else {
                        detonate(level, b, i, shield.at(), shooter, RoundEnd.ENTITY);
                    }
                    return false;
                }
                double left = Math.max(0.0, from.distanceTo(to) - from.distanceTo(shield.at())) / velocity.length();
                velocity = out;
                from = BlockPen.resume(shield.at(), velocity);
                to = from.add(velocity.scale(left));
                redirected = true;
                sweep = span(level, from, to);
                if (sweep != LOADED && terrain == null) {
                    terrain = AsyncTerrainSource.of(level);
                }
                continue;
            }
            Vec3 bounceAt = null;
            Vec3 bounce = null;
            Vec3 normal = null;
            RoundSurface surface = null;
            BlockHitResult surfaceBlock = null;
            if (glanced != null) {
                bounceAt = glanced.at;
                bounce = glance;
                normal = glance.normalize().subtract(velocity.normalize()).normalize();
                surface = RoundSurface.ENTITY;
            } else if (skim != null) {
                bounceAt = water.getLocation();
                bounce = skim;
                normal = Ricochet.UP;
                surface = RoundSurface.WATER;
                surfaceBlock = water;
            } else if (block.getType() == HitResult.Type.MISS) {
                break;
            }
            BlockPos hitPos = block.getBlockPos();
            boolean unloaded = bounce == null && !loaded(level, hitPos.getX(), hitPos.getZ());
            if (bounce == null && !unloaded && drill(level, b, i, block, shooter)) {
                from = block.getLocation();
                continue;
            }
            // Entry from air only: right after a pierce exit (adjacent block) the round is inside the layer.
            if (bounce == null && !unloaded && skips && b.ricochets[i] < Ricochet.MAX
                    && (pierced == 0 || from.distanceTo(block.getLocation()) > Ricochet.OFF)) {
                BlockState state = level.getBlockState(hitPos);
                RoundTerrain.Hit framed = block instanceof RoundTerrain.Hit h ? h : null;
                Vec3 n = framed == null ? Vec3.atLowerCornerOf(block.getDirection().getNormal())
                        : framed.worldNormal();
                if (Ricochet.holds(BlockPen.capacity(preset.blockPen() * (b.ricochets[i] > 0 ? Ricochet.TUMBLE_PEN
                                : 1.0f), preset.muzzleSpeed(), velocity.length()), PenTable.resistance(state),
                        state.getCollisionShape(level, hitPos), block.getDirection(),
                        framed == null ? velocity : framed.frame.toLocalDir(velocity))) {
                    bounce = Ricochet.bounce(velocity, n, PenTable.ricochet(state), false, BlockPen.seed(seed, hitPos));
                }
                if (bounce != null) {
                    bounceAt = block.getLocation();
                    normal = n;
                    surface = RoundSurface.BLOCK;
                    surfaceBlock = block;
                    BlockDamage.hit(level, hitPos, state, preset.mass() * velocity.subtract(bounce).length() * 20.0,
                            shooter);
                }
            }
            BlockPen.Pass pass = bounce == null && preset.blockPen() > 0.0f && pierced < BlockPen.MAX_PER_STEP
                    ? pierce(level, terrain, preset, block, velocity, seed, b.ricochets[i] > 0) : null;
            if (bounce != null) {
                b.ricochets[i]++;
                RoundNetwork.ricocheted(level, b, i, bounceAt, normal, surface,
                        surfaceBlock == null ? 0L : surfaceBlock.getBlockPos().asLong());
                if (preset.hasEffects(ImpactTrigger.RICOCHET)) {
                    ImpactEffects.fire(new ImpactContext(level, ImpactTrigger.RICOCHET, preset, key, null, shooter,
                            b.faction[i], bounceAt, bounce, surfaceBlock, glanced == null ? null : glanced.entity,
                            glanced == null ? null : glanced.parts, null, null));
                    if (i >= b.size || b.key[i] != key) {
                        return false;
                    }
                }
                double left = Math.max(0.0, from.distanceTo(to) - from.distanceTo(bounceAt)) / velocity.length();
                velocity = bounce;
                from = bounceAt.add(normal.scale(Ricochet.OFF));
                to = from.add(velocity.scale(left));
                bounced = true;
                sweep = span(level, from, to);
                if (sweep != LOADED && terrain == null) {
                    terrain = AsyncTerrainSource.of(level);
                }
                continue;
            }
            if (pass != null) {
                NeoForge.EVENT_BUS.post(new RoundPierceEvent(level, preset, key, block, pass, velocity));
                if (!unloaded && preset.hasEffects(ImpactTrigger.PIERCE_IN)) {
                    ImpactEffects.fire(new ImpactContext(level, ImpactTrigger.PIERCE_IN, preset, key, null, shooter,
                            b.faction[i], block.getLocation(), velocity, block, null, null, pass, null));
                }
                if (!unloaded && pass.exited() && preset.hasEffects(ImpactTrigger.PIERCE_OUT)) {
                    ImpactEffects.fire(new ImpactContext(level, ImpactTrigger.PIERCE_OUT, preset, key, null, shooter,
                            b.faction[i], pass.point(), pass.velocity(), block, null, null, pass, null));
                }
                if (i >= b.size || b.key[i] != key) {
                    return false;
                }
                RoundNetwork.pierced(level, b, i, block, pass);
            }
            if (!unloaded && skips) {
                Vec3 after = pass != null && pass.exited() ? pass.velocity() : Vec3.ZERO;
                BlockDamage.hit(level, hitPos, level.getBlockState(hitPos),
                        preset.mass() * velocity.subtract(after).length() * 20.0, shooter);
            }
            if (pass != null && pass.exited()) {
                double left = Math.max(0.0, from.distanceTo(to) - from.distanceTo(pass.point())) / velocity.length();
                velocity = pass.velocity();
                from = BlockPen.resume(pass.point(), velocity);
                to = from.add(velocity.scale(left));
                pierced++;
                sweep = span(level, from, to);
                if (sweep != LOADED && terrain == null) {
                    terrain = AsyncTerrainSource.of(level);
                }
                continue;
            }
            Vec3 at = pass == null ? block.getLocation() : pass.point();
            boolean held = awaited(level, at, preset.blastSize());
            if (unloaded) {
                if (preload(level, b, i, hitPos, held)) {
                    return true;
                }
                defer(level, b, i, false, at, velocity, hitPos, block.getDirection(), announce(level, preset, at, velocity));
                end(level, b, i, at, RoundEnd.BLOCK, true);
                return false;
            }
            if (held && preload(level, b, i, hitPos, true)) {
                return true;
            }
            NeoForge.EVENT_BUS.post(new RoundImpactEvent(level, preset, block, velocity));
            if (preset.hasEffects(ImpactTrigger.BLOCK)) {
                ImpactEffects.fire(new ImpactContext(level, ImpactTrigger.BLOCK, preset, key, null, shooter,
                        b.faction[i], at, velocity, block, null, null, pass, null));
            }
            if (i >= b.size || b.key[i] != key) {
                return false;
            }
            if (preset.fuseDelay() > 0 || preset.burrow() > 0.0f) {
                land(level, b, i, at);
                return true;
            }
            detonate(level, b, i, at, shooter, RoundEnd.BLOCK);
            return false;
        }
        if (!keepPassing) {
            b.passing[i] = -1;
        }
        if (fuseTripped(level, terrain, preset, new Vec3(b.x[i], b.y[i], b.z[i]),
                new Vec3(b.vx[i], b.vy[i], b.vz[i]).scale(share), canHit)) {
            detonate(level, b, i, new Vec3(b.x[i], b.y[i], b.z[i]), shooter, RoundEnd.FUSE);
            return false;
        }
        if (until < 1.0 && !partial) {
            b.x[i] = to.x;
            b.y[i] = to.y;
            b.z[i] = to.z;
            b.vx[i] = velocity.x;
            b.vy[i] = velocity.y;
            b.vz[i] = velocity.z;
            b.done[i] = until;
            b.flown = true;
            if (pierced > 0 || bounced || redirected) {
                RoundNetwork.sync(level, b, i);
            }
            return true;
        }
        if (pierced > 0 || bounced || redirected || partial || led || !fresh) {
            b.x[i] = to.x;
            b.y[i] = to.y;
            b.z[i] = to.z;
            b.vx[i] = velocity.x;
            b.vy[i] = velocity.y;
            b.vz[i] = velocity.z;
            b.lead[i] = 0.0f;
            if (!partial) {
                b.done[i] = 0.0;
            } else if (waiting) {
                // The rest of the tick stays owed: decay and gravity once per tick flown.
                b.done[i] = reached;
            }
            if (partial || led) {
                // Sub-tick advance: no decay/gravity; the client learns the delay from the resync.
                RoundNetwork.sync(level, b, i);
                return true;
            }
        } else {
            b.x[i] += b.vx[i];
            b.y[i] += b.vy[i];
            b.z[i] += b.vz[i];
        }
        double decay = Ricochet.decay(preset, Math.sqrt(b.vx[i] * b.vx[i] + b.vy[i] * b.vy[i] + b.vz[i] * b.vz[i]),
                b.ricochets[i] > 0);
        float gravity = preset.gravity();
        if (wet != 0) {
            decay = (double) (1.0f - Math.max(preset.waterDrag(), 0.0f));
            gravity *= preset.waterGravityFactor();
        }
        b.vx[i] = b.vx[i] * decay;
        b.vy[i] = b.vy[i] * decay - gravity;
        b.vz[i] = b.vz[i] * decay;
        b.dark[i] = sweep == DARK;
        if (pierced > 0 || bounced || redirected) {
            RoundNetwork.sync(level, b, i);
        }
        return true;
    }

    /** {@link KineticPreset#blockPen} through the struck voxel: loaded state, else its on-disk solidity. */
    private static BlockPen.Pass pierce(ServerLevel level, @Nullable AsyncTerrainSource terrain, KineticPreset preset,
                                        BlockHitResult hit, Vec3 velocity, long seed, boolean tumbling) {
        BlockPos pos = hit.getBlockPos();
        LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        VoxelShape shape;
        float resistance;
        if (chunk != null) {
            BlockState state = chunk.getBlockState(pos);
            shape = state.getCollisionShape(level, pos);
            resistance = PenTable.resistance(state);
        } else {
            SectionSolidity section = terrain.column(pos.getX() >> 4, pos.getZ() >> 4)[(pos.getY() >> 4)
                    - terrain.minSection()];
            int index = SectionSolidity.index(pos.getX(), pos.getY(), pos.getZ());
            BlockState partial = section.partial(index);
            shape = partial == null ? Shapes.block() : partial.getCollisionShape(EmptyBlockGetter.INSTANCE, pos);
            resistance = partial == null ? section.resistance(index) : PenTable.resistance(partial);
        }
        RoundTerrain.Frame frame = hit instanceof RoundTerrain.Hit h ? h.frame : null;
        BlockPen.Pass pass = BlockPen.pass(shape, pos, frame == null ? hit.getLocation() : frame.toLocal(hit.getLocation()),
                frame == null ? velocity : frame.toLocalDir(velocity), resistance,
                BlockPen.capacity(preset.blockPen() * (tumbling ? Ricochet.TUMBLE_PEN : 1.0f), preset.muzzleSpeed(),
                        velocity.length()), BlockPen.seed(seed, pos));
        return frame == null ? pass
                : new BlockPen.Pass(pass.exited(), frame.toWorld(pass.point()), frame.toWorldDir(pass.velocity()),
                pass.spent());
    }

    private static void land(ServerLevel level, RoundBatch b, int i, Vec3 at) {
        b.x[i] = at.x;
        b.y[i] = at.y;
        b.z[i] = at.z;
        b.vx[i] = 0.0;
        b.vy[i] = 0.0;
        b.vz[i] = 0.0;
        b.done[i] = 0.0;
        b.rest[i] = b.preset[i].fuseDelay();
        b.burrow[i] = b.preset[i].burrow();
        RoundNetwork.sync(level, b, i);
    }

    /** Landed: burrow, then the fuse. @return false once ended */
    private static boolean rest(ServerLevel level, RoundBatch b, int i, @Nullable Entity shooter) {
        if (b.burrow[i] > 0.0f) {
            BlockPos below = BlockPos.containing(b.x[i], b.y[i], b.z[i]).below();
            BlockState state = level.getBlockState(below);
            float cost = Math.max(0.1f, state.getDestroySpeed(level, below));
            if (below.getY() <= level.getMinBuildHeight() || state.getDestroySpeed(level, below) < 0.0f
                    || !state.isAir() && (cost > b.burrow[i] || BlockDamage.isProtected(level, below, shooter))) {
                b.burrow[i] = 0.0f;
                return true;
            }
            if (!state.isAir()) {
                b.burrow[i] -= cost;
                level.destroyBlock(below, false, shooter);
            }
            b.y[i] = below.getY();
            RoundNetwork.sync(level, b, i);
            return true;
        }
        if (b.rest[i]-- > 0) {
            return true;
        }
        detonate(level, b, i, new Vec3(b.x[i], b.y[i], b.z[i]), shooter, RoundEnd.FUSE);
        return false;
    }

    private enum Columns { FLY, WAIT }

    /**
     * Chunk-loading round, this tick's segment: every column loaded or wholly above the build limit => fly; else
     * tickets on all the segment's columns, fly the loaded prefix only (life refunded). Never a synchronous load.
     */
    private static Columns ground(ServerLevel level, RoundBatch b, int i, double share) {
        double ex = b.x[i] + b.vx[i] * share;
        double ey = b.y[i] + b.vy[i] * share;
        double ez = b.z[i] + b.vz[i] * share;
        if (ey >= level.getMaxBuildHeight() && b.y[i] >= level.getMaxBuildHeight()) {
            return Columns.FLY;
        }
        LongArrayList segment = walk(b.x[i], b.z[i], ex, ez);
        boolean all = true;
        for (int k = 0; k < segment.size() && all; k++) {
            long c = segment.getLong(k);
            all = level.getChunkSource().getChunkNow(ChunkPos.getX(c), ChunkPos.getZ(c)) != null;
        }
        if (all) {
            return Columns.FLY;
        }
        b.chunks[i] = segment.toLongArray();
        hold(level, b.chunks[i]);
        if (b.done[i] == 0.0) {
            b.life[i]++;
        }
        return Columns.WAIT;
    }

    /** Renewed by every waiting tick, lapses by itself. */
    private static void hold(ServerLevel level, long[] chunks) {
        ChunkTicketOps.run(level, () -> {
            for (long c : chunks) {
                Levels.holdBriefly(level, c);
            }
        });
    }

    /** {@link #span}: every column under the segment loaded. */
    private static final int LOADED = 0;
    /** Some loaded, some flown on disk terrain. */
    private static final int MIXED = 1;
    /** None loaded within {@link #ENTITY_REACH}: no entity can be struck. */
    private static final int DARK = 2;
    /** An unloaded column in the build range is still decoding: fly up to it, then wait (life spent). */
    private static final int PENDING = 3;
    /** {@link #columns} flags. */
    private static final int SOME_LOADED = 1;
    private static final int SOME_UNLOADED = 2;
    private static final int UNDECODED = 4;
    /** Clip sentinel: a voxel's column is still decoding. */
    private static final BlockHitResult PENDING_HIT = BlockHitResult.miss(Vec3.ZERO, Direction.DOWN, BlockPos.ZERO);

    /**
     * Non-chunk-loading round's segment over chunk columns; requests undecoded ones, plus {@link #LOOKAHEAD} ticks of
     * straight travel beyond once off loaded ground.
     */
    private static int span(ServerLevel level, Vec3 from, Vec3 to) {
        boolean ground = Math.min(from.y, to.y) < level.getMaxBuildHeight()
                && Math.max(from.y, to.y) >= level.getMinBuildHeight();
        int flags = columns(level, ground ? AsyncTerrainSource.of(level) : null, from.x, from.z, to.x, to.z);
        double ax = to.x + (to.x - from.x) * LOOKAHEAD;
        double az = to.z + (to.z - from.z) * LOOKAHEAD;
        if (flags == SOME_LOADED) {
            if (!loaded(level, ax, az)) {
                ahead(level, to, ax, az);
            }
            return LOADED;
        }
        ahead(level, to, ax, az);
        return (flags & UNDECODED) != 0 ? PENDING
                : (flags & SOME_LOADED) != 0 || loadedNear(level, from, to) ? MIXED : DARK;
    }

    private static void ahead(ServerLevel level, Vec3 to, double ax, double az) {
        AsyncTerrainSource terrain = AsyncTerrainSource.of(level);
        columns(level, terrain, to.x, to.z, ax, az);
        Turn t = Ground.of(level).leaving(to.x, to.z, ax, az);
        if (!t.isNone()) {
            columns(level, terrain, t.x(to.x, to.z), t.z(to.x, to.z), t.x(ax, az), t.z(ax, az));
        }
    }

    /** Pullback off the first undecoded column's face, fraction of the segment: its voxels stay out of the clip. */
    private static final double PREFIX_EPSILON = 1.0e-6;

    /**
     * A block or entity on the loaded part of the segment: a waiting round flies only to strike it; else it holds, and
     * flies whole ticks.
     */
    private static boolean strikesBeforeUnloaded(ServerLevel level, RoundBatch b, int i, double share) {
        Vec3 from = new Vec3(b.x[i], b.y[i], b.z[i]);
        Vec3 to = from.add(b.vx[i] * share, b.vy[i] * share, b.vz[i] * share);
        double t = prefix(level, null, from, to);
        if (t <= 0.0) {
            return false;
        }
        Vec3 end = from.lerp(to, t);
        if (level.clip(new ClipContext(from, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                CollisionContext.empty())).getType() != HitResult.Type.MISS) {
            return true;
        }
        Entity shooter = b.shooter[i] < 0 ? null : level.getEntity(b.shooter[i]);
        Entity root = shooter == null ? null : shooter.getRootVehicle();
        return b.preset[i].entityContact() && !level.getEntities((Entity) null, new AABB(from, end).inflate(1.0),
                e -> e.isAlive() && !e.isSpectator() && e.canBeHitByProjectile()
                        && (root == null || e.getRootVehicle() != root)).isEmpty();
    }

    /**
     * Fraction of {@code from -> to} before its first column neither loaded nor decoded in {@code terrain} (XZ entry),
     * less {@link #PREFIX_EPSILON}; 0 => at or in it. Columns already requested by the caller.
     */
    private static double prefix(ServerLevel level, @Nullable AsyncTerrainSource terrain, Vec3 from, Vec3 to) {
        LongArrayList crossed = walk(from.x, from.z, to.x, to.z);
        for (int k = 0, n = crossed.size(); k < n; k++) {
            long c = crossed.getLong(k);
            int cx = ChunkPos.getX(c);
            int cz = ChunkPos.getZ(c);
            if (level.getChunkSource().getChunkNow(cx, cz) == null && (terrain == null || terrain.peek(cx, cz) == null)) {
                double tx = entry(from.x, to.x, cx << 4);
                double tz = entry(from.z, to.z, cz << 4);
                double t = Math.max(tx, tz);
                // Already pulled back to the face (waiting): no hair-width advance + resync every tick.
                return tx < 0.0 || tz < 0.0 || t <= 2.0 * PREFIX_EPSILON ? 0.0 : t - PREFIX_EPSILON;
            }
        }
        return 1.0;
    }

    /** Fraction where {@code a0 -> a1} enters {@code [lo, lo + 16)}; 0 if it starts inside, -1 never. */
    private static double entry(double a0, double a1, int lo) {
        int hi = lo + 16;
        if (a0 >= lo && a0 < hi) {
            return 0.0;
        }
        double d = a1 - a0;
        double t = ((a0 < lo ? lo : hi) - a0) / d;
        return d == 0.0 || t < 0.0 || t > 1.0 ? -1.0 : t;
    }

    /** Next segment of round {@code i} crosses unloaded columns only. */
    private static boolean darkAhead(ServerLevel level, RoundBatch b, int i) {
        return columns(level, null, b.x[i], b.z[i], b.x[i] + b.vx[i], b.z[i] + b.vz[i]) == SOME_UNLOADED;
    }

    /**
     * Chunk columns crossed by {@code (x0,z0) -> (x1,z1)}. {@code terrain != null}: unloaded undecoded =>
     * {@link #UNDECODED}, requested.
     */
    private static int columns(ServerLevel level, @Nullable AsyncTerrainSource terrain, double x0, double z0,
                               double x1, double z1) {
        LongArrayList crossed = walk(x0, z0, x1, z1);
        int flags = 0;
        for (int k = 0, n = crossed.size(); k < n; k++) {
            long c = crossed.getLong(k);
            flags |= column(level, terrain, ChunkPos.getX(c), ChunkPos.getZ(c));
        }
        return flags;
    }

    /** Chunk columns (packed) crossed by {@code (x0,z0) -> (x1,z1)}, both at a corner tie, in order; scratch list. */
    private static LongArrayList walk(double x0, double z0, double x1, double z1) {
        LongArrayList out = WALK;
        out.clear();
        int cx = Mth.floor(x0) >> 4;
        int cz = Mth.floor(z0) >> 4;
        int ex = Mth.floor(x1) >> 4;
        int ez = Mth.floor(z1) >> 4;
        out.add(ChunkPos.asLong(cx, cz));
        double dx = x1 - x0;
        double dz = z1 - z0;
        int sx = dx > 0 ? 1 : -1;
        int sz = dz > 0 ? 1 : -1;
        double tMaxX = cx == ex ? Double.POSITIVE_INFINITY : (((sx > 0 ? cx + 1 : cx) << 4) - x0) / dx;
        double tMaxZ = cz == ez ? Double.POSITIVE_INFINITY : (((sz > 0 ? cz + 1 : cz) << 4) - z0) / dz;
        double tDx = Math.abs(16.0 / dx);
        double tDz = Math.abs(16.0 / dz);
        for (int left = Math.abs(ex - cx) + Math.abs(ez - cz); left > 0; left--) {
            if (tMaxX < tMaxZ) {
                cx += sx;
                tMaxX = cx == ex ? Double.POSITIVE_INFINITY : tMaxX + tDx;
            } else if (tMaxZ < tMaxX) {
                cz += sz;
                tMaxZ = cz == ez ? Double.POSITIVE_INFINITY : tMaxZ + tDz;
            } else {
                out.add(ChunkPos.asLong(cx + sx, cz));
                out.add(ChunkPos.asLong(cx, cz + sz));
                cx += sx;
                cz += sz;
                tMaxX = cx == ex ? Double.POSITIVE_INFINITY : tMaxX + tDx;
                tMaxZ = cz == ez ? Double.POSITIVE_INFINITY : tMaxZ + tDz;
                left--;
            }
            out.add(ChunkPos.asLong(cx, cz));
        }
        return out;
    }

    /** Some loaded column within {@link #ENTITY_REACH} of the segment's XZ box: an entity sweep can find something. */
    private static boolean loadedNear(ServerLevel level, Vec3 from, Vec3 to) {
        int x0 = Mth.floor(Math.min(from.x, to.x) - ENTITY_REACH) >> 4;
        int x1 = Mth.floor(Math.max(from.x, to.x) + ENTITY_REACH) >> 4;
        int z0 = Mth.floor(Math.min(from.z, to.z) - ENTITY_REACH) >> 4;
        int z1 = Mth.floor(Math.max(from.z, to.z) + ENTITY_REACH) >> 4;
        for (int cx = x0; cx <= x1; cx++) {
            for (int cz = z0; cz <= z1; cz++) {
                if (level.getChunkSource().getChunkNow(cx, cz) != null) {
                    return true;
                }
            }
        }
        return false;
    }

    private static int column(ServerLevel level, @Nullable AsyncTerrainSource terrain, int cx, int cz) {
        if (level.getChunkSource().getChunkNow(cx, cz) != null) {
            return SOME_LOADED;
        }
        return terrain != null && terrain.column(cx, cz) == null ? SOME_UNLOADED | UNDECODED : SOME_UNLOADED;
    }

    private static boolean loaded(ServerLevel level, double x, double z) {
        return level.getChunkSource().getChunkNow(Mth.floor(x) >> 4, Mth.floor(z) >> 4) != null;
    }

    /**
     * Queues on-disk terrain decodes along {@code from -> to} (XZ).
     * @return every unloaded column there decoded
     */
    public static boolean prefetch(ServerLevel level, Vec3 from, Vec3 to) {
        return (columns(level, AsyncTerrainSource.of(level), from.x, from.z, to.x, to.z) & UNDECODED) == 0;
    }

    /** Fluid at the voxel: 1 wet, 0 dry (unloaded without {@code terrain}: dry), -1 column decoding. */
    private static int fluid(ServerLevel level, @Nullable AsyncTerrainSource terrain, double x, double y, double z) {
        BlockPos pos = BlockPos.containing(x, y, z);
        if (level.isOutsideBuildHeight(pos)) {
            return 0;
        }
        LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk != null) {
            return chunk.getFluidState(pos).isEmpty() ? 0 : 1;
        }
        if (terrain == null) {
            return 0;
        }
        SectionSolidity[] column = terrain.column(pos.getX() >> 4, pos.getZ() >> 4);
        if (column == null) {
            return -1;
        }
        return column[(pos.getY() >> 4) - terrain.minSection()]
                .wet(SectionSolidity.index(pos.getX(), pos.getY(), pos.getZ())) ? 1 : 0;
    }

    /** Anyone within the audience range of the round, or holding a client copy of it. */
    private static boolean watched(ServerLevel level, RoundBatch b, int i) {
        for (ServerPlayer player : level.players()) {
            if (!(player instanceof FakePlayer) && near(player, b.x[i], b.z[i])) {
                return true;
            }
        }
        for (UUID id : b.viewers[i]) {
            if (level.getPlayerByUUID(id) instanceof ServerPlayer player && !(player instanceof FakePlayer)) {
                return true;
            }
        }
        return false;
    }

    private static boolean near(ServerPlayer player, double x, double z) {
        double r = ViewRange.blocks();
        return Ground.of(player.level()).horizontalSq(player.getX(), player.getZ(), x, z) <= r * r;
    }

    private static void defer(ServerLevel level, RoundBatch b, int i, boolean landed, Vec3 at, Vec3 velocity,
                              BlockPos block, Direction face, boolean announced) {
        Entity shooter = b.shooter[i] < 0 ? null : level.getEntity(b.shooter[i]);
        DeferredImpacts.get(level).add(ChunkPos.asLong(block.getX() >> 4, block.getZ() >> 4),
                new DeferredImpact(landed, b.preset[i].id(), at, velocity, block, face,
                        shooter == null ? null : shooter.getUUID(), b.faction[i], b.rest[i], b.burrow[i], announced));
    }

    /** Things kept outside the world that a blast would hit. */
    @FunctionalInterface
    public interface ImpactSite {
        /**
         * True: the round waits in place, its blast footprint loaded and ticking, until this is false or
         * {@link #PRELOAD_WAIT} ticks passed; an owed impact on its loaded chunk waits until this is false.
         * Server thread, each tick of the wait; {@code at} may be unloaded.
         */
        boolean holds(ServerLevel level, Vec3 at, float blast);
    }

    /** Mod construction. */
    public static void addImpactSite(ImpactSite site) {
        IMPACT_SITES.add(site);
    }

    /** An {@link ImpactSite} wants a blast at {@code at} to wait; asking makes it bring its things back. */
    public static boolean awaited(ServerLevel level, Vec3 at, float blast) {
        if (blast > 0.0f) {
            for (ImpactSite site : IMPACT_SITES) {
                if (site.holds(level, at, blast)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Impact on an unloaded column, blast >= {@code rounds.unloadedPreloadBlast}, or {@code wanted} by an
     * {@link ImpactSite}: blast footprint ticketed (async load), round waits in place, life refunded, <= {@link #PRELOAD_WAIT} ticks. @return waiting
     */
    private static boolean preload(ServerLevel level, RoundBatch b, int i, BlockPos hit, boolean wanted) {
        float blast = b.preset[i].blastSize();
        long key = b.key[i];
        if (!wanted && blast < RoundConfig.snapshot().preloadBlast() || PRELOAD_WAITED.addTo(key, 1) >= PRELOAD_WAIT) {
            PRELOAD_WAITED.remove(key);
            return false;
        }
        if (b.chunks[i].length == 0) {
            int r = Mth.ceil(blast);
            LongArrayList held = new LongArrayList();
            for (int cx = (hit.getX() - r) >> 4; cx <= (hit.getX() + r) >> 4; cx++) {
                for (int cz = (hit.getZ() - r) >> 4; cz <= (hit.getZ() + r) >> 4; cz++) {
                    held.add(ChunkPos.asLong(cx, cz));
                }
            }
            b.chunks[i] = held.toLongArray();
        }
        hold(level, b.chunks[i]);
        b.life[i]++;
        return true;
    }

    /** Below the preload size: blast FX + sound now; the owed detonation runs muted. @return sent */
    private static boolean announce(ServerLevel level, KineticPreset preset, Vec3 at, Vec3 velocity) {
        float blast = preset.blastSize();
        if (blast <= 0.0f) {
            return false;
        }
        if (SHAPED_CHARGE.equals(preset.warheadId())) {
            ExplosionCreator.composeEffectShaped(level, at.x, at.y, at.z, velocity);
        } else if (blast >= Warheads.STANDARD_BLAST_SIZE * 0.5f) {
            ExplosionCreator.composeEffectLarge(level, at.x, at.y, at.z);
        } else {
            ExplosionCreator.composeEffectSmall(level, at.x, at.y, at.z);
        }
        return true;
    }

    /** Owed impact, its chunk now loaded: impact event then warhead or landing, as a loaded-ground hit. */
    public static void applyDeferred(ServerLevel level, DeferredImpact d) {
        if (d.announced()) {
            FxMute.run(() -> applyOwed(level, d));
        } else {
            applyOwed(level, d);
        }
    }

    private static void applyOwed(ServerLevel level, DeferredImpact d) {
        KineticPreset preset = KineticPresets.get(d.preset());
        if (preset == null) {
            LOGGER.warn("Deferred impact of unknown round {} at {} dropped", d.preset(), d.at());
            return;
        }
        Entity shooter = d.shooter() == null ? null : level.getEntity(d.shooter());
        int fuse = d.fuse();
        float burrow = d.burrow();
        if (!d.landed()) {
            BlockHitResult hit = new BlockHitResult(d.at(), d.face(), d.block(), false);
            NeoForge.EVENT_BUS.post(new RoundImpactEvent(level, preset, hit, d.velocity()));
            if (preset.hasEffects(ImpactTrigger.BLOCK)) {
                ImpactEffects.fire(new ImpactContext(level, ImpactTrigger.BLOCK, preset, -1L, null, shooter,
                        d.faction(), d.at(), d.velocity(), hit, null, null, null, null));
            }
            if (preset.fuseDelay() <= 0 && preset.burrow() <= 0.0f) {
                Vec3 v = d.velocity();
                Vec3 angle = v.lengthSqr() < 1.0e-8 ? new Vec3(0.0, -1.0, 0.0) : v.normalize();
                if (preset.hasEffects(ImpactTrigger.END)) {
                    ImpactEffects.fire(new ImpactContext(level, ImpactTrigger.END, preset, -1L, null, shooter,
                            d.faction(), d.at(), v, null, null, null, null, RoundEnd.BLOCK));
                }
                Warheads.get(preset.warheadId()).detonate(
                        new RoundCarrier(level, preset, angle, shooter, d.faction()), d.at());
                return;
            }
            fuse = preset.fuseDelay();
            burrow = preset.burrow();
        }
        RoundBatch b = batch(level);
        int i = b.add(nextKey(), preset, d.at().x, d.at().y, d.at().z, 0.0, 0.0, 0.0,
                shooter == null ? -1 : shooter.getId(), d.faction(), 1.0f, 0, NO_SEQ, 0.0f);
        b.rest[i] = fuse;
        b.burrow[i] = burrow;
        RoundNetwork.sync(level, b, i);
    }

    private static void end(ServerLevel level, RoundBatch b, int i, RoundEnd reason) {
        end(level, b, i, new Vec3(b.x[i], b.y[i], b.z[i]), reason, reason == RoundEnd.DEFERRED);
    }

    private static void end(ServerLevel level, RoundBatch b, int i, Vec3 at, RoundEnd reason) {
        end(level, b, i, at, reason, false);
    }

    /**
     * Removes round {@code i}, then its END effects: none if {@code owed} (a {@link DeferredImpact} ends it) or
     * {@code at} unloaded (an effect there loads the chunk on the tick thread).
     */
    private static void end(ServerLevel level, RoundBatch b, int i, Vec3 at, RoundEnd reason, boolean owed) {
        if (b.parked != null) {
            b.parked.remove(b.key[i]);
        }
        PRELOAD_WAITED.remove(b.key[i]);
        RoundNetwork.ended(level, b, i, at, reason);
        KineticPreset preset = b.preset[i];
        if (owed || !preset.hasEffects(ImpactTrigger.END) || !loaded(level, at.x, at.z)) {
            b.remove(i);
            return;
        }
        ImpactContext ctx = new ImpactContext(level, ImpactTrigger.END, preset, b.key[i], null,
                b.shooter[i] < 0 ? null : level.getEntity(b.shooter[i]), b.faction[i], at,
                new Vec3(b.vx[i], b.vy[i], b.vz[i]), null, null, null, null, reason);
        b.remove(i);
        ImpactEffects.fire(ctx);
    }

    private static void detonate(ServerLevel level, RoundBatch b, int i, Vec3 at, @Nullable Entity shooter,
                                 RoundEnd reason) {
        KineticPreset preset = b.preset[i];
        Vec3 v = new Vec3(b.vx[i], b.vy[i], b.vz[i]);
        Vec3 angle = v.lengthSqr() < 1.0e-8 ? new Vec3(0.0, -1.0, 0.0) : v.normalize();
        UUID faction = b.faction[i];
        end(level, b, i, at, reason);
        Warheads.get(preset.warheadId()).detonate(new RoundCarrier(level, preset, angle, shooter, faction), at);
    }

    /**
     * Entity striker ({@link RocketEntity}) vs a {@link BlastTarget} another region owns: strike on its owner, {@code answer}
     * on the striker's owner. @return false: caller owns the target, {@link #strike} inline
     */
    static boolean strikeAway(ServerLevel level, KineticPreset preset, Entity projectile, Object key, EntityHit eh,
                              Vec3 from, Vec3 segmentEnd, Vec3 velocity, @Nullable Entity shooter,
                              @Nullable UUID faction, java.util.function.Consumer<ProjectileStrikeEvent> answer) {
        if (!(eh.entity instanceof BlastTarget) || !HitRouter.foreign(level, eh.entity)) {
            return false;
        }
        return StrikeRelay.start(level, eh.entity,
                () -> strike(level, preset, projectile, key, eh, from, segmentEnd, velocity, shooter, faction, 1.0f,
                        false, false),
                reply -> {
                    if (!HitRouter.defer(level, projectile, () -> answer.accept(reply))) {
                        answer.accept(reply);
                    }
                });
    }

    /** Answers that end the round at the hit. @return true: ended, index {@code i} is gone */
    private static boolean finish(ServerLevel level, RoundBatch b, int i, KineticPreset preset, EntityHit eh,
                                  ProjectileStrikeEvent strike, @Nullable Entity shooter) {
        ProjectileStrikeEvent.Outcome outcome = strike.outcome();
        if (outcome == ProjectileStrikeEvent.Outcome.DUD) {
            end(level, b, i, eh.at, RoundEnd.DUD);
            return true;
        }
        if (outcome == ProjectileStrikeEvent.Outcome.PROCEED && preset.detonateOnEntity()) {
            detonate(level, b, i, strike.detonation() != null ? strike.detonation() : eh.at, shooter, RoundEnd.ENTITY);
            return true;
        }
        if (outcome == ProjectileStrikeEvent.Outcome.STOP) {
            if (preset.detonateOnEntity() && !preset.postPen()) {
                detonate(level, b, i, strike.detonation() != null ? strike.detonation() : eh.at, shooter,
                        RoundEnd.ENTITY);
            } else {
                end(level, b, i, eh.at, RoundEnd.ENTITY);
            }
            return true;
        }
        if (outcome == ProjectileStrikeEvent.Outcome.THROUGH && preset.postPen()) {
            Vec3 out = strike.through();
            b.vx[i] = out.x;
            b.vy[i] = out.y;
            b.vz[i] = out.z;
            detonate(level, b, i, strike.detonation() != null ? strike.detonation()
                    : eh.at.add(out.normalize().scale(POST_PEN_DEPTH)), shooter, RoundEnd.ENTITY);
            return true;
        }
        return false;
    }

    /**
     * Strike on a {@link BlastTarget} another region owns: round stays out of {@link #step} until the owner's answer
     * arrives ({@link #resume}); <= {@link StrikeRelay#PARK_TICKS} else lost at the hit point.
     * @return false: caller owns the target, strike inline
     */
    private static boolean park(ServerLevel level, RoundBatch b, int i, EntityHit eh, Vec3 from, Vec3 end,
                                Vec3 velocity, @Nullable Entity shooter) {
        if (!(eh.entity instanceof BlastTarget) || !HitRouter.foreign(level, eh.entity)) {
            return false;
        }
        long key = b.key[i];
        KineticPreset preset = b.preset[i];
        UUID faction = b.faction[i];
        float scale = b.damageScale[i];
        boolean canRicochet = b.ricochets[i] < Ricochet.MAX;
        boolean tumbling = b.ricochets[i] > 0;
        if (b.parked == null) {
            b.parked = new HashMap<>();
        }
        b.parked.put(key, new RoundBatch.Parked(eh, level.getGameTime() + StrikeRelay.PARK_TICKS));
        boolean routed = StrikeRelay.start(level, eh.entity,
                () -> strike(level, preset, null, key, eh, from, end, velocity, shooter, faction, scale, canRicochet,
                        tumbling),
                answer -> answers(level).post(() -> resume(level, key, eh, velocity, answer)));
        if (!routed) {
            b.parked.remove(key);
        }
        return routed;
    }

    /** World thread: the owner's answer for the round parked on {@code key}; null = target removed, round flies on. */
    private static void resume(ServerLevel level, long key, EntityHit eh, Vec3 velocity,
                               @Nullable ProjectileStrikeEvent answer) {
        RoundBatch b = batch(level);
        if (b.parked == null || b.parked.remove(key) == null) {
            return;
        }
        int i = b.indexOf(key);
        if (i < 0 || answer == null) {
            return;
        }
        KineticPreset preset = b.preset[i];
        Entity shooter = b.shooter[i] < 0 ? null : level.getEntity(b.shooter[i]);
        if (finish(level, b, i, preset, eh, answer, shooter)) {
            return;
        }
        StrikeRelay.Next next = StrikeRelay.next(answer, eh.at, velocity);
        b.x[i] = next.at().x;
        b.y[i] = next.at().y;
        b.z[i] = next.at().z;
        b.vx[i] = next.velocity().x;
        b.vy[i] = next.velocity().y;
        b.vz[i] = next.velocity().z;
        b.lead[i] = 0.0f;
        b.passing[i] = eh.entity.getId();
        if (next.glance()) {
            b.ricochets[i]++;
            RoundNetwork.ricocheted(level, b, i, eh.at, next.normal(), RoundSurface.ENTITY, 0L);
            if (preset.hasEffects(ImpactTrigger.RICOCHET)) {
                ImpactEffects.fire(new ImpactContext(level, ImpactTrigger.RICOCHET, preset, key, null, shooter,
                        b.faction[i], eh.at, next.velocity(), null, eh.entity, eh.parts, null, null));
                if (b.indexOf(key) < 0) {
                    return;
                }
            }
        }
        RoundNetwork.sync(level, b, i);
    }

    private static boolean kinetic(KineticPreset preset) {
        return INERT.equals(preset.warheadId()) && preset.payload() == null;
    }

    /** Plate charged with the hit. @return velocity behind it; null = stopped, or a warhead that goes off on it */
    @Nullable
    static Vec3 throughShield(ServerLevel level, KineticPreset preset, Shields.Struck shield, Vec3 velocity,
                              boolean tumbling, long seed) {
        double speed = velocity.length();
        double capacity = kinetic(preset) ? BlockPen.capacity(preset.blockPen() * (tumbling ? Ricochet.TUMBLE_PEN
                : 1.0f), preset.muzzleSpeed(), speed) : 0.0;
        double spent = capacity <= 0.0 ? 1.0 : Math.min(1.0, shield.cost() / capacity);
        Vec3 out = spent >= 1.0 ? null : BlockPen.deflect(velocity.scale(1.0 / speed), spent * BlockPen.MAX_DEFLECTION,
                seed).scale(speed * Math.sqrt(1.0 - spent));
        Shields.struck(level, shield, Math.min(shield.cost(), capacity),
                (out == null ? velocity : velocity.subtract(out)).scale(preset.mass() * 20.0));
        return out;
    }

    private static void expireParked(ServerLevel level, RoundBatch b) {
        long now = level.getGameTime();
        for (Map.Entry<Long, RoundBatch.Parked> e : new ArrayList<>(b.parked.entrySet())) {
            if (e.getValue().deadline() < now) {
                b.parked.remove(e.getKey());
                int i = b.indexOf(e.getKey());
                if (i >= 0) {
                    end(level, b, i, e.getValue().hit().at, RoundEnd.ENTITY);
                }
            }
        }
    }

    /** Strike event, then the direct hit when it proceeds; the preset's pierce rides on the source. Armour listeners mutate a {@link BlastTarget}: on its owner, see {@link #park} / {@link StrikeRelay}. */
    static ProjectileStrikeEvent strike(ServerLevel level, KineticPreset preset, @Nullable Entity projectile,
                                        Object key, EntityHit eh, Vec3 from, Vec3 segmentEnd, Vec3 velocity,
                                        @Nullable Entity shooter, @Nullable UUID faction, float damageScale,
                                        boolean canRicochet, boolean tumbling) {
        Threat threat = threat(preset, velocity);
        if (tumbling) {
            threat = threat.withPenetration(threat.penetrationMm() * Ricochet.TUMBLE_PEN);
        }
        ImpactContext ctx = null;
        List<ImpactEffect> effects = List.of();
        if (preset.hasEffects(ImpactTrigger.HIT)) {
            ctx = new ImpactContext(level, ImpactTrigger.HIT, preset, key, projectile, shooter, faction, eh.at, velocity,
                    null, eh.entity, eh.parts, null, null);
            effects = ImpactEffects.roll(preset, ImpactTrigger.HIT, level.random);
            for (ImpactEffect e : effects) {
                threat = e.threat(ctx, threat);
            }
        }
        ProjectileStrikeEvent event = new ProjectileStrikeEvent(projectile, key, eh.entity, eh.at, velocity, threat,
                eh.parts).withShooter(shooter).withPenExponent(preset.penExponent());
        ProjectileStrikeEvent strike = NeoForge.EVENT_BUS.post(canRicochet ? event.allowRicochet() : event);
        ProjectileStrikeEvent.Outcome answer = strike.outcome();
        if (answer != ProjectileStrikeEvent.Outcome.PROCEED && answer != ProjectileStrikeEvent.Outcome.STOP
                && answer != ProjectileStrikeEvent.Outcome.THROUGH) {
            return strike;
        }
        RoundDamageSource source = source(level, preset, projectile, shooter, faction,
                jetOwned(preset, eh.entity) ? threat.withPenetration(0.0f) : threat, from, velocity, key,
                segmentEnd, eh.when, eh.parts);
        float damage = impactDamage(preset, velocity) * damageScale;
        // passesThroughEntities: already flies on untouched.
        if (answer == ProjectileStrikeEvent.Outcome.PROCEED && preset.detonateOnEntity() && !Double.isNaN(eh.depth)
                && preset.blockPen() > 0.0f && kinetic(preset)) {
            LivingEntity living = eh.entity instanceof LivingEntity l ? l : null;
            Vec3 out = BodyPen.through(preset, living, eh.depth, eh.crossed, source,
                    living == null ? damage : damage * headshotFactor(preset, living, eh), velocity, tumbling,
                    (long) key.hashCode() << 32 ^ eh.entity.getId());
            if (out != null) {
                strike.through(out);
            }
        }
        if (eh.entity instanceof ServerPlayer victim && (preset.detonateOnEntity() || answer == ProjectileStrikeEvent.Outcome.STOP)) {
            Vec3 left = strike.outcome() == ProjectileStrikeEvent.Outcome.THROUGH && strike.through() != null
                    ? velocity.subtract(strike.through()) : velocity;
            Vec3 impulse = left.scale(preset.mass() * 20.0);
            HitRouter.apply(level, victim, () -> BodyImpulses.hit(victim, eh.at, impulse));
        }
        ImpactContext hit = ctx;
        List<ImpactEffect> rolled = effects;
        if (HitRouter.foreign(level, eh.entity)) {
            HitRouter.defer(level, eh.entity, () -> hurt(preset, eh, source, damage, velocity, rolled, hit));
        } else {
            hurt(preset, eh, source, damage, velocity, rolled, hit);
        }
        return strike;
    }

    /** One hit per round: i-frames from anything else must not swallow it (MG streams). Runs on the target's owner. */
    private static void hurt(KineticPreset preset, EntityHit eh, RoundDamageSource source, float damage, Vec3 velocity,
                             List<ImpactEffect> effects, @Nullable ImpactContext ctx) {
        if (eh.entity instanceof LivingEntity living) {
            Vec3 before = living.getDeltaMovement();
            WFDamage.hurtIgnoringIFrames(living, source, damage * headshotFactor(preset, living, eh));
            Vec3 pushed = living.getDeltaMovement().subtract(before);
            living.setDeltaMovement(before.add(pushed.scale(knockbackScale(preset, velocity))));
        } else {
            eh.entity.hurt(source, damage);
        }
        for (ImpactEffect e : effects) {
            e.apply(ctx);
        }
    }

    /** Warhead jet / EFP resolves a {@link BlastTarget}'s armour from the detonation point: the direct hit carries no penetration. */
    private static boolean jetOwned(KineticPreset preset, Entity target) {
        BlastPayload payload = preset.payload();
        return target instanceof BlastTarget && payload != null && (payload.jet() != null || payload.efp() != null);
    }

    /** The damage source of a direct hit, as {@link #strike} builds it; {@code when} {@link RoundDamageSource#LIVE} = unrewound. */
    public static RoundDamageSource source(ServerLevel level, KineticPreset preset, @Nullable Entity projectile,
                                           @Nullable Entity shooter, Threat threat, Vec3 from, Vec3 velocity,
                                           Object key, Vec3 segmentEnd, long when, @Nullable List<HitboxPart> parts) {
        return source(level, preset, projectile, shooter, null, threat, from, velocity, key, segmentEnd, when, parts);
    }

    /** {@code faction}: the round's side, readable through {@link com.wf.wflib.damage.api.Attribution#faction}. */
    public static RoundDamageSource source(ServerLevel level, KineticPreset preset, @Nullable Entity projectile,
                                           @Nullable Entity shooter, @Nullable UUID faction, Threat threat, Vec3 from,
                                           Vec3 velocity, Object key, Vec3 segmentEnd, long when,
                                           @Nullable List<HitboxPart> parts) {
        return new RoundDamageSource(damageType(level), projectile, shooter, threat, from, velocity, key, segmentEnd,
                when, parts, preset.pierceDT(), preset.pierceDR(), faction);
    }

    /**
     * {@code rounds.headshots} off / claimed body (its owner scales by part) => 1; part => HEAD; no part => eye height
     * +- 0.25 at the swept tick.
     */
    static float headshotFactor(KineticPreset preset, LivingEntity victim, EntityHit eh) {
        if (!RoundConfig.snapshot().headshots() || ArmorSystem.active() && ArmorResolution.resolutionClaimed(victim)) {
            return 1.0f;
        }
        if (eh.parts != null) {
            return eh.parts.get(0) == HitboxPart.HEAD ? preset.headshot() : 1.0f;
        }
        double fromEye = eh.at.y - eh.feetY - victim.getEyeHeight();
        return Math.abs(fromEye) < HEAD_HALF_HEIGHT ? preset.headshot() : 1.0f;
    }

    /**
     * Drill: each unclaimed block with {@link PenTable} resistance <= the preset's costs one penetration and is
     * destroyed.
     */
    private static boolean drill(ServerLevel level, RoundBatch b, int i, BlockHitResult hit,
                                 @Nullable Entity shooter) {
        if (b.pen[i] <= 0) {
            return false;
        }
        BlockPos pos = hit.getBlockPos();
        BlockState state = level.getBlockState(pos);
        if (state.isAir() || PenTable.resistance(state) > b.preset[i].penetrationResistance()
                || BlockDamage.isProtected(level, pos, shooter)) {
            return false;
        }
        b.pen[i]--;
        level.destroyBlock(pos, false);
        return true;
    }

    static boolean fuseTripped(ServerLevel level, KineticPreset preset, Vec3 at, Vec3 v, Predicate<Entity> canHit) {
        return fuseTripped(level, null, preset, at, v, canHit);
    }

    /** Airburst over unloaded ground reads {@code terrain}; a column still decoding does not trip. */
    private static boolean fuseTripped(ServerLevel level, @Nullable AsyncTerrainSource terrain, KineticPreset preset,
                                       Vec3 at, Vec3 v, Predicate<Entity> canHit) {
        double proximity = preset.proximityRadius();
        if (proximity > 0.0) {
            Ground ground = Ground.of(level);
            for (AABB area : ground.areas(new AABB(at, at).inflate(proximity))) {
                for (Entity e : level.getEntities((Entity) null, area, canHit)) {
                    if (ground.distanceSq(at, e.position()) <= proximity * proximity) {
                        return true;
                    }
                }
            }
        }
        double airburst = preset.airburstHeight();
        if (airburst > 0.0 && v.y < 0.0) {
            Vec3 down = at.subtract(0.0, airburst + v.length(), 0.0);
            if (level.hasChunk(SectionPos.posToSectionCoord(at.x), SectionPos.posToSectionCoord(at.z))) {
                BlockHitResult below = level.clip(new ClipContext(at, down, ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, CollisionContext.empty()));
                return below.getType() == HitResult.Type.BLOCK || clipExtra(level, at, down) != null;
            }
            if (terrain != null) {
                BlockHitResult below = clip(level, terrain, at, down);
                return below != PENDING_HIT && below.getType() == HitResult.Type.BLOCK;
            }
        }
        return false;
    }

    /**
     * Entities on {@code from -> to}, nearest first. Shaped entities by their {@link PreciseHitbox}; living by AHF
     * ({@link #hitLiving}); the rest AABB + 0.3. {@code when != LIVE}: living, riding nothing, with an AHF snapshot
     * at {@code when} => as broadcast then (history broadphase); everything else live, stamped {@code LIVE}.
     */
    static List<EntityHit> entityHits(ServerLevel level, Vec3 from, Vec3 to, Predicate<Entity> canHit, long when) {
        List<EntityHit> out = null;
        boolean rewound = when != RoundDamageSource.LIVE;
        if (rewound) {
            EntityHistory.candidates(level, when, from, to, PICK_INFLATE, CANDIDATES);
            try {
                for (int k = 0, n = CANDIDATES.size(); k < n; k++) {
                    LivingEntity e = CANDIDATES.get(k);
                    if (rewindable(e) && canHit.test(e)) {
                        out = add(out, hitLiving(e, from, to, EntityHistory.snapshot(e, when), when));
                    }
                }
            } finally {
                CANDIDATES.clear();
            }
        }
        for (Entity e : level.getEntities((Entity) null, new AABB(from, to).inflate(1.0), canHit)) {
            if (e instanceof PreciseHitbox shape) {
                Vec3 at = shape.clip(from, to);
                out = add(out, at == null ? null : new EntityHit(e, at, from, null, e.getY(), RoundDamageSource.LIVE));
            } else if (e instanceof LivingEntity living) {
                if (!rewound || !rewindable(living) || !EntityHistory.has(living, when)) {
                    out = add(out, hitLiving(living, from, to, null, RoundDamageSource.LIVE));
                }
            } else {
                out = add(out, boxHit(e, e.getBoundingBox(), from, to, e.getY(), RoundDamageSource.LIVE));
            }
        }
        if (out == null) {
            return List.of();
        }
        if (out.size() > 1) {
            out.sort(NEAREST);
        }
        return out;
    }

    /** {@link RoundNearMissEvent} for every player (not {@code struck}, not the shooter's vehicle) the segment passes. */
    private static void nearMiss(ServerLevel level, KineticPreset preset, @Nullable Entity shooterRoot, Vec3 from,
                                 Vec3 to, Vec3 velocity, @Nullable List<Entity> struck) {
        List<ServerPlayer> players = level.players();
        double r = RoundConfig.snapshot().nearMissRadius();
        double lx = Math.min(from.x, to.x) - r, hx = Math.max(from.x, to.x) + r;
        double ly = Math.min(from.y, to.y) - r, hy = Math.max(from.y, to.y) + r;
        double lz = Math.min(from.z, to.z) - r, hz = Math.max(from.z, to.z) + r;
        Vec3 d = to.subtract(from);
        double len2 = d.lengthSqr();
        for (int i = 0, n = players.size(); i < n; i++) {
            ServerPlayer p = players.get(i);
            Vec3 eye = p.getEyePosition();
            if (eye.x < lx || eye.x > hx || eye.y < ly || eye.y > hy || eye.z < lz || eye.z > hz) {
                continue;
            }
            double t = len2 == 0.0 ? 0.0 : eye.subtract(from).dot(d) / len2;
            if (t < 0.0 || t > 1.0 || !p.isAlive() || p.isSpectator() || struck != null && struck.contains(p)
                    || shooterRoot != null && p.getRootVehicle() == shooterRoot) {
                continue;
            }
            double distance = eye.distanceTo(from.add(d.scale(t)));
            if (distance <= r) {
                NeoForge.EVENT_BUS.post(new RoundNearMissEvent(level, p, preset, distance, velocity));
            }
        }
    }

    /** Vehicle passengers: rewind 0 (the hull is live). */
    private static boolean rewindable(LivingEntity e) {
        return !(e instanceof PreciseHitbox) && !e.isPassenger();
    }

    private static List<EntityHit> add(@Nullable List<EntityHit> out, @Nullable EntityHit hit) {
        if (hit == null) {
            return out;
        }
        if (out == null) {
            out = new ArrayList<>(2);
        }
        out.add(hit);
        return out;
    }

    /**
     * AHF segment classification against {@code s} (null = live): parts, entry point. No part: a player whose rig AHF
     * used => miss (rig is the authority, PRECISE gap rule included); else AABB + 0.3 without parts (wide mobs, lying
     * bodies). Segment clear of registration box and AABB, both + 0.3 => miss before AHF.
     */
    @Nullable
    private static EntityHit hitLiving(LivingEntity e, Vec3 from, Vec3 to, @Nullable Snapshot s, long when) {
        AABB box = s != null ? s.box() : e.getBoundingBox();
        if (!EntityHistory.segmentHits(box, PICK_INFLATE, from, to) && !EntityHistory.segmentHits(
                s != null ? s.envelope() : HitRegistration.registrationBox(e, box), PICK_INFLATE, from, to)) {
            return null;
        }
        List<RayHit> rays;
        if (AhfConfig.penetrationEnabled()) {
            rays = s != null ? HitboxApi.classifyRayPierced(e, from, to, s) : HitboxApi.classifyRayPierced(e, from, to);
        } else {
            RayHit r = s != null ? HitboxApi.classifyRay(e, from, to, s) : HitboxApi.classifyRay(e, from, to);
            rays = r == null ? List.of() : List.of(r);
        }
        double feetY = s != null ? s.pos().y : e.getY();
        if (!rays.isEmpty()) {
            HitboxPart[] parts = new HitboxPart[rays.size()];
            for (int k = 0; k < parts.length; k++) {
                parts[k] = rays.get(k).part();
            }
            Vec3 at = rays.get(0).point(from, to);
            // Rig as classifyRay picked it: snapshot's, else live for players only.
            HumanoidRig.LocalRig rig = s != null ? s.rig()
                    : e instanceof Player && AhfConfig.riggedLimbBoxes() && HitboxApi.rigUsable(e)
                    ? RigCache.resolve(e) : null;
            if (rig == null) {
                return new EntityHit(e, at, from, List.of(parts), feetY, when,
                        BodyPen.boxDepth(box, at, to.subtract(from)), List.of(parts));
            }
            List<HitboxPart> crossed = new ArrayList<>(4);
            double depth = BodyPen.rigDepth(rig, s != null ? s.pos() : e.position(),
                    s != null ? s.bodyYaw() : e.yBodyRot, at, to.subtract(from), crossed);
            return new EntityHit(e, at, from, List.of(parts), feetY, when, depth, crossed);
        }
        boolean rig = s != null ? s.rig() != null : AhfConfig.riggedLimbBoxes() && HitboxApi.rigUsable(e);
        if (e instanceof Player && rig) {
            return null;
        }
        return boxHit(e, box, from, to, feetY, when);
    }

    /** Live {@link #hitLiving} for blast rays (fragments, jets); null = miss. */
    @Nullable
    public static LiveHit hitLive(LivingEntity e, Vec3 from, Vec3 to) {
        EntityHit h = hitLiving(e, from, to, null, RoundDamageSource.LIVE);
        return h == null ? null : new LiveHit(h.at, h.parts == null ? null : h.parts.get(0));
    }

    /** @param part first AHF part; null = box fallback (no part) */
    public record LiveHit(Vec3 at, @Nullable HitboxPart part) {
    }

    @Nullable
    private static EntityHit boxHit(Entity e, AABB bounds, Vec3 from, Vec3 to, double feetY, long when) {
        AABB box = bounds.inflate(PICK_INFLATE);
        Vec3 at = box.contains(from) ? from : box.clip(from, to).orElse(null);
        return at == null ? null : new EntityHit(e, at, from, null, feetY, when,
                BodyPen.boxDepth(bounds, at, to.subtract(from)), null);
    }

    /** {@code Level.clip} (collider shapes, no fluid) reading loaded chunks only; unloaded = air. */
    public static BlockHitResult clipLoaded(ServerLevel level, Vec3 from, Vec3 to) {
        return clip(level, null, from, to);
    }

    /** {@code Level.clip} without its fluid pass, never loading a chunk; unloaded = air. Any thread that may read the level. */
    public static BlockHitResult clipLoaded(ServerLevel level, ClipContext ctx) {
        return clipHost(level, null, ctx);
    }

    /**
     * {@link #clipLoaded(ServerLevel, Vec3, Vec3)}, unloaded voxels from {@code terrain} (solid = unit cube, partial =
     * its state's collision shape); {@link #PENDING_HIT} on a column still decoding.
     */
    private static BlockHitResult clip(ServerLevel level, @Nullable AsyncTerrainSource terrain, Vec3 from, Vec3 to) {
        BlockHitResult host = clipHost(level, terrain, from, to);
        if (host == PENDING_HIT) {
            return host;
        }
        BlockHitResult extra = clipExtra(level, from, host.getType() == HitResult.Type.MISS ? to : host.getLocation());
        return extra == null ? host : extra;
    }

    /** Nearest {@link RoundTerrain} hit; each provider sees the segment cut at the best so far. */
    @Nullable
    private static RoundTerrain.Hit clipExtra(ServerLevel level, Vec3 from, Vec3 to) {
        RoundTerrain.Hit best = null;
        for (RoundTerrain provider : RoundTerrain.PROVIDERS.values()) {
            RoundTerrain.Hit hit = provider.clip(level, from, best == null ? to : best.getLocation());
            if (hit != null) {
                best = hit;
            }
        }
        return best;
    }

    private static BlockHitResult clipHost(ServerLevel level, @Nullable AsyncTerrainSource terrain, Vec3 from, Vec3 to) {
        return clipHost(level, terrain, new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                CollisionContext.empty()));
    }

    private static BlockHitResult clipHost(ServerLevel level, @Nullable AsyncTerrainSource terrain, ClipContext ctx) {
        DiskCursor disk = terrain == null ? null : new DiskCursor(terrain, level.getSectionsCount());
        return BlockGetter.traverseBlocks(ctx.getFrom(), ctx.getTo(), ctx, (c, pos) -> {
            LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk == null) {
                return disk == null ? null : disk.clip(c.getFrom(), c.getTo(), pos);
            }
            BlockState state = chunk.getBlockState(pos);
            return level.clipWithInteractionOverride(c.getFrom(), c.getTo(), pos, c.getBlockShape(state, level, pos),
                    state);
        }, c -> {
            Vec3 d = c.getFrom().subtract(c.getTo());
            return BlockHitResult.miss(c.getTo(), Direction.getNearest(d.x, d.y, d.z), BlockPos.containing(c.getTo()));
        });
    }

    /** One clip's walk over decoded columns; last column cached. */
    private static final class DiskCursor {
        private final AsyncTerrainSource terrain;
        private final int sections;
        private long chunk = Long.MAX_VALUE;
        private SectionSolidity[] column;

        DiskCursor(AsyncTerrainSource terrain, int sections) {
            this.terrain = terrain;
            this.sections = sections;
        }

        @Nullable
        BlockHitResult clip(Vec3 from, Vec3 to, BlockPos pos) {
            int slot = (pos.getY() >> 4) - terrain.minSection();
            if (slot < 0 || slot >= sections) {
                return null;
            }
            long key = ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4);
            if (key != chunk || column == null) {
                column = terrain.column(pos.getX() >> 4, pos.getZ() >> 4);
                chunk = key;
                if (column == null) {
                    return PENDING_HIT;
                }
            }
            SectionSolidity section = column[slot];
            int index = SectionSolidity.index(pos.getX(), pos.getY(), pos.getZ());
            if (section.solid(index)) {
                return Shapes.block().clip(from, to, pos);
            }
            BlockState partial = section.partial(index);
            return partial == null ? null
                    : partial.getCollisionShape(EmptyBlockGetter.INSTANCE, pos).clip(from, to, pos);
        }
    }

    public static Threat threat(KineticPreset preset) {
        return threat(preset, kind(preset), preset.armorPenetrationMm());
    }

    /**
     * {@link #threat(KineticPreset)} at impact: kinetic pen x {@code (|v| / muzzleSpeed)^penExponent}; shaped charge,
     * HE and motors unscaled. {@code blockPen} keeps {@code v^2}.
     */
    public static Threat threat(KineticPreset preset, Vec3 velocity) {
        ThreatKind kind = kind(preset);
        float pen = preset.armorPenetrationMm();
        if (pen > 0.0f && preset.motorAccel() <= 0.0f && preset.muzzleSpeed() > 0.0f
                && (kind == ThreatKind.KINETIC || kind == ThreatKind.SMALL_ARMS)) {
            double ratio = velocity.length() / preset.muzzleSpeed();
            float exp = preset.penExponent();
            pen = (float) (pen * (exp == 2.0f ? ratio * ratio : Math.pow(ratio, exp)));
        }
        return threat(preset, kind, pen);
    }

    private static Threat threat(KineticPreset preset, ThreatKind kind, float pen) {
        float ricochet = Float.isNaN(preset.ricochetDeg()) ? kind.ricochetDeg : preset.ricochetDeg();
        float slope = Float.isNaN(preset.slopeExp()) ? kind.slopeExp : preset.slopeExp();
        float overmatch = Float.isNaN(preset.overmatchTD()) ? kind.overmatchTD : preset.overmatchTD();
        return new Threat(kind, preset.caliberMm(), pen, 1.0f, ricochet, slope, overmatch, preset.fillerKg(),
                preset.core());
    }

    private static ThreatKind kind(KineticPreset preset) {
        if (preset.threatKind() != null) {
            return preset.threatKind();
        }
        if (SHAPED_CHARGE.equals(preset.warheadId())) {
            return ThreatKind.HEAT;
        }
        if (preset.armorPenetrationMm() > 0.0f || INERT.equals(preset.warheadId())) {
            return ThreatKind.KINETIC;
        }
        return ThreatKind.HE;
    }

    /** Momentum (kg*m/s) at which a hit gets full vanilla knockback; ~.50 BMG. */
    private static final double FULL_KNOCKBACK_MOMENTUM = 30.0;

    /** Fraction of vanilla knockback a hit keeps: {@code mass*speed / FULL_KNOCKBACK_MOMENTUM}, capped at 1. */
    static double knockbackScale(KineticPreset preset, Vec3 velocity) {
        return Math.min(1.0, preset.mass() * velocity.length() * 20.0 / FULL_KNOCKBACK_MOMENTUM);
    }

    /** Before the launch's damage scale. {@code velocity} blocks/tick. */
    public static float impactDamage(KineticPreset preset, Vec3 velocity) {
        if (preset.damagePerKJ() > 0.0f) {
            double mps2 = velocity.lengthSqr() * 400.0;
            return (float) (0.5 * preset.mass() * mps2 / 1000.0 * preset.damagePerKJ());
        }
        return preset.impactDamage() > 0.0f ? preset.impactDamage()
                : (float) (0.5 * preset.mass() * velocity.lengthSqr() * ENERGY_TO_DAMAGE);
    }

    private static Holder<DamageType> damageType(ServerLevel level) {
        return level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(DamageClass.PHYSICAL.type);
    }

    /**
     * Entity hit carrying the exact point (vanilla's result stores the entity origin for projectile sweeps), AHF
     * parts, the victim's feet height at the swept tick (eye-band fallback), and that tick ({@code LIVE} = live).
     */
    static final class EntityHit extends EntityHitResult {
        final Entity entity;
        final Vec3 at;
        @Nullable
        final List<HitboxPart> parts;
        final double feetY;
        final long when;
        final double distanceSq;
        /** Metres of body ahead of {@link #at} ({@link BodyPen}); NaN = not ours to pierce. */
        final double depth;
        /** Parts on that path, entry order; null = whole-body armour. */
        @Nullable
        final List<HitboxPart> crossed;

        EntityHit(Entity entity, Vec3 at, Vec3 from, @Nullable List<HitboxPart> parts, double feetY, long when) {
            this(entity, at, from, parts, feetY, when, Double.NaN, null);
        }

        EntityHit(Entity entity, Vec3 at, Vec3 from, @Nullable List<HitboxPart> parts, double feetY, long when,
                  double depth, @Nullable List<HitboxPart> crossed) {
            super(entity, at);
            this.entity = entity;
            this.at = at;
            this.parts = parts;
            this.feetY = feetY;
            this.when = when;
            this.distanceSq = from.distanceToSqr(at);
            this.depth = depth;
            this.crossed = crossed;
        }
    }

    /** Players who should draw a round at {@code (x, z)}. */
    static List<ServerPlayer> audience(ServerLevel level, KineticPreset preset, double x, double z) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer player : level.players()) {
            if (preset.loadsChunks() || near(player, x, z)) {
                out.add(player);
            }
        }
        return out;
    }

    static void send(ServerPlayer player, CustomPacketPayload payload) {
        PacketDistributor.sendToPlayer(player, payload);
    }

    /** Blast rim damage on one block; {@code fraction} of its toughness. @return destroyed */
    public static boolean blastBlock(ServerLevel level, BlockPos pos, float fraction, @Nullable Entity source) {
        return BlockDamage.blast(level, pos, fraction, source);
    }
}
