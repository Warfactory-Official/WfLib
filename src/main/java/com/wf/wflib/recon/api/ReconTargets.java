package com.wf.wflib.recon.api;

import com.wf.wflib.core.api.Ground;
import com.wf.wflib.core.api.RegionLease;
import com.wf.wflib.core.api.OrderedRegistry;
import com.wf.wflib.core.api.WorldThread;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The source registry. */
public final class ReconTargets {

    /** All priority 0: {@link #collect} dedups by source id, first wins, so registration order is the semantics. */
    public static final OrderedRegistry<TargetSource> SOURCES = OrderedRegistry.create("recon", "recon.targets");

    private ReconTargets() {
    }

    public static int sourceCount() {
        return SOURCES.values().size();
    }

    /** Everything inside this volume, over face edges too, from every source, deduplicated. */
    public static List<TargetSnapshot> collect(ServerLevel level, AABB volume) {
        WorldThread.assertOn("recon target collection");
        List<TargetSnapshot> out = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        Ground ground = Ground.of(level);
        List<Interference.Area> areas = Interference.live(level);
        List<AABB> boxes = lease(level, volume);
        TargetSink sink = snapshot -> {
            if (seen.add(snapshot.sourceId())) {
                out.add(Interference.apply(ground, areas, snapshot));
            }
        };
        for (TargetSource source : SOURCES.values()) {
            for (AABB box : boxes) {
                source.collect(level, box, sink);
            }
        }
        return out;
    }

    private static List<AABB> lease(ServerLevel level, AABB volume) {
        List<AABB> boxes = Ground.of(level).areas(volume);
        for (AABB box : boxes) {
            RegionLease.leaseArea(level, box);
        }
        return boxes;
    }

    /** What each source has inside this volume, attributed to the source that produced it. */
    public static List<SourceCensus> census(ServerLevel level, AABB volume) {
        WorldThread.assertOn("recon target census");
        List<AABB> boxes = lease(level, volume);
        List<SourceCensus> out = new ArrayList<>();
        for (TargetSource source : SOURCES.values()) {
            List<TargetSnapshot> found = new ArrayList<>();
            for (AABB box : boxes) {
                source.collect(level, box, found::add);
            }
            out.add(new SourceCensus(source.getClass().getSimpleName(), found));
        }
        return out;
    }

    /**
     * One source's answer, with the source named so a report can say who produced what.
     */
    public record SourceCensus(String source, List<TargetSnapshot> found) {
    }
}
