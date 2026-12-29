package com.wf.wflib.world.spawn;

import com.wf.wflib.platform.world.Levels;
import com.wf.wflib.world.WorldSystem;
import com.wf.wflib.world.api.PlanetShape;
import com.wf.wflib.world.api.PlanetShapes;
import com.wf.wflib.world.api.SpawnAreas;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;

/** Standing places inside {@link SpawnAreas}; a few per area found ahead, chunk already generated. */
public final class SpawnSpots {

    public static final SpawnSpots INSTANCE = new SpawnSpots();

    private static final int READY = 2;
    private static final int COLUMNS = 64;
    private static final int CHUNKS = 8;
    private static final Executor SEARCH = command -> {
        Thread thread = new Thread(command, "wflib-spawn-search");
        thread.setDaemon(true);
        thread.start();
    };

    /** Server thread. Index = area. */
    private final List<ArrayDeque<BlockPos>> ready = new ArrayList<>();

    private SpawnSpots() {}

    @SubscribeEvent
    public void onStarted(ServerStartedEvent event) {
        ServerLevel level = event.getServer().overworld();
        List<SpawnAreas.Area> areas = SpawnAreas.of(level);
        for (int i = 0; i < areas.size(); i++) {
            ready.add(new ArrayDeque<>());
            for (int n = 0; n < READY; n++) {
                prepare(level, areas.get(i), ready.get(i), CHUNKS);
            }
        }
    }

    @SubscribeEvent
    public void onStopped(ServerStoppedEvent event) {
        ready.clear();
    }

    /** Null without areas. */
    @Nullable
    public BlockPos forPlayer(ServerLevel level, UUID player) {
        List<SpawnAreas.Area> areas = SpawnAreas.of(level);
        return areas.isEmpty() ? null : take(level, areas, SpawnAreas.home(player, level.getSeed(), areas.size()));
    }

    /** World spawn of a new world; null without areas. */
    @Nullable
    public BlockPos forWorld(ServerLevel level) {
        List<SpawnAreas.Area> areas = SpawnAreas.of(level);
        return areas.isEmpty() ? null : search(level, areas.getFirst());
    }

    private BlockPos take(ServerLevel level, List<SpawnAreas.Area> areas, int i) {
        SpawnAreas.Area area = areas.get(i);
        if (i >= ready.size()) {
            return search(level, area);
        }
        ArrayDeque<BlockPos> spots = ready.get(i);
        BlockPos spot = spots.poll();
        prepare(level, area, spots, CHUNKS);
        // Built over since it was found.
        return spot != null && spot.equals(stand(chunk(level, spot), spot.getX(), spot.getZ())) ? spot
                : search(level, area);
    }

    private void prepare(ServerLevel level, SpawnAreas.Area area, ArrayDeque<BlockPos> into, int tries) {
        SEARCH.execute(() -> {
            BlockPos at = dry(level, area);
            if (at == null) {
                return;
            }
            Levels.load(level, at.getX() >> 4, at.getZ() >> 4).thenAcceptAsync(chunk -> {
                BlockPos spot = standNear(chunk, area, at);
                if (spot != null) {
                    into.add(spot);
                } else if (tries > 1) {
                    prepare(level, area, into, tries - 1);
                }
            }, level.getServer()).exceptionally(e -> {
                if (level.getServer().isRunning()) {
                    WorldSystem.LOGGER.error("Spawn search in {} failed", area, e);
                }
                return null;
            });
        });
    }

    private static BlockPos search(ServerLevel level, SpawnAreas.Area area) {
        for (int i = 0; i < CHUNKS; i++) {
            BlockPos at = dry(level, area);
            if (at == null) {
                break;
            }
            BlockPos spot = standNear(chunk(level, at), area, at);
            if (spot != null) {
                return spot;
            }
        }
        WorldSystem.LOGGER.warn("No dry standing place in spawn {}: using its centre", area);
        BlockPos centre = new BlockPos(area.x(), 0, area.z());
        return centre.atY(chunk(level, centre).getHeight(Heightmap.Types.MOTION_BLOCKING, area.x() & 15,
                area.z() & 15) + 1);
    }

    /** Random dry column by the generator alone; any thread. */
    @Nullable
    private static BlockPos dry(ServerLevel level, SpawnAreas.Area area) {
        RandomSource random = RandomSource.create();
        var source = level.getChunkSource();
        PlanetShape planet = PlanetShapes.of(source.getGenerator());
        for (int i = 0; i < COLUMNS; i++) {
            double angle = random.nextDouble() * 2 * Math.PI, r = Math.sqrt(random.nextDouble()) * area.radius();
            int x = (int) Math.round(area.x() + r * Math.cos(angle));
            int z = (int) Math.round(area.z() + r * Math.sin(angle));
            if (planet != null && !planet.onFace(x, z)) {
                continue;
            }
            NoiseColumn column = source.getGenerator().getBaseColumn(x, z, level, source.randomState());
            for (int y = Levels.maxYExclusive(level) - 1; y >= Levels.minY(level); y--) {
                BlockState state = column.getBlock(y);
                if (!state.isAir()) {
                    if (state.getFluidState().isEmpty()) {
                        return new BlockPos(x, y, z);
                    }
                    break;
                }
            }
        }
        return null;
    }

    private static LevelChunk chunk(ServerLevel level, BlockPos pos) {
        return level.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
    }

    /** {@code at}'s column, else any other of its chunk inside the area. */
    @Nullable
    private static BlockPos standNear(LevelChunk chunk, SpawnAreas.Area area, BlockPos at) {
        int x0 = at.getX() & ~15, z0 = at.getZ() & ~15;
        for (int i = 0; i < 256; i++) {
            int x = x0 + (at.getX() + i & 15), z = z0 + (at.getZ() + (i >> 4) & 15);
            BlockPos spot = i == 0 || area.contains(x, z) ? stand(chunk, x, z) : null;
            if (spot != null) {
                return spot;
            }
        }
        return null;
    }

    @Nullable
    private static BlockPos stand(LevelChunk chunk, int x, int z) {
        BlockPos ground = new BlockPos(x, chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15),
                z);
        BlockState state = chunk.getBlockState(ground);
        return state.isFaceSturdy(chunk, ground, Direction.UP) && !state.is(BlockTags.LOGS)
                && clear(chunk, ground.above()) && clear(chunk, ground.above(2)) ? ground.above() : null;
    }

    private static boolean clear(LevelChunk chunk, BlockPos pos) {
        BlockState state = chunk.getBlockState(pos);
        return state.getFluidState().isEmpty() && state.getCollisionShape(chunk, pos).isEmpty();
    }
}
