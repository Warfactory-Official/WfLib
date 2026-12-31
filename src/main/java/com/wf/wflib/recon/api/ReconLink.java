package com.wf.wflib.recon.api;

import com.wf.wflib.core.api.Ground;
import com.wf.wflib.compat.api.WarforgeCompat;
import com.wf.wflib.core.api.OrderedRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Whether, and how well, something off the grid reaches a network: PDAs, vehicles, remote control. */
public final class ReconLink {

    private static final long OVERHEAD = Long.MIN_VALUE;

    /** Quality at or below this is no link. */
    public static final float USABLE = 0.05f;

    /** Carries a link from above, wherever the ground nodes are. */
    @FunctionalInterface
    public interface Relay {
        boolean overhead(ServerLevel level, long netId, Vec3 at);
    }

    public static final OrderedRegistry<Relay> RELAYS = OrderedRegistry.create("recon.link_relays");

    /**
     * @param node ground node in use; null = relay overhead
     * @param quality 0..1: distance falloff x jamming at both ends
     */
    public record Access(long netId, @Nullable GridNode node, float quality) {
    }

    private ReconLink() {
    }

    /** Networks {@code side} may use, own first, then allies' and unclaimed ones; no side = unclaimed only. */
    public static List<Long> nets(ServerLevel level, @Nullable UUID side) {
        List<Long> out = new ArrayList<>();
        out.add(ReconNet.netId(side));
        for (HubIndex.Hub hub : HubIndex.entries(level)) {
            if (!out.contains(hub.netId()) && (hub.owner() == null
                    || side != null && WarforgeCompat.areFactionsAllied(side, hub.owner()))) {
                out.add(hub.netId());
            }
        }
        return out;
    }

    /** Best access of any network open to {@code side}; its own wins whenever it is in reach. */
    @Nullable
    public static Access join(ServerLevel level, @Nullable UUID side, Vec3 at, @Nullable BlockPos self) {
        Access best = null;
        for (long netId : nets(level, side)) {
            Access access = access(level, netId, at, Double.MAX_VALUE, true, self);
            if (access == null) {
                continue;
            }
            if (side != null && netId == ReconNet.netId(side)) {
                return access;
            }
            if (best == null || access.quality > best.quality) {
                best = access;
            }
        }
        return best;
    }

    /**
     * @param reach blocks the asker's own radio spans; the shorter of it and the node's range counts
     * @param terrain ground between the two cuts the link
     * @param self node position to ignore
     */
    @Nullable
    public static Access access(ServerLevel level, long netId, Vec3 at, double reach, boolean terrain,
                                @Nullable BlockPos self) {
        Access best = null;
        for (Access access : reachable(level, netId, at, reach, terrain, self).values()) {
            if (best == null || access.quality > best.quality) {
                best = access;
            }
        }
        return best;
    }

    /** Quality of the best path {@code from} -> network -> {@code to}; 0 = none. */
    public static float route(ServerLevel level, @Nullable UUID side, Vec3 from, Vec3 to, double reach) {
        float best = 0.0f;
        for (long netId : nets(level, side)) {
            Map<Long, Access> near = reachable(level, netId, from, reach, true, null);
            if (near.isEmpty()) {
                continue;
            }
            Map<Long, Access> far = reachable(level, netId, to, reach, true, null);
            for (Map.Entry<Long, Access> a : near.entrySet()) {
                for (Map.Entry<Long, Access> b : far.entrySet()) {
                    if (a.getKey().equals(b.getKey()) || a.getValue().node == null || b.getValue().node == null) {
                        best = Math.max(best, Math.min(a.getValue().quality, b.getValue().quality));
                    }
                }
            }
        }
        return best;
    }

    /** Best usable access per {@link GridNode#cluster}. */
    private static Map<Long, Access> reachable(ServerLevel level, long netId, Vec3 at, double reach, boolean terrain,
                                               @Nullable BlockPos self) {
        Map<Long, Access> out = new HashMap<>();
        float here = Interference.factorAt(level, Band.RADAR, at);
        if (here <= USABLE) {
            return out;
        }
        for (Relay relay : RELAYS.values()) {
            if (relay.overhead(level, netId, at)) {
                out.put(OVERHEAD, new Access(netId, null, here));
                break;
            }
        }
        ReconGrid grid = ReconNet.grid(level, netId);
        if (grid == null) {
            return out;
        }
        Ground ground = Ground.of(level);
        for (GridNode node : grid.nodes()) {
            if (!node.online() || node.pos().equals(self)) {
                continue;
            }
            Vec3 mast = Vec3.ZERO.add(node.pos().getX() + 0.5, node.eyeY(), node.pos().getZ() + 0.5);
            double range = Math.min(reach, node.linkRange());
            double sq = ground.distanceSq(mast, at);
            if (sq > range * range) {
                continue;
            }
            float signal = here * Interference.factorAt(level, Band.RADAR, mast);
            if (signal <= USABLE) {
                continue;
            }
            float quality = signal * (float) (1.0 - sq / (range * range));
            Access held = out.get(node.cluster());
            if ((held == null || quality > held.quality) && (!terrain || ReconGrid.clear(level, mast, at))) {
                out.put(node.cluster(), new Access(netId, node, quality));
            }
        }
        return out;
    }
}
