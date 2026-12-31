package com.wf.wflib.recon.api;

import com.wf.wflib.core.api.Ground;
import com.wf.wflib.compat.api.WarforgeCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Where the hubs are, so a probe can work out which network it belongs to without scanning for one. */
public final class HubIndex {

    /** Ticks a hub may go without refreshing before it is forgotten. */
    private static final int HUB_TIMEOUT = 60;
    /** Ticks between looks at who holds a hub's ground. */
    private static final int OWNER_REFRESH = 100;

    private static final Map<ResourceKey<Level>, Map<Long, Entry>> BY_LEVEL = new ConcurrentHashMap<>();

    private HubIndex() {
    }

    /**
     * Announce a hub. Called every tick from the hub itself, in the same idiom as sensor and node registration.
     */
    public static void register(ServerLevel level, BlockPos pos, long netId) {
        Map<Long, Entry> hubs = BY_LEVEL.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>());
        long key = pos.asLong();
        Entry held = hubs.get(key);
        if (held != null && held.netId == netId) {
            held.stamp = level.getGameTime();
        } else {
            held = new Entry(pos.immutable(), netId, level.getGameTime());
            hubs.put(key, held);
        }
        if (held.ownerStamp <= level.getGameTime()) {
            held.owner = ReconOwners.owningAt(level, pos);
            held.ownerStamp = level.getGameTime() + OWNER_REFRESH;
        }
    }

    public static void unregister(ServerLevel level, BlockPos pos) {
        Map<Long, Entry> hubs = BY_LEVEL.get(level.dimension());
        if (hubs != null) {
            hubs.remove(pos.asLong());
        }
    }

    /**
     * @param within blocks to search. A caller should pass what it could plausibly reach through a full chain
     *      of relays, not its own single-hop range: the whole point of a chain is to belong to a hub
     *      you cannot see. {@link ReconConfig} {@code hubSearch} caps it.
     * <p>On claimed ground another side's hub is skipped unless allied; unclaimed ground takes any.
     *
     * @return the net of the nearest hub in range, or {@code fallback} if there is none.
     */
    public static long netFor(ServerLevel level, BlockPos pos, double within, long fallback) {
        Map<Long, Entry> hubs = BY_LEVEL.get(level.dimension());
        if (hubs == null || hubs.isEmpty()) {
            return fallback;
        }
        long now = level.getGameTime();
        long best = fallback;
        UUID side = ReconOwners.owningAt(level, pos);
        double reach = Math.min(within, ReconConfig.get().hubSearch());
        double bestSq = reach * reach;
        Ground ground = Ground.of(level);
        Vec3 here = Vec3.atCenterOf(pos);
        for (Iterator<Map.Entry<Long, Entry>> it = hubs.entrySet().iterator(); it.hasNext(); ) {
            Entry entry = it.next().getValue();
            if (now - entry.stamp > HUB_TIMEOUT) {
                it.remove();
                continue;
            }
            double distSq = ground.distanceSq(here, Vec3.atCenterOf(entry.pos));
            if (distSq <= bestSq && (side == null || entry.owner == null || entry.netId == fallback
                    || WarforgeCompat.areFactionsAllied(side, entry.owner))) {
                bestSq = distSq;
                best = entry.netId;
            }
        }
        return best;
    }

    /** @param owner who holds the hub's ground; null = unclaimed */
    record Hub(long netId, @Nullable UUID owner) {
    }

    static List<Hub> entries(ServerLevel level) {
        Map<Long, Entry> hubs = BY_LEVEL.get(level.dimension());
        if (hubs == null || hubs.isEmpty()) {
            return List.of();
        }
        long now = level.getGameTime();
        List<Hub> out = new ArrayList<>(hubs.size());
        for (Entry entry : hubs.values()) {
            if (now - entry.stamp <= HUB_TIMEOUT) {
                out.add(new Hub(entry.netId, entry.owner));
            }
        }
        return out;
    }

    /**
     * @return every hub currently announced in this dimension, for diagnostics.
     */
    public static List<BlockPos> hubs(ServerLevel level) {
        Map<Long, Entry> hubs = BY_LEVEL.get(level.dimension());
        if (hubs == null) {
            return List.of();
        }
        List<BlockPos> out = new ArrayList<>(hubs.size());
        for (Entry entry : hubs.values()) {
            out.add(entry.pos);
        }
        return out;
    }

    public static void shutdown() {
        BY_LEVEL.clear();
    }

    private static final class Entry {
        private final BlockPos pos;
        private final long netId;
        private volatile long stamp;
        @Nullable
        private volatile UUID owner;
        private volatile long ownerStamp;

        private Entry(BlockPos pos, long netId, long stamp) {
            this.pos = pos;
            this.netId = netId;
            this.stamp = stamp;
        }
    }
}
