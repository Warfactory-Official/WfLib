package com.wf.wflib.missile.api;

import com.wf.wflib.core.api.Turn;
import com.wf.wflib.core.api.Ground;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.world.chunk.TicketController;

import java.util.Iterator;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import com.wf.wflib.core.api.ChunkTicketOps;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;

/**
 * Grace-holds chunks after a detonation's missile is gone: a multi-tick effect it spawned (fire boxes, gas
 * cloud, ...) would otherwise freeze on an immediate chunk unload.
 */
public final class DetonationChunkGuard {

    static final int DEFAULT_GRACE_TICKS = 60;

    public static final TicketController CONTROLLER = new TicketController(
            Ids.of(WFLib.MODID, "chunk_guard"),
            WFChunkValidation::validateTickets
    );

    private static final Queue<Hold> HOLDS = new ConcurrentLinkedQueue<>();

    private DetonationChunkGuard() {
    }

    public static void hold(ServerLevel level, Vec3 center, int chunkRadius) {
        hold(level, center, chunkRadius, DEFAULT_GRACE_TICKS);
    }

    public static void hold(ServerLevel level, Vec3 center, int chunkRadius, int ticks) {
        int r = Math.max(0, chunkRadius);
        BlockPos owner = BlockPos.containing(center);
        int cx = SectionPos.blockToSectionCoord(center.x);
        int cz = SectionPos.blockToSectionCoord(center.z);
        Ground ground = Ground.of(level);
        int side = 2 * r + 1;
        long[] chunks = new long[side * side];
        int i = 0;
        for (int ox = -r; ox <= r; ox++) {
            for (int oz = -r; oz <= r; oz++) {
                long chunk = chunkSeen(ground, center, cx + ox, cz + oz);
                chunks[i++] = chunk;
                ChunkTicketOps.force(CONTROLLER, level, owner, ChunkPos.getX(chunk), ChunkPos.getZ(chunk), true, true);
            }
        }
        HOLDS.add(new Hold(level, owner, chunks, level.getGameTime() + ticks));
    }

    /** Level chunk under chunk (x, z) of the coordinates of {@code from}. */
    static long chunkSeen(Ground ground, Vec3 from, int x, int z) {
        double bx = SectionPos.sectionToBlockCoord(x, 8);
        double bz = SectionPos.sectionToBlockCoord(z, 8);
        Turn t = ground.leaving(from.x, from.z, bx, bz);
        return t.isNone() ? ChunkPos.asLong(x, z) : ChunkPos.asLong(
                SectionPos.blockToSectionCoord(t.x(bx, bz)), SectionPos.blockToSectionCoord(t.z(bx, bz)));
    }

    public static void tick(ServerLevel level, long now) {
        if (HOLDS.isEmpty()) {
            return;
        }
        Iterator<Hold> it = HOLDS.iterator();
        while (it.hasNext()) {
            Hold h = it.next();
            if (h.level != level || now < h.expiry) {
                continue;
            }
            for (long key : h.chunks) {
                ChunkTicketOps.force(CONTROLLER, level, h.owner,
                        ChunkPos.getX(key), ChunkPos.getZ(key), false, true);
            }
            it.remove();
        }
    }

    private record Hold(ServerLevel level, BlockPos owner, long[] chunks, long expiry) {
    }
}
