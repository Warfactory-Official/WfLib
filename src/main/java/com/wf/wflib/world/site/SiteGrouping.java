package com.wf.wflib.world.site;

import com.wf.wflib.world.alloc.AllocationHash;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Marked cells -> sites. Cells of one {@link Key} within {@link #GAP} chunks (Chebyshev, at least the neighbouring
 * cell) are one site.
 */
public final class SiteGrouping {

    /** Chunks. */
    public static final int GAP = 8;
    private static final int IDS = 1_000_000;

    /** {@code group}: rule or paint the cells came from; {@code known}: chance a site is known. */
    public record Key(String system, String target, int group, int grid, double known) implements Comparable<Key> {

        private static final Comparator<Key> ORDER = Comparator.comparing(Key::system).thenComparing(Key::target)
                .thenComparingInt(Key::group);

        @Override
        public int compareTo(Key o) {
            return ORDER.compare(this, o);
        }
    }

    private final Map<Key, LongArrayList> cells = new TreeMap<>();

    public void add(Key key, int cellX, int cellZ) {
        cells.computeIfAbsent(key, k -> new LongArrayList()).add(pack(cellX, cellZ));
    }

    /** Deterministic in the set of added cells; ids are a hash of system, target and the site's first cell. */
    public List<ResourceSite> sites(long seed) {
        List<ResourceSite> out = new ArrayList<>();
        var ids = new it.unimi.dsi.fastutil.ints.IntOpenHashSet();
        cells.forEach((key, list) -> {
            long[] order = list.toLongArray();
            // z then x: pack() keeps z high and both halves order-preserving
            it.unimi.dsi.fastutil.longs.LongArrays.radixSort(order);
            LongOpenHashSet open = new LongOpenHashSet(order);
            int reach = Math.max(1, GAP / key.grid());
            LongArrayList site = new LongArrayList();
            for (long start : order) {
                if (!open.remove(start)) {
                    continue;
                }
                site.clear();
                site.add(start);
                for (int head = 0; head < site.size(); head++) {
                    int x = x(site.getLong(head));
                    int z = z(site.getLong(head));
                    for (int dz = -reach; dz <= reach; dz++) {
                        for (int dx = -reach; dx <= reach; dx++) {
                            long next = pack(x + dx, z + dz);
                            if (open.remove(next)) {
                                site.add(next);
                            }
                        }
                    }
                }
                out.add(site(seed, key, x(start), z(start), site, ids));
            }
        });
        return out;
    }

    private static ResourceSite site(long seed, Key key, int anchorX, int anchorZ, LongArrayList site,
            it.unimi.dsi.fastutil.ints.IntOpenHashSet ids) {
        double sx = 0;
        double sz = 0;
        for (int i = 0; i < site.size(); i++) {
            sx += x(site.getLong(i));
            sz += z(site.getLong(i));
        }
        double span = key.grid() * 16.0;
        double cx = (sx / site.size() + 0.5) * span;
        double cz = (sz / site.size() + 0.5) * span;
        double far = 0;
        for (int i = 0; i < site.size(); i++) {
            double dx = (x(site.getLong(i)) + 0.5) * span - cx;
            double dz = (z(site.getLong(i)) + 0.5) * span - cz;
            far = Math.max(far, dx * dx + dz * dz);
        }
        String name = key.system() + "/" + key.target();
        int id = (int) Math.floorMod(AllocationHash.hash(0L, AllocationHash.salt("site/" + name), anchorX, anchorZ),
                (long) IDS);
        while (!ids.add(id)) {
            id = (id + 1) % IDS;
        }
        boolean known = AllocationHash.unit(AllocationHash.hash(seed, AllocationHash.salt("known/" + name), anchorX,
                anchorZ)) < key.known();
        return new ResourceSite(id, key.system(), key.target(), (int) Math.floor(cx), (int) Math.floor(cz),
                (int) Math.ceil(Math.sqrt(far) + span / 2.0), site.size(), known);
    }

    private static long pack(int x, int z) {
        return (long) z << 32 | (x ^ Integer.MIN_VALUE) & 0xFFFFFFFFL;
    }

    private static int x(long packed) {
        return (int) packed ^ Integer.MIN_VALUE;
    }

    private static int z(long packed) {
        return (int) (packed >> 32);
    }
}
