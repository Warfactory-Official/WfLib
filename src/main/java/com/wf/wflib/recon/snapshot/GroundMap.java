package com.wf.wflib.recon.snapshot;

import com.mojang.logging.LogUtils;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.core.api.WorkerPool;
import com.wf.wflib.core.api.WorldThread;
import com.wf.wflib.recon.api.ReconTerrain;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;

/** The ground of one dimension, shared by every sensor in it. Chunks stay known after they unload, and on disk. */
public final class GroundMap {

    /** Blocks from its centre a {@link #view} covers. */
    public static final int REACH = 4096;
    /** Ticks in which every loaded chunk is sampled again. */
    public static final int RESAMPLE_TICKS = 600;

    /** World thread time a tick may spend on chunks that just loaded. */
    private static final long FILL_NANOS = 250_000L;
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int CELLS_PER_CHUNK = 16 / ReconTerrain.CELL;
    private static final int TILE_BLOCKS = GroundTile.SIDE * ReconTerrain.CELL;

    private static final Map<ResourceKey<Level>, GroundMap> BY_LEVEL = new ConcurrentHashMap<>();

    private final Long2ObjectOpenHashMap<GroundTile> tiles = new Long2ObjectOpenHashMap<>();
    /** Chunk events come from region threads too. */
    private final ConcurrentLinkedQueue<Long> loaded = new ConcurrentLinkedQueue<>();
    private final LongArrayList ring = new LongArrayList();
    private final LongOpenHashSet inRing = new LongOpenHashSet();
    private int cursor;

    private final Path file;
    /** Null once its tiles are in. */
    @Nullable
    private Future<List<GroundFile.Entry>> stored;
    @Nullable
    private Future<?> saving;
    private volatile boolean unsaved;

    private GroundMap(ServerLevel level) {
        file = DimensionType.getStorageFolder(level.dimension(), level.getServer().getWorldPath(LevelResource.ROOT))
                .resolve(WFLib.MODID).resolve("ground.bin");
        FutureTask<List<GroundFile.Entry>> read = new FutureTask<>(() -> GroundFile.read(file));
        stored = read;
        ExecutorService pool = WorkerPool.pool();
        if (pool == null) {
            read.run();
        } else {
            pool.execute(read);
        }
        for (var holder : level.getChunkSource().chunkMap.getChunks()) {
            loaded.add(holder.getPos().toLong());
        }
    }

    public static void onChunkLoad(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level) {
            GroundMap map = BY_LEVEL.get(level.dimension());
            if (map != null) {
                map.loaded.add(event.getChunk().getPos().toLong());
            }
        }
    }

    public static void tick(ServerLevel level) {
        GroundMap map = BY_LEVEL.get(level.dimension());
        if (map != null) {
            if (map.stored != null && map.stored.isDone()) {
                map.restore();
            }
            map.sample(level);
        }
    }

    public static void onLevelSave(LevelEvent.Save event) {
        ExecutorService pool = WorkerPool.pool();
        if (event.getLevel() instanceof ServerLevel level && pool != null) {
            GroundMap map = BY_LEVEL.get(level.dimension());
            if (map != null && map.unsaved && map.stored == null && (map.saving == null || map.saving.isDone())) {
                List<GroundFile.Entry> tiles = map.sampled();
                map.saving = pool.submit(() -> map.write(tiles));
            }
        }
    }

    /** Writes what is not on disk yet. */
    public static void shutdown() {
        for (GroundMap map : BY_LEVEL.values()) {
            if (map.stored != null) {
                map.restore();
            }
            if (map.saving != null) {
                await(map.saving);
            }
            if (map.unsaved) {
                map.write(map.sampled());
            }
        }
        BY_LEVEL.clear();
    }

    private static <T> T await(Future<T> task) {
        try {
            return task.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (ExecutionException e) {
            throw new IllegalStateException(e.getCause());
        }
    }

    private void restore() {
        try {
            for (GroundFile.Entry tile : stored.get()) {
                tile(ChunkPos.getX(tile.pos()), ChunkPos.getZ(tile.pos())).restore(tile.planes());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException e) {
            LOGGER.error("[wflib] ground map {} unreadable, sampling anew", file, e.getCause());
        }
        stored = null;
    }

    private List<GroundFile.Entry> sampled() {
        List<GroundFile.Entry> sampled = new ArrayList<>();
        for (var tile : tiles.long2ObjectEntrySet()) {
            short[] planes = tile.getValue().planes();
            if (planes != null) {
                sampled.add(new GroundFile.Entry(tile.getLongKey(), planes));
            }
        }
        return sampled;
    }

    /** Cells sampled meanwhile are written in either state; {@link #unsaved} is raised again for them. */
    private void write(List<GroundFile.Entry> tiles) {
        unsaved = false;
        try {
            GroundFile.write(file, tiles);
        } catch (IOException e) {
            unsaved = true;
            LOGGER.error("[wflib] ground map {} not saved", file, e);
        }
    }

    /** The ground within {@link #REACH} of a point: shared, so it needs no refreshing. */
    public static ReconTerrain view(ServerLevel level, double x, double z) {
        WorldThread.assertOn("recon ground view");
        return BY_LEVEL.computeIfAbsent(level.dimension(), k -> new GroundMap(level)).window(level, x, z);
    }

    private ReconTerrain window(ServerLevel level, double x, double z) {
        int x0 = Math.floorDiv(Mth.floor(x) - REACH, TILE_BLOCKS);
        int z0 = Math.floorDiv(Mth.floor(z) - REACH, TILE_BLOCKS);
        int side = 2 * REACH / TILE_BLOCKS + 1;
        GroundTile[] window = new GroundTile[side * side];
        for (int i = 0; i < window.length; i++) {
            window[i] = tile(x0 + i % side, z0 + i / side);
        }
        return new ReconTerrain(x0, z0, side, window, level.getMinBuildHeight());
    }

    private GroundTile tile(int tileX, int tileZ) {
        return tiles.computeIfAbsent(ChunkPos.asLong(tileX, tileZ), k -> new GroundTile());
    }

    private void sample(ServerLevel level) {
        long end = System.nanoTime() + FILL_NANOS;
        Long next;
        while (System.nanoTime() < end && (next = loaded.poll()) != null) {
            if (inRing.add(next.longValue())) {
                ring.add(next.longValue());
            }
            LevelChunk chunk = at(level, next);
            if (chunk != null) {
                condense(chunk);
            }
        }
        for (int i = Mth.positiveCeilDiv(ring.size(), RESAMPLE_TICKS); i > 0 && !ring.isEmpty(); i--) {
            cursor = cursor >= ring.size() ? 0 : cursor;
            long pos = ring.getLong(cursor);
            LevelChunk chunk = at(level, pos);
            if (chunk != null) {
                condense(chunk);
                cursor++;
                continue;
            }
            inRing.remove(pos);
            long last = ring.removeLong(ring.size() - 1);
            if (cursor < ring.size()) {
                ring.set(cursor, last);
            }
        }
    }

    private static LevelChunk at(ServerLevel level, long pos) {
        return level.getChunkSource().getChunkNow(ChunkPos.getX(pos), ChunkPos.getZ(pos));
    }

    private void condense(LevelChunk chunk) {
        int minX = chunk.getPos().getMinBlockX();
        int minZ = chunk.getPos().getMinBlockZ();
        GroundTile tile = tile(Math.floorDiv(minX, TILE_BLOCKS), Math.floorDiv(minZ, TILE_BLOCKS));
        BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
        for (int cz = 0; cz < CELLS_PER_CHUNK; cz++) {
            for (int cx = 0; cx < CELLS_PER_CHUNK; cx++) {
                int cellX = minX / ReconTerrain.CELL + cx;
                int cellZ = minZ / ReconTerrain.CELL + cz;
                int highest = Integer.MIN_VALUE;
                int lowest = Integer.MAX_VALUE;
                for (int dz = 0; dz < ReconTerrain.CELL; dz++) {
                    for (int dx = 0; dx < ReconTerrain.CELL; dx++) {
                        int x = cellX * ReconTerrain.CELL + dx;
                        int z = cellZ * ReconTerrain.CELL + dz;
                        int h = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                        if (h > highest) {
                            highest = h;
                            probe.set(x, h - 1, z);
                        }
                        // OCEAN_FLOOR is the top of what blocks motion, so under water it is the seabed.
                        lowest = Math.min(lowest, chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z));
                    }
                }
                Biome.ClimateSettings climate = chunk.getNoiseBiome(QuartPos.fromBlock(probe.getX()),
                        QuartPos.fromBlock(highest), QuartPos.fromBlock(probe.getZ())).value().getModifiedClimateSettings();
                boolean changed = tile.set(GroundTile.index(cellX, cellZ), (short) highest, (short) Math.min(lowest, highest),
                        classify(chunk, probe), ReconTerrain.packClimate(climate.temperature(), climate.downfall()));
                if (changed) {
                    unsaved = true;
                }
            }
        }
    }

    /** Surface material, coarsely, for seismic path composition. */
    private static byte classify(LevelChunk chunk, BlockPos pos) {
        BlockState state = chunk.getBlockState(pos);
        MapColor colour = state.getMapColor(chunk, pos);
        if (colour == MapColor.STONE || colour == MapColor.DEEPSLATE || colour == MapColor.QUARTZ) {
            return ReconTerrain.MAT_ROCK;
        }
        if (colour == MapColor.SAND || colour == MapColor.COLOR_LIGHT_GRAY) {
            return ReconTerrain.MAT_SAND;
        }
        if (colour == MapColor.WATER || colour == MapColor.ICE) {
            return ReconTerrain.MAT_WATER;
        }
        if (colour == MapColor.WOOD || colour == MapColor.PODZOL || colour == MapColor.PLANT) {
            return ReconTerrain.MAT_WOOD;
        }
        if (colour == MapColor.METAL || colour == MapColor.COLOR_GRAY) {
            return ReconTerrain.MAT_METAL;
        }
        if (colour == MapColor.NONE) {
            return ReconTerrain.MAT_UNKNOWN;
        }
        return ReconTerrain.MAT_SOIL;
    }
}
