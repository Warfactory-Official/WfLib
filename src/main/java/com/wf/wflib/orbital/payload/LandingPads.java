package com.wf.wflib.orbital.payload;

import com.wf.wflib.core.api.Ground;
import com.wf.wflib.recon.api.ReconNet;
import com.wf.wflib.recon.api.GridNode;
import com.wf.wflib.recon.api.ReconGrid;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public final class LandingPads {

    public static final String LABEL = "pad";

    private LandingPads() {
    }

    @Nullable
    public static Vec3 nearest(ServerLevel level, long netId, double x, double z, double range) {
        ReconGrid grid = ReconNet.grid(level, netId);
        if (grid == null) {
            return null;
        }
        Vec3 best = null;
        double bestSq = range * range;
        Ground ground = Ground.of(level);
        for (GridNode node : grid.nodes()) {
            if (!LABEL.equals(node.label()) || !node.online()) {
                continue;
            }
            double distSq = ground.horizontalSq(x, z, node.pos().getX() + 0.5, node.pos().getZ() + 0.5);
            if (distSq <= bestSq) {
                bestSq = distSq;
                best = new Vec3(node.pos().getX() + 0.5, node.pos().getY() + 1.0, node.pos().getZ() + 0.5);
            }
        }
        return best;
    }
}
