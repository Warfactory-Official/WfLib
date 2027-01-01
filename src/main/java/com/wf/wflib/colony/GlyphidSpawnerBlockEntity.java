package com.wf.wflib.colony;

import com.mojang.logging.LogUtils;
import com.wf.wflib.colony.api.Colony;
import com.wf.wflib.colony.api.EntityGlyphid;
import com.wf.wflib.colony.api.GlyphidCaste;
import com.wf.wflib.colony.api.ColonySpawnEvent;
import java.util.List;
import com.wf.wflib.colony.api.GlyphidTasks;
import com.wf.wflib.colony.api.SimGlyphidManager;
import com.wf.wflib.core.api.ChunkTicketOps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.UUID;
import com.wf.wflib.colony.api.ColonyContent;
import com.wf.wflib.platform.nbt.Nbt;

public class GlyphidSpawnerBlockEntity extends BlockEntity {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** T4's 5 chambers trickle ~1 bug/s; no burst. */
    public static final int INTERVAL = 100;
    private static final double SPAWN_RANGE = 48.0;
    private static final int SCATTER = 2;
    private static final int PLACEMENT_ATTEMPTS = 8;
    /** Covers a hand-placed chamber on a mound's flank, outside the auto footprint. */
    private static final int BIND_MARGIN = 4;

    private @Nullable UUID colonyId;
    private boolean orphaned;

    public GlyphidSpawnerBlockEntity(BlockPos pos, BlockState state) {
        super(ColonyContent.GLYPHID_SPAWNER_BE.get(), pos, state);
    }

    /** Position phase-offset: chambers of one nest don't spawn on the same tick. */
    public static void serverTick(Level level, BlockPos pos, BlockState state, GlyphidSpawnerBlockEntity be) {
        if (!(level instanceof ServerLevel server)
                || Math.floorMod(server.getGameTime() + pos.asLong(), INTERVAL) != 0) {
            return;
        }
        if (server.getDifficulty() == Difficulty.PEACEFUL) {
            return;
        }
        be.hatch(server, pos);
    }

    private void hatch(ServerLevel level, BlockPos pos) {
        // Cheap check first: colony lookup scans every colony.
        if (!watched(level, pos)) {
            return;
        }
        if (!level.isPositionEntityTicking(pos)) {
            return;
        }
        Colony colony = colony(level);
        if (colony == null || colony.population < 1.0 || colony.garrison >= colony.garrisonCap()) {
            return;
        }

        defend(level, pos, colony);
    }

    /** One defender, past the interval, watcher and population gates. */
    public boolean defend(ServerLevel level, BlockPos pos, Colony colony) {
        GlyphidCaste caste = ColonySpawns.offer(level, colony, ColonySpawnEvent.Source.GARRISON, pos,
                ColonySpawns.defender(level, colony));
        if (caste == null) {
            return false;
        }
        EntityGlyphid bug = place(level, pos, colony, caste);
        if (bug == null) {
            return false;
        }
        // Colony counters are main-thread owned (ColonyManager); region worker posts the debit.
        ChunkTicketOps.run(level, () -> {
            colony.population -= 1.0;
            ColonyManager.enlist(level, colony, List.of(bug));
        });
        return true;
    }

    /** Put one defender on the floor around the chamber. */
    private @Nullable EntityGlyphid place(ServerLevel level, BlockPos pos, Colony colony, GlyphidCaste caste) {
        EntityType<EntityGlyphid> type = ColonyContent.GLYPHID.get();
        EntityDimensions size = EntityDimensions.scalable(caste.width(), caste.height());

        for (int attempt = 0; attempt < PLACEMENT_ATTEMPTS; attempt++) {
            int reach = attempt == PLACEMENT_ATTEMPTS - 1 ? 0 : SCATTER;
            int x = pos.getX() + level.random.nextInt(reach * 2 + 1) - reach;
            int z = pos.getZ() + level.random.nextInt(reach * 2 + 1) - reach;
            if (!level.hasChunk(x >> 4, z >> 4)) {
                continue;
            }
            int y = pos.getY() + 1;
            double px = x + 0.5;
            double pz = z + 0.5;
            if (!level.noCollision(size.makeBoundingBox(px, y, pz))) {
                continue;
            }

            EntityGlyphid bug = type.create(level);
            if (bug == null) {
                return null;
            }
            bug.setCaste(caste);
            bug.moveTo(px, y, pz, level.random.nextFloat() * 360F, 0F);
            bug.hasHome = true;
            bug.homeX = colony.x;
            bug.homeY = colony.hasResolvedY() ? colony.y : y;
            bug.homeZ = colony.z;
            bug.setCurrentTask(GlyphidTasks.TASK_IDLE, null);
            bug.garrison = true;
            bug.setPersistenceRequired();

            if (level.addFreshEntity(bug)) {
                return bug;
            }
        }
        return null;
    }

    /** Find this chamber's colony, binding it the first time. */
    private @Nullable Colony colony(ServerLevel level) {
        if (orphaned) {
            return null;
        }
        ColonyData registry = ColonyData.get(level);
        if (colonyId != null) {
            Colony known = registry.byId(colonyId);
            if (known == null) {
                orphaned = true;
                setChanged();
            }
            return known;
        }

        if (registry.colonies().isEmpty()) {
            // Not orphaned: a nest may still be founded here.
            return null;
        }
        BlockPos pos = getBlockPos();
        Colony owner = registry.nearestOwning(pos.getX(), pos.getZ(), BIND_MARGIN);
        if (owner == null) {
            orphaned = true;
            setChanged();
            return null;
        }
        colonyId = owner.id;
        setChanged();
        return owner;
    }

    public void onBroken(ServerLevel level) {
        Colony colony = colony(level);
        if (colony == null || colony.spawners <= 0) {
            return;
        }
        ColonyData registry = ColonyData.get(level);
        colony.spawners--;
        if (colony.spawners > 0) {
            registry.setDirty();
            return;
        }
        registry.remove(colony);
        LOGGER.debug("[wflib] {} lost its last chamber and is gone", colony);
    }

    private static boolean watched(ServerLevel level, BlockPos pos) {
        return SimGlyphidManager.watched(level, pos.getX() + 0.5, pos.getZ() + 0.5, SPAWN_RANGE);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (colonyId != null) {
            Nbt.putUUID(tag, "colony", colonyId);
        }
        tag.putBoolean("orphaned", orphaned);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        colonyId = Nbt.hasUUID(tag, "colony") ? Nbt.getUUID(tag, "colony") : null;
        orphaned = Nbt.getBoolean(tag, "orphaned");
    }
}
