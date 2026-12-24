package com.wf.wflib.platform.world;

import com.wf.wflib.platform.threading.AnyThread;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import java.util.Comparator;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

@AnyThread
public final class Levels {
    private static final int HOLD_TICKS = 1200;
    private static final TicketType<ChunkPos> HOLD = TicketType.create("wflib_load",
            Comparator.comparingLong(ChunkPos::toLong), HOLD_TICKS);

    private Levels() {
    }

    public static <T> Optional<Registry<T>> registry(ServerLevel level, ResourceKey<? extends Registry<T>> key) {
        return level.registryAccess().registry(key);
    }

    public static long time(Level level) {
        return level.getGameTime();
    }

    public static BlockPos spawn(ServerLevel level) {
        return level.getSharedSpawnPos();
    }

    public static int minY(LevelHeightAccessor level) {
        return level.getMinBuildHeight();
    }

    public static int maxYExclusive(LevelHeightAccessor level) {
        return level.getMaxBuildHeight();
    }

    /** Fully generated chunk, held for 1200 ticks; never blocks. */
    public static CompletableFuture<LevelChunk> load(ServerLevel level, int chunkX, int chunkZ) {
        ChunkPos pos = new ChunkPos(chunkX, chunkZ);
        // getChunkFuture alone holds the chunk one tick, and blocks when called on the server thread.
        return CompletableFuture.runAsync(() -> level.getChunkSource().addRegionTicket(HOLD, pos, 0, pos),
                level.getServer())
                .thenComposeAsync(v -> level.getChunkSource().getChunkFuture(chunkX, chunkZ, ChunkStatus.FULL, true))
                .thenApply(r -> (LevelChunk) r.orElseThrow(() -> new IllegalStateException(
                        "chunk " + chunkX + ", " + chunkZ + ": " + r.getError())));
    }
}
