package com.wf.wflib.platform.world;

import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.ItemParticleOption;
import com.wf.wflib.platform.threading.AnyThread;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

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

    public static long chunkKey(int chunkX, int chunkZ) {
        return ChunkPos.asLong(chunkX, chunkZ);
    }

    public static long chunkKey(ChunkPos pos) {
        return pos.toLong();
    }

    public static ChunkPos chunk(long key) {
        return new ChunkPos(key);
    }

    public static Vec3 vec(double x, double y, double z) {
        return new Vec3(x, y, z);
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

    /** Block colliders, no fluids, no entity context. */
    public static BlockHitResult clip(BlockGetter level, Vec3 from, Vec3 to) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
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

    /** Server: {@code count} bits of {@code item}, as when it is eaten. */
    public static void crumbs(ServerLevel level, Item item, Vec3 at, int count, double spread, double speed) {
        level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(item)), at.x, at.y, at.z, count,
                spread, spread / 3, spread, speed);
    }

    public static LevelStem overworldStem(RegistryAccess access) {
        return access.registryOrThrow(Registries.LEVEL_STEM).getOrThrow(LevelStem.OVERWORLD);
    }
}
