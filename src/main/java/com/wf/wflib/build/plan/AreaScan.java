package com.wf.wflib.build.plan;

import com.wf.wflib.build.Placement;
import com.wf.wflib.build.SiteRules;
import com.wf.wflib.build.api.BlockSettings;
import com.wf.wflib.build.api.Blueprint;
import com.wf.wflib.build.api.BlueprintFormat.BlueprintException;
import com.wf.wflib.build.api.WorkPlan;
import com.wf.wflib.compat.api.TerritoryVerdict;
import com.wf.wflib.recon.api.ReconOwners;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.neoforge.common.Tags;

import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The world inside a {@link BlueprintArea}, as a {@link Blueprint}. */
public final class AreaScan {

    private static final int REACH = 32;

    private AreaScan() {
    }

    public static Blueprint of(ServerPlayer player, BlueprintArea area, String name) throws BlueprintException {
        ServerLevel level = player.serverLevel();
        BoundingBox box = area.box();
        if (!area.closed()) {
            throw new BlueprintException("no area selected");
        }
        BlueprintConfig.limits().check(box.getXSpan(), box.getYSpan(), box.getZSpan());
        if (!area.level().equals(level.dimension())
                || !box.inflatedBy(REACH).isInside(player.blockPosition())
                || !level.hasChunksAt(box.minX(), box.minZ(), box.maxX(), box.maxZ())) {
            throw new BlueprintException("too far from the area");
        }
        // Another faction's base is not to be read off its walls.
        TerritoryVerdict verdict = SiteRules.survey(level, ReconOwners.owningEntity(player), box);
        if (!verdict.allowed()) {
            throw new BlueprintException(verdict.reason());
        }

        Map<BlockState, Integer> palette = new LinkedHashMap<>();
        palette.put(Blocks.AIR.defaultBlockState(), 0);
        Map<BlockState, Integer> seen = new IdentityHashMap<>();
        int width = box.getXSpan();
        int depth = box.getZSpan();
        int[] cells = new int[width * box.getYSpan() * depth];
        int blockEntities = 0;
        Int2ObjectMap<String> settings = new Int2ObjectOpenHashMap<>();
        // Ores read as the rock around them, or a blueprint would be an x-ray.
        BlockState rock = Blocks.STONE.defaultBlockState();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int bottom = Math.max(box.minY(), level.getMinBuildHeight());
        int top = Math.min(box.maxY(), level.getMaxBuildHeight() - 1);
        for (int y = bottom; y <= top; y++) {
            for (int z = box.minZ(); z <= box.maxZ(); z++) {
                int row = ((y - box.minY()) * depth + z - box.minZ()) * width - box.minX();
                for (int x = box.minX(); x <= box.maxX(); ) {
                    int end = Math.min(box.maxX(), x | 15);
                    LevelChunk chunk = level.getChunk(x >> 4, z >> 4);
                    LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
                    if (section.hasOnlyAir()) {
                        x = end + 1;
                        continue;
                    }
                    for (; x <= end; x++) {
                        BlockState state = section.getBlockState(x & 15, y & 15, z & 15);
                        if (state.isAir()) {
                            continue;
                        }
                        if (state.is(Tags.Blocks.ORES)) {
                            state = rock;
                        } else if (state.is(Tags.Blocks.STONES)) {
                            rock = state;
                        }
                        Integer cell = seen.get(state);
                        if (cell == null) {
                            cell = (Placement.derived(state) || WorkPlan.itemFor(state) != null)
                                    && state.getDestroySpeed(level, pos.set(x, y, z)) >= 0
                                    ? palette.computeIfAbsent(Placement.plain(state), s -> palette.size()) : 0;
                            seen.put(state, cell);
                        }
                        if (cell != 0) {
                            cells[row + x] = cell;
                            if (state.hasBlockEntity()) {
                                blockEntities++;
                                String text = BlockSettings.of(level, pos.set(x, y, z));
                                if (text != null) {
                                    if (text.length() > BlockSettings.MAX) {
                                        throw new BlueprintException("too many settings on the block at " + pos.toShortString());
                                    }
                                    settings.put(row + x, text);
                                }
                            }
                        }
                    }
                }
            }
        }
        return new Blueprint(BlueprintCode.cleanName(name), new Vec3i(box.getXSpan(), box.getYSpan(), box.getZSpan()),
                List.copyOf(palette.keySet()), cells, blockEntities, 0, settings);
    }
}
