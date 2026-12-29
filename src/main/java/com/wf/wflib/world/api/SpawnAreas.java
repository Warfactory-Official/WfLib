package com.wf.wflib.world.api;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.nbt.Codecs;
import com.wf.wflib.platform.world.Levels;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** {@code data/<ns>/wflib/spawn_areas/*.json}: overworld discs players start and respawn in. */
public record SpawnAreas(List<Area> areas) {

    public static final Codec<SpawnAreas> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codecs.list(Area.CODEC).fieldOf("areas").forGetter(SpawnAreas::areas)).apply(i, SpawnAreas::new));
    public static final ResourceKey<Registry<SpawnAreas>> KEY = ResourceKey.createRegistryKey(
            Ids.of(WFLib.MODID, "spawn_areas"));

    public record Area(int x, int z, int radius) {

        public static final Codec<Area> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("x").forGetter(Area::x),
                Codec.INT.fieldOf("z").forGetter(Area::z),
                Codec.intRange(1, Integer.MAX_VALUE).fieldOf("radius").forGetter(Area::radius))
                .apply(i, Area::new));

        public boolean contains(double px, double pz) {
            return Math.hypot(px - x, pz - z) <= radius;
        }

        /** 0 inside. */
        public double distance(double px, double pz) {
            return Math.max(0, Math.hypot(px - x, pz - z) - radius);
        }
    }

    /** Every pack's areas; empty => vanilla spawn. */
    public static List<Area> of(ServerLevel level) {
        if (level.dimension() != Level.OVERWORLD) {
            return List.of();
        }
        return Levels.registry(level, KEY)
                .map(r -> r.stream().flatMap(s -> s.areas.stream()).toList()).orElse(List.of());
    }

    /** Fixed per player and world while the area count is unchanged. */
    public static int home(UUID player, long seed, int count) {
        long h = player.getMostSignificantBits() ^ Long.rotateLeft(player.getLeastSignificantBits(), 32) ^ seed;
        h = (h ^ h >>> 33) * 0xff51afd7ed558ccdL;
        h = (h ^ h >>> 33) * 0xc4ceb9fe1a85ec53L;
        return (int) Long.remainderUnsigned(h ^ h >>> 33, count);
    }

    /** Blocks along the ground of a planet, straight on a flat world. */
    private static double between(ServerLevel level, double x1, double z1, double x2, double z2) {
        PlanetShape planet = PlanetShapes.of(level.getChunkSource().getGenerator());
        return planet == null ? Math.hypot(x1 - x2, z1 - z2) : planet.distance(x1, z1, x2, z2);
    }

    private static double distance(ServerLevel level, Area a, double x, double z) {
        return Math.max(0, between(level, a.x, a.z, x, z) - a.radius);
    }

    /** Blocks to the nearest area's edge; to the world spawn without areas. */
    public static double distance(ServerLevel level, double x, double z) {
        BlockPos s = Levels.spawn(level);
        return of(level).stream().mapToDouble(a -> distance(level, a, x, z)).min()
                .orElseGet(() -> between(level, x, z, s.getX(), s.getZ()));
    }

    /** Centre of the nearest area (y = world spawn's); the world spawn without areas. */
    public static BlockPos nearest(ServerLevel level, double x, double z) {
        BlockPos s = Levels.spawn(level);
        return of(level).stream().min(Comparator.comparingDouble(a -> distance(level, a, x, z)))
                .map(a -> new BlockPos(a.x, s.getY(), a.z)).orElse(s);
    }
}
