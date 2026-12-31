package com.wf.wflib.compat.spacecore;

import com.golem.spacecore.planet.world.Crossing;
import com.golem.spacecore.planet.world.EdgeCrossing;
import com.golem.spacecore.planet.world.FaceLayout;
import com.golem.spacecore.planet.world.PlanetGeometry;
import com.golem.spacecore.planet.world.PlanetLevels;
import com.golem.spacecore.planet.world.SeamViews;
import com.golem.spacecore.planet.world.Regions;

import com.wf.wflib.core.api.EdgeConvoy;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Space Core moves entities one by one; what is joined together goes over an edge together. */
final class ConvoyCrossing extends EdgeCrossing {

    /** Longest chain looked through. */
    private static final int LINKS = 16;
    private static final Map<Level, Set<Entity>> CONVOYS = new ConcurrentHashMap<>();

    private ConvoyCrossing() {}

    static void joined(Entity entity, Level level) {
        if (entity instanceof EdgeConvoy && !level.isClientSide() && PlanetLevels.geometry(level) != null) {
            CONVOYS.computeIfAbsent(level, l -> ConcurrentHashMap.newKeySet()).add(entity);
        }
    }

    static void left(Entity entity, Level level) {
        Set<Entity> all = CONVOYS.get(level);
        if (all != null) {
            all.remove(entity);
        }
    }

    static void forget(Level level) {
        CONVOYS.remove(level);
    }

    static void tick(ServerLevel level) {
        Set<Entity> all = CONVOYS.get(level);
        PlanetGeometry g = PlanetLevels.geometry(level);
        if (all == null || g == null) {
            return;
        }
        boolean any = false;
        for (Entity e : all) {
            any |= astray(g, e);
        }
        if (!any) {
            return;
        }
        Map<Entity, List<Entity>> convoys = new LinkedHashMap<>();
        for (Entity e : all) {
            Entity leader = e.isAlive() && !e.isPassenger() ? leader(e) : null;
            if (leader != null) {
                convoys.computeIfAbsent(leader, l -> new ArrayList<>(1)).add(e);
            }
        }
        for (List<Entity> convoy : convoys.values()) {
            SeamViews.Planar over = due(g, convoy);
            if (over == null) {
                if (convoy.size() == 1 && lost(g, convoy.getFirst())) {
                    rescue(level, g, convoy.getFirst());
                }
            } else if (Regions.ACTIVE) {
                Entity first = convoy.getFirst();
                double[] to = over.apply(first.getX(), first.getZ());
                Regions.onMain(level, first.blockPosition(), () -> Regions.onMain(level,
                        BlockPos.containing(to[0], first.getY(), to[1]), () -> cross(level, g, convoy)));
            } else {
                cross(level, g, convoy);
            }
        }
    }

    private static void cross(ServerLevel level, PlanetGeometry g, List<Entity> convoy) {
        SeamViews.Planar over = due(g, convoy);
        if (over == null) {
            return;
        }
        for (Entity e : convoy) {
            if (e.isAlive() && !e.isPassenger() && e.level() == level) {
                carry(level, e, over);
            }
        }
    }

    private static boolean astray(PlanetGeometry g, Entity e) {
        return Crossing.due(g, e.getX(), e.getZ(), Crossing.THRESHOLD) != null || lost(g, e);
    }

    private static boolean lost(PlanetGeometry g, Entity e) {
        return g.layout().locate(e.getBlockX(), e.getBlockZ()).kind() == FaceLayout.Kind.VOID;
    }

    /** Null: held in place. */
    @Nullable
    private static Entity leader(Entity entity) {
        Entity at = entity;
        for (int i = 0; i < LINKS && at instanceof EdgeConvoy convoy; i++) {
            Entity next = convoy.crossesWith();
            if (next == null) {
                return at;
            }
            if (next == at) {
                return null;
            }
            at = next;
        }
        return at;
    }

    @Nullable
    private static SeamViews.Planar due(PlanetGeometry g, Collection<Entity> convoy) {
        double minX = Double.POSITIVE_INFINITY, minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
        for (Entity e : convoy) {
            minX = Math.min(minX, e.getX());
            maxX = Math.max(maxX, e.getX());
            minZ = Math.min(minZ, e.getZ());
            maxZ = Math.max(maxZ, e.getZ());
        }
        return Crossing.due(g, (minX + maxX) / 2, (minZ + maxZ) / 2, Crossing.THRESHOLD);
    }
}
