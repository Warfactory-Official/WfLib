package com.wf.wflib.pda.api;

import com.wf.wflib.recon.api.ReconConfig;
import com.wf.wflib.recon.api.ReconNet;
import com.wf.wflib.recon.api.ReconOwners;
import com.wf.wflib.recon.api.GridNode;
import com.wf.wflib.recon.api.ReconLink;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A PDA's link into its owner's recon net: ground = within {@link GridNode#linkRange()} and {@link ReconConfig} {@code pdaRange} of an online node of that
 * net; relay = under the swath of an in-contact relay satellite on it. Own net only, no operator override. Cached
 * {@link #CACHE_TICKS} per player.
 */
public final class Uplink {
    public enum Link {
        NONE, GROUND, RELAY
    }

    static final int CACHE_TICKS = 10;
    private static final Map<UUID, Cached> CACHE = new HashMap<>();

    private record Cached(long netId, long gameTime, Link link) {
    }

    private Uplink() {
    }

    /** Link to {@link ReconOwners#netOf} the player; {@link Link#NONE} without a net. */
    public static Link of(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        long netId = ReconOwners.netOf(player);
        long now = level.getGameTime();
        Cached cached = CACHE.get(player.getUUID());
        if (cached != null && cached.netId == netId && now - cached.gameTime < CACHE_TICKS && now >= cached.gameTime) {
            return cached.link;
        }
        Link link = netId == ReconNet.UNAFFILIATED ? Link.NONE : resolve(level, netId, player);
        CACHE.put(player.getUUID(), new Cached(netId, now, link));
        return link;
    }

    public static boolean allows(ServerPlayer player, long netId) {
        return netId != ReconNet.UNAFFILIATED && netId == ReconOwners.netOf(player) && of(player) != Link.NONE;
    }

    public static void forget(UUID player) {
        CACHE.remove(player);
    }

    static Link resolve(ServerLevel level, long netId, ServerPlayer player) {
        double range = ReconConfig.get().pdaRange();
        ReconLink.Access access = ReconLink.access(level, netId, player.getEyePosition(),
                range > 0 ? range : Double.MAX_VALUE, false, null);
        if (access != null) {
            return access.node() == null ? Link.RELAY : Link.GROUND;
        }
        return Link.NONE;
    }
}
