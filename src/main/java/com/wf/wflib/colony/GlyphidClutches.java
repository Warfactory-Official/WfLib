package com.wf.wflib.colony;

import com.wf.wflib.colony.api.Colonies;
import com.wf.wflib.colony.api.Colony;
import com.wf.wflib.colony.api.ColonyContent;
import com.wf.wflib.colony.api.EntityGlyphid;
import com.wf.wflib.colony.api.GlyphidCastes;
import com.wf.wflib.colony.api.GlyphidEggs;
import com.wf.wflib.colony.api.SpawnProfile;
import com.wf.wflib.colony.nest.NestPlan;
import com.wf.wflib.core.api.ChunkTicketOps;
import com.wf.wflib.platform.world.Actors;
import com.wf.wflib.platform.world.Levels;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Egg clutches of a wild nest. */
final class GlyphidClutches {
    /** Robbing one ordinary egg, as a share of what sends a warband; a royal one sends it. */
    private static final double GRUDGE = 0.1;
    private static final double ALARM = 32;

    private GlyphidClutches() {
    }

    /**
     * Huddled at the end of the room furthest from its chamber.
     *
     * @param first the colony's first rooms: their deepest gets the one royal egg
     * @return the spots taken
     */
    static Set<BlockPos> lay(ServerLevel level, Colony colony, NestPlan.Room room, BlockPos hatch, List<BlockPos> floor, boolean first) {
        int count = switch (room) {
            case GUARD -> 1;
            case BROOD -> 3;
            case QUEEN -> 2;
        };
        boolean royal = room == NestPlan.Room.QUEEN && first;
        Set<BlockPos> taken = new HashSet<>();
        BlockPos anchor = floor.stream().max(Comparator.comparingDouble(hatch::distSqr)).orElse(null);
        if (anchor == null) {
            return taken;
        }
        SpawnProfile profile = ColonySpawns.profile(level, colony);
        for (BlockPos pos : floor.stream().sorted(Comparator.comparingDouble(anchor::distSqr)).limit(count + (royal ? 1 : 0)).toList()) {
            boolean queen = royal && taken.isEmpty();
            BlockState state = ColonyContent.GLYPHID_CLUTCH.get().defaultBlockState().setValue(GlyphidClutchBlock.ROYAL, queen)
                    .setValue(GlyphidClutchBlock.EGGS, queen ? 1 : 1 + level.random.nextInt(GlyphidClutchBlock.FULL));
            level.setBlock(pos, state, Block.UPDATE_CLIENTS);
            if (level.getBlockEntity(pos) instanceof GlyphidClutchBlockEntity clutch) {
                clutch.setCaste(queen ? GlyphidEggs.ROYAL_BROOD : caste(level, colony, profile));
                taken.add(pos);
            }
        }
        return taken;
    }

    private static ResourceLocation caste(ServerLevel level, Colony colony, SpawnProfile profile) {
        ResourceLocation pick = profile == null ? null
                : profile.pick(level.random, colony.tier, Evolution.of(level), caste -> 0, caste -> true, false);
        return pick == null ? GlyphidCastes.FALLBACK : pick;
    }

    static boolean alive(ServerLevel level, BlockPos pos) {
        return Colonies.owning(level, pos) != null;
    }

    /** Every defender in earshot turns on the thief; the colony remembers. */
    static void robbed(ServerLevel level, BlockPos pos, Player thief, int eggs, boolean royal) {
        Levels.sound(level, pos.getCenter(), ColonyContent.GLYPHID_SPLAT.get(), SoundSource.BLOCKS, 0.8F, 1.2F);
        Colony colony = Colonies.owning(level, pos);
        if (colony == null) {
            return;
        }
        double anger = ColonyConfig.strikeThreshold() * (royal ? 1 : GRUDGE * eggs);
        ChunkTicketOps.run(level, () -> {
            colony.aggression += anger;
            ColonyData.get(level).setDirty();
        });
        if (Actors.mortal(thief)) {
            level.getEntitiesOfClass(EntityGlyphid.class, new AABB(pos).inflate(ALARM),
                    bug -> bug.garrison && bug.homeX == colony.x && bug.homeZ == colony.z).forEach(bug -> bug.setTarget(thief));
        }
    }
}
