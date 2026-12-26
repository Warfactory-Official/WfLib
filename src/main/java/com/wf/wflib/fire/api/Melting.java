package com.wf.wflib.fire.api;

import com.wf.wflib.compat.api.WarforgeCompat;
import com.wf.wflib.fire.FireConfig;
import com.wf.wflib.fire.melt.MeltTable;
import com.wf.wflib.fire.melt.MoltenMetalBlock;
import com.wf.wflib.platform.world.Levels;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Heat on metal blocks: {@code (flame K - melting point K) x ticks} accumulates; a full cube melts at {@link #WORK},
 * thinner shapes by volume. Not saved; unheated for {@link #HOLD_TICKS} => cold again.
 */
public final class Melting {
    /** Iron and steel, K. */
    public static final int STEEL = 1811;
    /** K x ticks per block of metal. */
    public static final float WORK = 160_000;
    static final int HOLD_TICKS = 200;
    /** Thinnest shape counts as this share of a block. */
    private static final double MIN_VOLUME = 0.1;

    private static final Map<ServerLevel, Map<Long, Hot>> LEVELS = new ConcurrentHashMap<>();
    /** Destroy-progress breaker ids, clear of entity ids and block damage. */
    private static final AtomicInteger IDS = new AtomicInteger(Integer.MIN_VALUE);

    private static final class Hot {
        final int id = IDS.getAndIncrement();
        final BlockState state;
        float work;
        long at;
        int stage = -1;

        Hot(BlockState state) {
            this.state = state;
        }
    }

    private Melting() {
    }

    /** Melting point, K; {@link Integer#MAX_VALUE} = not a metal. */
    public static int point(BlockState state) {
        return MeltTable.point(state);
    }

    /**
     * Region thread of {@code pos}.
     *
     * @param kelvin flame temperature
     * @param ticks  exposure
     * @param source who heats it, for claims; null = nobody (any claim protects)
     * @return melted now
     */
    public static boolean heat(ServerLevel level, BlockPos pos, int kelvin, float ticks, @Nullable Entity source) {
        FireConfig.Snapshot config = FireConfig.snapshot();
        BlockState state = level.getBlockState(pos);
        int point = point(state);
        if (!config.meltBlocks() || kelvin <= point || WarforgeCompat.claimProtected(level, actor(source), pos)) {
            return false;
        }
        Map<Long, Hot> map = LEVELS.computeIfAbsent(level, l -> new ConcurrentHashMap<>());
        long key = pos.asLong();
        long now = Levels.time(level);
        Hot hot = map.get(key);
        if (hot == null || hot.state != state || now - hot.at > HOLD_TICKS) {
            cool(level, pos, hot);
            hot = new Hot(state);
            map.put(key, hot);
        }
        hot.at = now;
        hot.work += (kelvin - point) * ticks;
        double volume = volume(level, pos, state);
        double share = hot.work / (WORK * config.meltTimeScale() * volume);
        if (share >= 1) {
            cool(level, pos, map.remove(key));
            melt(level, pos, volume, source);
            return true;
        }
        int stage = (int) (share * 10);
        if (stage != hot.stage) {
            hot.stage = stage;
            level.destroyBlockProgress(hot.id, pos, stage);
            level.sendParticles(ParticleTypes.LAVA, pos.getX() + 0.5, pos.getY() + 0.9, pos.getZ() + 0.5, 1 + stage / 3,
                    0.3, 0.1, 0.3, 0);
        }
        return false;
    }

    /** Heats every block {@code box} overlaps. */
    public static void heat(ServerLevel level, AABB box, int kelvin, float ticks, @Nullable Entity source) {
        if (!FireConfig.snapshot().meltBlocks()) {
            return;
        }
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ),
                BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            if (level.isLoaded(pos) && kelvin > point(level.getBlockState(pos))) {
                heat(level, pos.immutable(), kelvin, ticks, source);
            }
        }
    }

    private static void melt(ServerLevel level, BlockPos pos, double volume, @Nullable Entity source) {
        level.destroyBlock(pos, false, source);
        level.setBlock(pos, MoltenMetalBlock.of((int) Math.round(volume * MoltenMetalBlock.FULL)), Block.UPDATE_ALL);
        level.playSound(null, pos, FireSounds.MELT.get(), SoundSource.BLOCKS, 1.5f, 0.9f + 0.2f * level.random.nextFloat());
    }

    private static double volume(ServerLevel level, BlockPos pos, BlockState state) {
        double sum = 0;
        for (AABB box : state.getShape(level, pos).toAabbs()) {
            sum += box.getXsize() * box.getYsize() * box.getZsize();
        }
        return Math.clamp(sum, MIN_VOLUME, 1);
    }

    private static void cool(ServerLevel level, BlockPos pos, @Nullable Hot hot) {
        if (hot != null && hot.stage >= 0) {
            level.destroyBlockProgress(hot.id, pos, -1);
        }
    }

    private static @Nullable UUID actor(@Nullable Entity source) {
        if (source instanceof Player p) {
            return p.getUUID();
        }
        return source != null && source.getRootVehicle().getControllingPassenger() instanceof Player p
                ? p.getUUID() : null;
    }

    /** Drops blocks gone cold. */
    public static void sweep(ServerLevel level) {
        Map<Long, Hot> map = LEVELS.get(level);
        if (map == null) {
            return;
        }
        long now = Levels.time(level);
        map.forEach((key, hot) -> {
            if (now - hot.at > HOLD_TICKS && map.remove(key, hot)) {
                cool(level, BlockPos.of(key), hot);
            }
        });
    }

    public static void unload(ServerLevel level) {
        LEVELS.remove(level);
    }
}
