package com.wf.wflib.colony.api;

import com.wf.wflib.colony.ColonyConfig;
import com.wf.wflib.colony.ColonyData;
import com.wf.wflib.colony.ColonyManager;
import com.wf.wflib.colony.ColonySpawns;
import com.wf.wflib.colony.Evolution;
import com.wf.wflib.platform.world.Actors;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Colonies for other mods. Server thread. */
public final class Colonies {

    private static final int SCATTER = 3;
    private static final int PLACEMENT_ATTEMPTS = 24;

    private Colonies() {
    }

    public static @Nullable Colony byId(ServerLevel level, UUID id) {
        return ColonyData.get(level).byId(id);
    }

    public static @Nullable Colony nearest(ServerLevel level, double x, double z) {
        return ColonyData.get(level).nearest(x, z);
    }

    /** The colony whose nest reaches {@code pos}. */
    public static @Nullable Colony owning(ServerLevel level, BlockPos pos) {
        return ColonyData.get(level).nearestOwning(pos.getX(), pos.getZ(), 0);
    }

    /** Loaded, switched-on spawn profiles. */
    public static List<ResourceLocation> profiles() {
        return GlyphidCastes.table().profiles().stream().map(SpawnProfile::id).toList();
    }

    /** The profile the colony spawns from; null if none matches it (it then fields {@link GlyphidCastes#FALLBACK}). */
    public static @Nullable ResourceLocation profile(ServerLevel level, Colony colony) {
        SpawnProfile profile = ColonySpawns.profile(level, colony);
        return profile == null ? null : profile.id();
    }

    /**
     * Standing bugs stay; new spawns follow the new profile.
     *
     * @throws IllegalArgumentException unknown or switched-off profile
     */
    public static void setProfile(ServerLevel level, Colony colony, ResourceLocation profile) {
        require(profile);
        colony.profile = profile;
        ColonyData.get(level).setDirty();
    }

    /** Expected share per caste of a full garrison at the current evolution; sums to 1. */
    public static Map<ResourceLocation, Float> expectedMix(ServerLevel level, Colony colony) {
        SpawnProfile profile = ColonySpawns.profile(level, colony);
        if (profile == null) {
            return Map.of(GlyphidCastes.FALLBACK, 1.0F);
        }
        int size = colony.garrisonCap() > 0 ? colony.garrisonCap() : ColonyConfig.garrisonPerChamber() * (1 + colony.tier);
        return profile.expected(colony.tier, Evolution.of(level), size);
    }

    /**
     * Found a colony regardless of the safe radius, frontier, spacing and colony ceiling.
     *
     * @param ground first air block above the ground the nest stands on; built at once if every chunk within
     *               reach is loaded, otherwise when they are
     * @param profile null => drawn as for a natural colony
     * @param tier capped at {@code colonies.maxTier}
     * @throws IllegalArgumentException unknown profile or negative tier
     */
    public static Colony found(ServerLevel level, BlockPos ground, @Nullable ResourceLocation profile, int tier) {
        if (tier < 0) {
            throw new IllegalArgumentException("negative tier: " + tier);
        }
        if (profile != null) {
            require(profile);
        }
        return ColonyManager.create(level, ground, profile, Math.min(tier, ColonyConfig.maxTier()));
    }

    /**
     * Spawn exactly these castes around {@code pos}, at its height, homed on {@code colony}. No population is spent.
     *
     * @param garrison true => persistent defenders, counted against the garrison cap; false => despawn like a warband
     * @return the bugs spawned; short if the event cancelled one or no free space was found
     * @throws IllegalArgumentException unknown caste, before anything spawns
     */
    public static List<EntityGlyphid> spawn(ServerLevel level, Colony colony, BlockPos pos, List<ResourceLocation> castes,
                                            boolean garrison) {
        List<GlyphidCaste> wanted = new ArrayList<>(castes.size());
        for (ResourceLocation id : castes) {
            GlyphidCaste caste = GlyphidCastes.get(id);
            if (caste == null) {
                throw new IllegalArgumentException("unknown caste " + id);
            }
            wanted.add(caste);
        }
        List<EntityGlyphid> out = new ArrayList<>(wanted.size());
        for (GlyphidCaste asked : wanted) {
            GlyphidCaste caste = ColonySpawns.offer(level, colony, ColonySpawnEvent.Source.API, pos, asked);
            EntityGlyphid bug = caste == null ? null : place(level, colony, pos, caste, garrison, false);
            if (bug != null) {
                out.add(bug);
            }
        }
        if (garrison && !out.isEmpty()) {
            ColonyManager.enlist(level, colony, out);
        }
        return out;
    }

    /** @param force no free space => at {@code pos} all the same */
    static @Nullable EntityGlyphid place(ServerLevel level, @Nullable Colony colony, BlockPos pos, GlyphidCaste caste,
                                         boolean garrison, boolean force) {
        EntityGlyphid bug = ColonyContent.newGlyphid(level);
        if (bug == null) {
            return null;
        }
        bug.setCaste(caste);
        for (int attempt = 0; attempt < PLACEMENT_ATTEMPTS; attempt++) {
            boolean last = force && attempt == PLACEMENT_ATTEMPTS - 1;
            int x = pos.getX() + (attempt == 0 || last ? 0 : level.random.nextInt(SCATTER * 2 + 1) - SCATTER);
            int z = pos.getZ() + (attempt == 0 || last ? 0 : level.random.nextInt(SCATTER * 2 + 1) - SCATTER);
            Actors.place(bug, x + 0.5, pos.getY(), z + 0.5, level.random.nextFloat() * 360F);
            if (!last && (!level.hasChunk(x >> 4, z >> 4) || !level.noCollision(bug.getBoundingBox()))) {
                continue;
            }
            if (colony != null) {
                bug.hasHome = true;
                bug.homeX = colony.x;
                bug.homeY = colony.hasResolvedY() ? colony.y : pos.getY();
                bug.homeZ = colony.z;
            }
            bug.setCurrentTask(GlyphidTasks.TASK_IDLE, null);
            bug.garrison = garrison;
            if (garrison) {
                bug.setPersistenceRequired();
            }
            return level.addFreshEntity(bug) ? bug : null;
        }
        return null;
    }

    private static void require(ResourceLocation profile) {
        if (GlyphidCastes.table().profile(profile) == null) {
            throw new IllegalArgumentException("unknown spawn profile " + profile);
        }
    }
}
