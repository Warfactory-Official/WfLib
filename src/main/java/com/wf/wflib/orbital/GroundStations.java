package com.wf.wflib.orbital;

import com.wf.wflib.core.api.Ground;
import com.wf.wflib.recon.api.ReconNet;
import com.wf.wflib.recon.api.ReconNetwork;
import com.wf.wflib.recon.api.GridNode;
import com.wf.wflib.recon.api.ReconGrid;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;

final class GroundStations {

    private GroundStations() {
    }

    static List<BlockPos> of(ServerLevel level, long netId) {
        ReconGrid grid = ReconNet.grid(level, netId);
        if (grid == null) {
            return List.of();
        }
        List<BlockPos> out = new ArrayList<>();
        for (GridNode node : grid.nodes()) {
            if (node.root() && node.online()) {
                out.add(node.pos());
            }
        }
        return out;
    }

    static boolean inView(ServerLevel level, long netId, double x, double z, double range) {
        ReconGrid grid = ReconNet.grid(level, netId);
        if (grid == null) {
            return false;
        }
        double rangeSq = range * range;
        Ground ground = Ground.of(level);
        for (GridNode node : grid.nodes()) {
            if (!node.root() || !node.online()) {
                continue;
            }
            if (ground.horizontalSq(x, z, node.pos().getX() + 0.5, node.pos().getZ() + 0.5) <= rangeSq) {
                return true;
            }
        }
        return false;
    }

    static boolean jammedAt(ServerLevel level, long netId, double x, double z) {
        Ground ground = Ground.of(level);
        for (ReconNetwork net : ReconNet.networks(level)) {
            if (net.netId() == netId) {
                continue;
            }
            for (GridNode node : net.grid().nodes()) {
                if (!node.jamming() || !node.online()) {
                    continue;
                }
                if (ground.horizontalSq(x, z, node.pos().getX() + 0.5, node.pos().getZ() + 0.5) <= OrbitalConfig.jammerRange() * OrbitalConfig.jammerRange()) {
                    return true;
                }
            }
        }
        return false;
    }

    static double nearest(ServerLevel level, long netId, double x, double z) {
        ReconGrid grid = ReconNet.grid(level, netId);
        if (grid == null) {
            return Double.MAX_VALUE;
        }
        double best = Double.MAX_VALUE;
        Ground ground = Ground.of(level);
        for (GridNode node : grid.nodes()) {
            if (!node.root() || !node.online()) {
                continue;
            }
            best = Math.min(best,
                    Math.sqrt(ground.horizontalSq(x, z, node.pos().getX() + 0.5, node.pos().getZ() + 0.5)));
        }
        return best;
    }
}
