package com.wf.wflib.recon.api;

import com.wf.wflib.core.api.Turn;
import com.wf.wflib.core.api.Ground;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Turning a contact back into something you can shoot. */
public final class TrackResolver {

    /** Blocks of search box even for a perfect track. */
    private static final double MIN_BOX = 2.0;

    private TrackResolver() {
    }

    /**
     * @param maxError the widest search this sensor will accept. Past it the track is not a firing solution,
     *      and returning null is the correct answer rather than a failure.
     * @return the best candidate at the track's predicted position, or null if the track cannot be resolved.
     */
    @Nullable
    public static <T extends Entity> T resolve(ServerLevel level, Class<T> type, Track track,
                                               double maxError, Predicate<T> filter) {
        long now = level.getGameTime();
        double error = track.predictedError(now);
        if (error > maxError) {
            return null;
        }
        Ground ground = Ground.of(level);
        Turn there = ground.leaving(track.x(), track.z(), track.predictedX(now), track.predictedZ(now));
        double x = there.x(track.predictedX(now), track.predictedZ(now));
        double y = track.predictedY(now);
        double z = there.z(track.predictedX(now), track.predictedZ(now));
        double box = Math.max(MIN_BOX, error);

        List<T> candidates = new ArrayList<>();
        for (AABB area : ground.areas(new AABB(x - box, y - box, z - box, x + box, y + box, z + box))) {
            candidates.addAll(level.getEntitiesOfClass(type, area, filter));
        }
        T best = null;
        double bestSq = Double.MAX_VALUE;
        for (int i = 0; i < candidates.size(); i++) {
            T candidate = candidates.get(i);
            double dy = candidate.getY() - y;
            double distSq = ground.horizontalSq(x, z, candidate.getX(), candidate.getZ()) + dy * dy;
            if (distSq < bestSq) {
                bestSq = distSq;
                best = candidate;
            }
        }
        return best;
    }
}
