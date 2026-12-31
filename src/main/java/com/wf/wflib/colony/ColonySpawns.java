package com.wf.wflib.colony;

import com.wf.wflib.colony.api.Colony;
import com.wf.wflib.colony.api.ColonySpawnEvent;
import com.wf.wflib.colony.api.GlyphidCaste;
import com.wf.wflib.colony.api.GlyphidCastes;
import com.wf.wflib.colony.api.SpawnProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;
import com.wf.wflib.platform.event.Events;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.world.Levels;

/** A level's colonies against the loaded spawn profiles. */
public final class ColonySpawns {

    private ColonySpawns() {
    }

    /**
     * The colony's saved profile; drawn and saved on first use. A saved profile the pack no longer has is kept on the
     * record and stood in for by a fresh draw.
     */
    public static @Nullable SpawnProfile profile(ServerLevel level, Colony colony) {
        ResourceLocation saved = colony.profile;
        if (saved != null) {
            SpawnProfile known = GlyphidCastes.table().profile(saved);
            if (known != null) {
                return known;
            }
        }
        SpawnProfile drawn = SpawnProfile.choose(GlyphidCastes.table().profiles(), site(level, colony.x, colony.z, colony.tier),
                level.getSeed(), colony.x, colony.z);
        if (saved == null && drawn != null) {
            colony.profile = drawn.id();
            ColonyData.get(level).setDirty();
        }
        return drawn;
    }

    static SpawnProfile.Site site(ServerLevel level, int x, int z, int tier) {
        return new SpawnProfile.Site(tier, Colony.distanceFromSpawn(level, x, z), Evolution.of(level),
                Ids.of(level.dimension()), Levels.surfaceBiome(level, x, z));
    }

    /** The next bug a garrison is short of. */
    static GlyphidCaste defender(ServerLevel level, Colony colony) {
        SpawnProfile profile = profile(level, colony);
        ResourceLocation pick = profile == null ? null : profile.pick(level.random, colony.tier, Evolution.of(level),
                caste -> colony.garrisonCastes.getOrDefault(caste, 0), caste -> true, true);
        return pick == null ? GlyphidCastes.fallback() : GlyphidCastes.get(pick);
    }

    /** @return the caste to spawn, or null if a listener cancelled */
    public static @Nullable GlyphidCaste offer(ServerLevel level, @Nullable Colony colony, ColonySpawnEvent.Source source,
                                               BlockPos pos, GlyphidCaste caste) {
        ColonySpawnEvent event = Events.post(new ColonySpawnEvent(level, colony, source, pos, caste));
        return event.isCancelled() ? null : event.caste();
    }
}
