package com.wf.wflib.rail.api;

import com.wf.wflib.compat.api.TerritoryVerdict;
import com.wf.wflib.rail.TunnelTerritory;
import com.wf.wflib.rail.align.AlignmentData;
import com.wf.wflib.rail.align.AlignmentEdits;
import com.wf.wflib.rail.align.AlignmentProgress;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

import java.util.List;
import java.util.UUID;

/** The surveyed routes of a dimension. Main thread. */
public final class Routes {

    private Routes() {
    }

    /** Null when there is none. */
    public static Alignment get(ServerLevel level, UUID id) {
        return AlignmentData.of(level).get(id);
    }

    /** Those {@code player} may change, and so may build. */
    public static List<Alignment> buildable(ServerPlayer player) {
        return AlignmentData.of(player.serverLevel()).all().stream()
                .filter(route -> AlignmentEdits.mayEdit(player, route)).toList();
    }

    public static void put(ServerLevel level, Alignment route) {
        AlignmentData.of(level).put(route);
    }

    public static boolean remove(ServerLevel level, UUID id) {
        return AlignmentData.of(level).remove(id);
    }

    /** Whether {@code faction} (null: none) may dig and build in the chunk of {@code pos}. */
    public static TerritoryVerdict territory(ServerLevel level, UUID faction, BlockPos pos) {
        return TunnelTerritory.verdict(level, faction, new ChunkPos(pos), pos.getY());
    }

    /** Marks a few metres of the route as built around {@code x, z}; nothing when it does not pass there. */
    public static void laid(ServerLevel level, UUID id, double x, double z) {
        Alignment route = get(level, id);
        double at = AlignmentProgress.chainageAt(route, x, z, route.designClass().clearanceWidth());
        if (!Double.isNaN(at)) {
            put(level, AlignmentEdits.applyBuild(route, at - AlignmentProgress.REPORT_HALF_WINDOW,
                    at + AlignmentProgress.REPORT_HALF_WINDOW, true, route.compile().centreline().length()));
        }
    }
}
