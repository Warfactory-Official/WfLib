package com.wf.wflib.mist.spray;

import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.NeoForge;
import com.wf.wflib.fire.api.FireLingeringEntity;
import com.wf.wflib.fire.api.event.FireContactEvent;
import com.wf.wflib.fire.api.event.FireDouseEvent;
import com.wf.wflib.fire.api.FireType;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.compat.api.WarforgeCompat;
import com.wf.wflib.mist.api.spray.SprayContact;
import com.wf.wflib.mist.api.spray.SprayEffect;
import com.wf.wflib.mist.api.spray.SprayJet;
import com.wf.wflib.mist.api.spray.SprayJets;
import com.wf.wflib.mist.api.spray.SprayPayload;
import com.wf.wflib.mist.api.spray.SprayPayloads;
import com.wf.wflib.mist.api.spray.SprayStream;
import com.wf.wflib.sim.api.SimKind;
import com.wf.wflib.sim.api.SimTier;
import com.wf.wflib.sim.api.SimWorld;
import com.wf.wflib.sim.api.WorldInbox;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import com.wf.wflib.platform.ids.Ids;

/**
 * Nozzle parcels ({@link SprayJet}) as one off-entity record per level, stepped in resolve (tick thread). Per tick:
 * one entity query per stream over its parcels' sweep; per target at most one contact per stream; block contacts
 * per position at most every {@link #TOUCH_COOLDOWN} ticks.
 */
public final class SprayParcels implements SimKind<SprayBatch> {

    public static final SprayParcels KIND = new SprayParcels();

    static final int TOUCH_COOLDOWN = 10;
    private static final double DOUSE_REACH = 0.5;
    /** Fuel that sticks and burns on, per parcel contact. */
    private static final int CONTACT_HEAT_TICKS = 5;
    /** Burning parcel contact: vanilla fire ticks at least. */
    static final int BURN_TICKS = 100;
    /** Spawn packet reach, blocks. */
    private static final double AUDIENCE = 128;
    /** {@link #touched} size that triggers a stale sweep. */
    private static final int TOUCH_PRUNE = 4096;

    private record Launch(SprayStream stream, Fluid fluid, Vec3 from, Vec3 direction, float spread, int count) {
    }

    private static final Map<ResourceKey<Level>, WorldInbox<Launch>> LAUNCHES = new ConcurrentHashMap<>();

    /** Server-side per level, tick thread. */
    private static final class Ledger {
        /** {@link SprayStream#key} -> target ids contacted this tick. */
        final Long2ObjectOpenHashMap<LongOpenHashSet> doses = new Long2ObjectOpenHashMap<>();
        /** Block pos -> last contact tick. */
        final Long2LongOpenHashMap touched = new Long2LongOpenHashMap();
    }

    private static final Map<ResourceKey<Level>, Ledger> LEDGERS = new ConcurrentHashMap<>();
    private static final SprayContact CONTACT = new SprayContact();

    private SprayParcels() {
    }

    private static SprayBatch batch(ServerLevel level) {
        SimTier<SprayBatch> tier = SimWorld.get(level).tier(KIND);
        List<SprayBatch> view = tier.view();
        if (view.isEmpty()) {
            tier.add(new SprayBatch());
        }
        return view.get(0);
    }

    public static int count(ServerLevel level) {
        return batch(level).size;
    }

    public static void launch(ServerLevel level, SprayStream stream, Fluid fluid, Vec3 from, Vec3 direction,
                              float spreadDeg, int count) {
        if (fluid == Fluids.EMPTY || count <= 0) {
            throw new IllegalArgumentException(fluid + " x" + count);
        }
        Launch l = new Launch(stream, fluid, from, direction, spreadDeg, count);
        if (WorldInbox.offWorld()) {
            LAUNCHES.computeIfAbsent(level.dimension(), k -> new WorldInbox<>()).post(l);
        } else {
            admit(level, l);
        }
    }

    private static void admit(ServerLevel level, Launch l) {
        SprayJet jet = SprayJets.of(l.stream.jet(), l.fluid);
        SprayPayload payload = SprayPayloads.get(l.fluid);
        Vec3 heading = l.direction.lengthSqr() < 1.0e-8 ? new Vec3(0, 1, 0) : l.direction.normalize();
        double s = Math.toRadians(l.spread);
        SprayBatch b = batch(level);
        double[] wire = new double[l.count * 6];
        for (int k = 0; k < l.count; k++) {
            Vec3 h = s > 0 ? heading.add(level.random.nextGaussian() * s, level.random.nextGaussian() * s,
                    level.random.nextGaussian() * s).normalize() : heading;
            Vec3 v = h.scale(jet.speed());
            b.add(l.from.x, l.from.y, l.from.z, v.x, v.y, v.z, jet, l.fluid, payload, l.stream,
                    l.stream.owner().getId(), l.stream.lit());
            wire[6 * k] = l.from.x;
            wire[6 * k + 1] = l.from.y;
            wire[6 * k + 2] = l.from.z;
            wire[6 * k + 3] = v.x;
            wire[6 * k + 4] = v.y;
            wire[6 * k + 5] = v.z;
        }
        SprayPacket packet = new SprayPacket(BuiltInRegistries.FLUID.getKey(l.fluid), l.stream.jet(),
                l.stream.owner().getId(), l.stream.lit(), wire);
        double r2 = AUDIENCE * AUDIENCE;
        for (ServerPlayer player : level.players()) {
            // FakePlayer: no netty channel => hasChannel NPEs.
            if (!(player instanceof FakePlayer) && player.distanceToSqr(l.from) <= r2
                    && player.connection.hasChannel(SprayPacket.TYPE)) {
                PacketDistributor.sendToPlayer(player, packet);
            }
        }
    }

    @Override
    public ResourceLocation id() {
        return Ids.of(WFLib.MODID, "spray");
    }

    @Override
    public boolean persistent() {
        return false;
    }

    @Override
    public CompoundTag save(SprayBatch record) {
        throw new UnsupportedOperationException("transient");
    }

    @Override
    public SprayBatch load(CompoundTag tag) {
        throw new UnsupportedOperationException("transient");
    }

    @Override
    public void resolve(ServerLevel level, SimTier<SprayBatch> tier) {
        WorldInbox<Launch> inbox = LAUNCHES.get(level.dimension());
        if (inbox != null) {
            inbox.drain(l -> admit(level, l));
        }
        if (tier.view().isEmpty() || !level.tickRateManager().runsNormally()) {
            return;
        }
        SprayBatch b = tier.view().get(0);
        if (b.size == 0) {
            return;
        }
        Ledger ledger = LEDGERS.computeIfAbsent(level.dimension(), k -> new Ledger());
        ledger.doses.clear();
        long now = level.getGameTime();
        if (ledger.touched.size() > TOUCH_PRUNE) {
            ledger.touched.values().removeIf(t -> now - t >= TOUCH_COOLDOWN);
        }
        Long2ObjectOpenHashMap<List<Entity>> candidates = candidates(level, b);
        for (int i = 0; i < b.size; ) {
            if (step(level, b, i, candidates.get(b.stream[i].key()), ledger, now)) {
                i++;
            } else {
                b.remove(i);
            }
        }
        b.mix();
    }

    /** One entity query per stream key: union of its parcels' sweeps. */
    private static Long2ObjectOpenHashMap<List<Entity>> candidates(ServerLevel level, SprayBatch b) {
        Long2ObjectOpenHashMap<double[]> boxes = new Long2ObjectOpenHashMap<>();
        Long2ObjectOpenHashMap<Entity> owners = new Long2ObjectOpenHashMap<>();
        for (int i = 0; i < b.size; i++) {
            double r = b.radius(i);
            double x0 = Math.min(b.x[i], b.x[i] + b.vx[i]) - r, x1 = Math.max(b.x[i], b.x[i] + b.vx[i]) + r;
            double y0 = Math.min(b.y[i], b.y[i] + b.vy[i]) - r, y1 = Math.max(b.y[i], b.y[i] + b.vy[i]) + r;
            double z0 = Math.min(b.z[i], b.z[i] + b.vz[i]) - r, z1 = Math.max(b.z[i], b.z[i] + b.vz[i]) + r;
            long key = b.stream[i].key();
            double[] box = boxes.get(key);
            if (box == null) {
                boxes.put(key, new double[]{x0, y0, z0, x1, y1, z1});
                owners.put(key, b.stream[i].owner());
            } else {
                box[0] = Math.min(box[0], x0);
                box[1] = Math.min(box[1], y0);
                box[2] = Math.min(box[2], z0);
                box[3] = Math.max(box[3], x1);
                box[4] = Math.max(box[4], y1);
                box[5] = Math.max(box[5], z1);
            }
        }
        Long2ObjectOpenHashMap<List<Entity>> out = new Long2ObjectOpenHashMap<>();
        for (Long2ObjectMap.Entry<double[]> e : boxes.long2ObjectEntrySet()) {
            double[] box = e.getValue();
            Entity owner = owners.get(e.getLongKey());
            Entity root = owner.getRootVehicle();
            List<Entity> found = level.getEntities((Entity) null, new AABB(box[0], box[1], box[2], box[3], box[4],
                    box[5]), t -> t.isAlive() && !t.isSpectator() && t.isPickable() && t != owner
                    && t.getRootVehicle() != root);
            out.put(e.getLongKey(), found.isEmpty() ? Collections.emptyList() : found);
        }
        return out;
    }

    /** @return false => parcel {@code i} ended */
    private static boolean step(ServerLevel level, SprayBatch b, int i, List<Entity> near, Ledger ledger, long now) {
        if (!b.age(i)) {
            return false;
        }
        Vec3 from = new Vec3(b.x[i], b.y[i], b.z[i]);
        BlockHitResult block = b.move(level, i);
        Vec3 to = new Vec3(b.tx, b.ty, b.tz);
        double r = b.radius(i);
        SprayJet jet = b.jet[i];
        if (!near.isEmpty()) {
            Entity first = null;
            double firstSq = Double.MAX_VALUE;
            for (Entity e : near) {
                AABB box = e.getBoundingBox().inflate(r);
                double d;
                if (box.contains(from)) {
                    d = 0;
                } else {
                    var at = box.clip(from, to);
                    if (at.isEmpty()) {
                        continue;
                    }
                    d = at.get().distanceToSqr(from);
                }
                if (jet.solid()) {
                    if (d < firstSq) {
                        firstSq = d;
                        first = e;
                    }
                } else if (contact(level, b, i, e, ledger) && CONTACT.ended()) {
                    return false;
                }
            }
            if (first != null) {
                contact(level, b, i, first, ledger);
                return false;
            }
        }
        if (block != null) {
            touch(level, b, i, block, ledger, now);
            if (CONTACT.ended() || !b.land(level, i, block)) {
                return false;
            }
        }
        b.drift(level, i);
        return true;
    }

    /** @return true => contact ran (fresh dose) */
    private static boolean contact(ServerLevel level, SprayBatch b, int i, Entity target, Ledger ledger) {
        SprayStream s = b.stream[i];
        if (!ledger.doses.computeIfAbsent(s.key(), k -> new LongOpenHashSet()).add(target.getId())) {
            return false;
        }
        fill(level, b, i, b.x[i], b.y[i], b.z[i]);
        SprayJet jet = b.jet[i];
        SprayPayload payload = b.payload[i];
        if (jet.hit() != null) {
            jet.hit().entity(level, CONTACT, target);
        } else {
            if (payload != null && payload.entities() != null) {
                payload.entities().affect(level, target, b.fluid[i]);
            }
            if (payload != null && payload.douses() && !(target instanceof LivingEntity)) {
                NeoForge.EVENT_BUS.post(new FireDouseEvent(target, new Vec3(b.x[i], b.y[i], b.z[i]), false));
            }
            if (b.burning[i]) {
                target.setRemainingFireTicks(Math.max(target.getRemainingFireTicks(), BURN_TICKS));
                if (!(target instanceof LivingEntity)) {
                    NeoForge.EVENT_BUS.post(new FireContactEvent(target, FireType.NORMAL,
                            new Vec3(b.x[i], b.y[i], b.z[i]), CONTACT_HEAT_TICKS, s.owner()));
                }
            }
        }
        if (s.extra() != null) {
            s.extra().entity(level, CONTACT, target);
        }
        return true;
    }

    private static void touch(ServerLevel level, SprayBatch b, int i, BlockHitResult hit, Ledger ledger, long now) {
        BlockPos pos = hit.getBlockPos();
        long key = pos.asLong();
        CONTACT.set(b.fluid[i], b.jet[i], b.payload[i], b.stream[i], b.tx, b.ty, b.tz, b.vx[i], b.vy[i], b.vz[i],
                b.age[i], b.burning[i], level.random);
        if (ledger.touched.containsKey(key) && now - ledger.touched.get(key) < TOUCH_COOLDOWN) {
            return;
        }
        ledger.touched.put(key, now);
        SprayJet jet = b.jet[i];
        SprayPayload payload = b.payload[i];
        SprayStream s = b.stream[i];
        if (jet.hit() != null) {
            jet.hit().block(level, CONTACT, hit);
        } else {
            if (payload != null && payload.douses()) {
                FireLingeringEntity.douse(level, hit.getLocation(), DOUSE_REACH);
            }
            if (payload != null && payload.blocks() != null) {
                SprayEffect.Touch t = payload.blocks().touch(level, pos, level.getBlockState(pos), b.fluid[i]);
                if (t.at() != null && t.to() != null) {
                    edit(level, s, t.at(), t.to());
                }
            }
            if (b.burning[i]) {
                BlockPos face = pos.relative(hit.getDirection());
                BlockState fire = Blocks.FIRE.defaultBlockState();
                if (level.getBlockState(face).isAir() && fire.canSurvive(level, face)) {
                    edit(level, s, face, fire);
                }
            }
        }
        if (s.extra() != null) {
            s.extra().block(level, CONTACT, hit);
        }
    }

    /** Claim-gated by the stream owner's faction. */
    private static void edit(ServerLevel level, SprayStream s, BlockPos at, BlockState to) {
        List<BlockPos> allowed = new ArrayList<>(1);
        allowed.add(at);
        WarforgeCompat.filterClaimProtected(level, faction(s.owner()), allowed);
        if (!allowed.isEmpty()) {
            level.setBlock(at, to, Block.UPDATE_ALL);
        }
    }

    @Nullable
    private static UUID faction(Entity owner) {
        Entity driver = owner instanceof Player ? owner : owner.getControllingPassenger();
        return driver instanceof Player p ? WarforgeCompat.factionOfPlayer(p.getUUID()) : null;
    }

    private static void fill(ServerLevel level, SprayBatch b, int i, double x, double y, double z) {
        CONTACT.set(b.fluid[i], b.jet[i], b.payload[i], b.stream[i], x, y, z, b.vx[i], b.vy[i], b.vz[i], b.age[i],
                b.burning[i], level.random);
    }
}
