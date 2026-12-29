package com.wf.wflib.world.site;

import com.wf.wflib.world.api.AllocationIndex;
import com.wf.wflib.world.api.AllocationSystem;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.BooleanSupplier;

/** Every site of an index over a chunk rectangle. No chunk access: any thread. */
public final class SiteScan {

    private record Found(SiteGrouping.Key key, int x, int z) {}

    private SiteScan() {}

    /** Bounds in chunks, inclusive; null once {@code cancelled} (polled per row). Rows run on half the cores. */
    @Nullable
    public static List<ResourceSite> scan(AllocationIndex index, long seed, int minX, int minZ, int maxX, int maxZ,
            BooleanSupplier cancelled) {
        SiteGrouping grouping = new SiteGrouping();
        int threads = Math.max(1, Runtime.getRuntime().availableProcessors() / 2);
        try (ExecutorService pool = Executors.newFixedThreadPool(threads, task -> {
            Thread t = new Thread(task, "wflib-site-scan");
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            return t;
        })) {
            List<Future<List<Found>>> rows = new ArrayList<>();
            for (AllocationSystem system : index.siteSystems()) {
                int g = index.grid(system);
                for (int z = Math.floorDiv(minZ, g); z <= Math.floorDiv(maxZ, g); z++) {
                    int row = z;
                    rows.add(pool.submit(() -> cancelled.getAsBoolean() ? List.of()
                            : row(index, system, row, Math.floorDiv(minX, g), Math.floorDiv(maxX, g))));
                }
            }
            for (Future<List<Found>> row : rows) {
                for (Found f : row.get()) {
                    grouping.add(f.key(), f.x(), f.z());
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (ExecutionException e) {
            throw new IllegalStateException("resource site scan", e.getCause());
        }
        return cancelled.getAsBoolean() ? null : grouping.sites(seed);
    }

    private static List<Found> row(AllocationIndex index, AllocationSystem system, int z, int minX, int maxX) {
        int g = index.grid(system);
        List<Found> out = new ArrayList<>();
        for (int x = minX; x <= maxX; x++) {
            if (!index.mayFormSite(system, x * g, z * g)) {
                continue;
            }
            var picks = index.picks(system, x * g, z * g);
            if (picks == null) {
                continue;
            }
            for (var pick : picks) {
                if (pick.known() >= 0.0) {
                    int group = pick.quota() >= 0 ? -3 - pick.quota()
                            : pick.painted() ? pick.known() > 0.0 ? -1 : -2 : pick.rule();
                    out.add(new Found(new SiteGrouping.Key(system.id(), pick.target(), group, g, pick.known()), x, z));
                }
            }
        }
        return out;
    }
}
