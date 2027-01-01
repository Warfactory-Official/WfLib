package com.wf.wflib.colony.api;

import com.wf.wflib.core.api.WFSystems;
import com.wf.wflib.platform.world.Levels;
import com.wf.wflib.world.api.SpawnAreas;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

import java.lang.ref.SoftReference;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.colony.ColonyConfig;
import com.wf.wflib.colony.GlyphidNest;
import com.wf.wflib.colony.glyphid.nav.NestRoutes;
import com.wf.wflib.colony.nest.NestPlan;
import com.wf.wflib.colony.nest.NestShape;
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
    /** Rooms dug beyond the first {@link GlyphidNest#FIRST_ROOMS}. */
    public int buds;
    /** {@link #buds} whose blocks are laid. */
    public int laidBuds;
    /** Fixed at the first build. */
    public volatile @Nullable NestShape nestShape;
    /** Radius of the laid nest; 0 before the first build. */
    public int nestReach;
    private volatile SoftReference<StandingPlan> plan = new SoftReference<>(null);
    /** Spawn profile drawn at founding; null only until first use on a record saved without one. */
    public volatile @Nullable ResourceLocation profile;
    /** Standing garrison per caste. Immutable, swapped whole on the main thread. */
    public volatile Map<ResourceLocation, Integer> garrisonCastes = Map.of();

    /** Last way asked for to a target in this nest; shared by its hunters. */
    public volatile @Nullable NestRoutes.Route route;

    private record StandingPlan(int laidBuds, NestPlan plan) {
    }

    public NestPlan standingPlan(Supplier<NestPlan> dig) {
        StandingPlan known = plan.get();
        if (known == null || known.laidBuds != laidBuds) {
            known = new StandingPlan(laidBuds, dig.get());
            plan = new SoftReference<>(known);
        }
        return known.plan;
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

    /** Ownership radius. */
    public int footprintRadius() {
        return nestReach > 0 ? nestReach : NestPlan.MAX_RADIUS;
    }

    public int budCap() {
        return GlyphidNest.budCap(tier);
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
        tag.putInt("spawners", spawners);
        tag.putInt("garrison", garrison);
        tag.putInt("buds", buds);
        tag.putInt("laidBuds", laidBuds);
        tag.putInt("nestReach", nestReach);
        if (nestShape != null) {
            tag.putString("nestShape", nestShape.name());
        }
        if (profile != null) {
            tag.putString("profile", profile.toString());
        }
        CompoundTag castes = new CompoundTag();
        garrisonCastes.forEach((caste, n) -> castes.putInt(caste.toString(), n));
        tag.put("garrisonCastes", castes);
        return tag;
    }

    public static Colony load(CompoundTag tag) {
        Colony colony = new Colony(Nbt.getUUID(tag, "id"), Nbt.getInt(tag, "x"), Nbt.getInt(tag, "y"), Nbt.getInt(tag, "z"),
                Nbt.getInt(tag, "tier"));
        colony.population = Nbt.getDouble(tag, "pop");
        colony.aggression = Nbt.getDouble(tag, "aggro");
        colony.expansionCooldown = Nbt.getInt(tag, "cooldown");
        colony.spawners = Nbt.getInt(tag, "spawners");
        colony.garrison = Nbt.getInt(tag, "garrison");
        colony.buds = Nbt.getInt(tag, "buds");
        colony.laidBuds = Nbt.getInt(tag, "laidBuds");
        colony.nestReach = Nbt.getInt(tag, "nestReach");
        colony.built = colony.nestReach > 0;
        if (Nbt.contains(tag, "nestShape")) {
            colony.nestShape = NestShape.valueOf(Nbt.getString(tag, "nestShape"));
        }
        if (Nbt.contains(tag, "profile")) {
            colony.profile = Ids.parse(Nbt.getString(tag, "profile"));
        }
        CompoundTag castes = Nbt.getCompound(tag, "garrisonCastes");
        Map<ResourceLocation, Integer> standing = new HashMap<>();
        for (String key : Nbt.keys(castes)) {
            standing.put(Ids.parse(key), Nbt.getInt(castes, key));
        }
        colony.garrisonCastes = Map.copyOf(standing);
        return colony;
    }

    @Override
    public String toString() {
        return String.format("colony T%d %s at (%d, %d) pop %.1f/%d aggro %.0f%s",
                tier, profile == null ? "-" : profile, x, z, population, populationCap(), aggression,
                built ? " [built, " + nestShape + ", " + (GlyphidNest.FIRST_ROOMS + laidBuds) + " rooms, " + spawners + " chambers, "
                        + garrison + "/" + garrisonCap() + " garrison]" : "");
    }
}
