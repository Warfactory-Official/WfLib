package com.wf.wflib.colony.api;

import com.wf.wflib.core.api.WFSystems;
import com.wf.wflib.platform.world.Levels;
import com.wf.wflib.world.api.SpawnAreas;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

import java.util.UUID;
import com.wf.wflib.colony.ColonyConfig;
import com.wf.wflib.colony.NestCells;
import com.wf.wflib.platform.nbt.Nbt;

/** A nest, as data. */
public final class Colony {

    public static final int Y_UNRESOLVED = Integer.MIN_VALUE;

    public final UUID id;
    public final int x;
    public final int z;
    public int y;
    public final int tier;

    public double population;
    public double aggression;
    public int expansionCooldown;
    public boolean built;
    /** Egg chambers; 0 => colony removed. */
    public int spawners;
    /** Defenders as spawned bodies, not a count (cf. {@code population}). */
    public int garrison;
    /** Extra mounds grown onto this colony. A count, not positions: {@link NestCells} derives the rest. */
    public int buds;
    /** Ground height each budded mound was laid at, in grow order. */
    public final IntArrayList budHeights = new IntArrayList();

    public int builtBuds() {
        return budHeights.size();
    }

    public Colony(UUID id, int x, int y, int z, int tier) {
        this.id = id;
        this.x = x;
        this.y = y;
        this.z = z;
        this.tier = tier;
    }

    /** -1 inside the safe radius: no colony founds there. */
    public static int tierAtDistance(double distance) {
        int safe = ColonyConfig.safeRadius();
        if (distance < safe) {
            return -1;
        }
        double ramp = (distance - safe) / (double) (ColonyConfig.fullStrengthDistance() - safe);
        int tier = (int) Math.floor(Math.min(1.0, ramp) * ColonyConfig.maxTier());
        return Math.min(ColonyConfig.maxTier(), Math.max(0, tier));
    }

    public static BlockPos nearestSpawn(ServerLevel level, int x, int z) {
        return WFSystems.enabled("world") ? SpawnAreas.nearest(level, x, z) : Levels.spawn(level);
    }

    public static double distanceFromSpawn(ServerLevel level, int x, int z) {
        if (WFSystems.enabled("world")) {
            return SpawnAreas.distance(level, x, z);
        }
        BlockPos spawn = Levels.spawn(level);
        return Math.hypot(x - spawn.getX(), z - spawn.getZ());
    }

    public int populationCap() {
        return ColonyConfig.basePopulationCap() * (tier + 1);
    }

    /** Cap less garrison; population + garrison would double-count the same bugs. */
    public double room() {
        return Math.max(0.0, populationCap() - garrison);
    }

    /** Ceiling needed: garrison bugs never despawn. */
    public int garrisonCap() {
        return ColonyConfig.garrisonPerChamber() * spawners;
    }

    public double growthPerSecond() {
        return ColonyConfig.growthPerSecond() * (1.0 + tier * 0.5);
    }

    public int warbandSize() {
        return ColonyConfig.baseWarbandSize() * (tier + 1);
    }

    /** One mound's radius; cf. {@link #footprintRadius()} for the whole cluster. */
    public int nestRadius() {
        return 2 + tier;
    }

    /** Ownership radius: outermost cell + its mound. */
    public int footprintRadius() {
        return nestRadius() + NestCells.extent(this);
    }

    public int budCap() {
        return NestCells.cap(tier);
    }

    public boolean canStrike() {
        return aggression >= ColonyConfig.strikeThreshold() && population >= warbandSize();
    }

    /** Room only; affordability unchecked. */
    public boolean canBud() {
        return buds < budCap();
    }

    /** Gated on the cheaper of the two kinds; {@code ColonyManager.expand} picks which one it can pay for. */
    public boolean canExpand() {
        return expansionCooldown <= 0
                && population >= Math.min(ColonyConfig.budPopulation(), ColonyConfig.expansionPopulation());
    }

    public ChunkPos chunk() {
        return new ChunkPos(x >> 4, z >> 4);
    }

    public BlockPos pos() {
        return new BlockPos(x, y == Y_UNRESOLVED ? 0 : y, z);
    }

    public boolean hasResolvedY() {
        return y != Y_UNRESOLVED;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        Nbt.putUUID(tag, "id", id);
        tag.putInt("x", x);
        tag.putInt("y", y);
        tag.putInt("z", z);
        tag.putInt("tier", tier);
        tag.putDouble("pop", population);
        tag.putDouble("aggro", aggression);
        tag.putInt("cooldown", expansionCooldown);
        tag.putBoolean("built", built);
        tag.putInt("spawners", spawners);
        tag.putInt("garrison", garrison);
        tag.putInt("buds", buds);
        tag.putIntArray("budY", budHeights.toIntArray());
        return tag;
    }

    public static Colony load(CompoundTag tag) {
        Colony colony = new Colony(Nbt.getUUID(tag, "id"), Nbt.getInt(tag, "x"), Nbt.getInt(tag, "y"), Nbt.getInt(tag, "z"),
                Nbt.getInt(tag, "tier"));
        colony.population = Nbt.getDouble(tag, "pop");
        colony.aggression = Nbt.getDouble(tag, "aggro");
        colony.expansionCooldown = Nbt.getInt(tag, "cooldown");
        colony.built = Nbt.getBoolean(tag, "built");
        colony.spawners = Nbt.getInt(tag, "spawners");
        colony.garrison = Nbt.getInt(tag, "garrison");
        colony.buds = Nbt.getInt(tag, "buds");
        colony.budHeights.addElements(0, Nbt.getIntArray(tag, "budY"));
        return colony;
    }

    @Override
    public String toString() {
        return String.format("colony T%d at (%d, %d) pop %.1f/%d aggro %.0f%s",
                tier, x, z, population, populationCap(), aggression,
                built ? " [built, " + (buds + 1) + " cells, " + spawners + " chambers, "
                        + garrison + "/" + garrisonCap() + " garrison]" : "");
    }
}
