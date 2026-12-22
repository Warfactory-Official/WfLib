package com.wf.wflib.world.preview;

import com.wf.wflib.world.road.RoadRegistries;

import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/** Road network polylines of one dimension, from the {@code wflib/road_network} registry. */
public final class PreviewRoads {

    /** Block coords; {@code track} = link kind "track". */
    public record Line(int[] x, int[] z, boolean track) {}

    private PreviewRoads() {}

    public static List<Line> of(RegistryAccess registries, ResourceKey<Level> dimension) {
        List<Line> out = new ArrayList<>();
        registries.registry(RoadRegistries.ROAD_NETWORK).ifPresent(r -> r.forEach(net -> {
            if (!net.dimension().equals(dimension)) {
                return;
            }
            for (var link : net.links()) {
                int n = link.pointCount();
                int[] x = new int[n];
                int[] z = new int[n];
                for (int i = 0; i < n; i++) {
                    x[i] = link.x(i);
                    z[i] = link.z(i);
                }
                out.add(new Line(x, z, link.kind().equals("track")));
            }
        }));
        return out;
    }
}
