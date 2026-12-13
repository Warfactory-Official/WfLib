package com.wf.wflib.world.preview;

import com.wf.wflib.world.api.AllocationIndex;
import com.wf.wflib.world.api.AllocationSystem;
import com.wf.wflib.world.api.AllocationSystems;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Resource allocation as preview fields: {@code alloc/pick/<system>} (first pick per chunk cell, label
 * index; -1 = stock roll), {@code alloc/rule/<i>}, {@code alloc/richness/<i>}, {@code alloc/zone/<name>}.
 */
final class AllocationLayer {

    static final String PREFIX = "alloc/";

    interface Sampler {
        float at(int x, int z, Labels labels);
    }

    /** Pick label table of one tile. */
    static final class Labels {
        private final Map<String, Integer> index = new LinkedHashMap<>();

        synchronized int of(String label) {
            return index.computeIfAbsent(label, k -> index.size());
        }

        synchronized List<String> list() {
            return List.copyOf(index.keySet());
        }
    }

    private final AllocationIndex index;

    private AllocationLayer(AllocationIndex index) {
        this.index = index;
    }

    @Nullable
    static AllocationLayer of(PreviewSource src) {
        AllocationIndex index = src.allocation();
        return index == null || index.isEmpty() ? null : new AllocationLayer(index);
    }

    static boolean is(String field) {
        return field.startsWith(PREFIX);
    }

    List<String> ids() {
        List<String> out = new ArrayList<>();
        for (AllocationSystem s : AllocationSystems.all()) {
            if (index.decides(s)) {
                out.add(PREFIX + "pick/" + s.id());
            }
        }
        for (int i = 0; i < index.ruleCount(); i++) {
            out.add(PREFIX + "rule/" + i);
            out.add(PREFIX + "richness/" + i);
        }
        index.zoneNames().stream().sorted().forEach(z -> out.add(PREFIX + "zone/" + z));
        return out;
    }

    Sampler sampler(String field) {
        String rest = field.substring(PREFIX.length());
        int slash = rest.indexOf('/');
        String kind = rest.substring(0, slash);
        String arg = rest.substring(slash + 1);
        return switch (kind) {
            case "pick" -> {
                AllocationSystem system = AllocationSystems.byId(arg);
                if (system == null) {
                    throw new IllegalArgumentException("unknown resource system " + arg);
                }
                yield (x, z, labels) -> {
                    var picks = index.picks(system, Math.floorDiv(x, 16), Math.floorDiv(z, 16));
                    return picks == null || picks.isEmpty() ? -1.0F : labels.of(picks.getFirst().target());
                };
            }
            case "rule", "richness" -> {
                int i = Integer.parseInt(arg);
                int which = kind.equals("rule") ? 0 : 1;
                yield (x, z, labels) -> (float) index.rule(i, x, z)[which];
            }
            case "zone" -> (x, z, labels) -> (float) index.zone(arg, x, z);
            default -> throw new IllegalArgumentException("unknown allocation field " + field);
        };
    }

    /** Every deciding system's picks at the column's chunk. */
    List<String> describe(int x, int z) {
        List<String> out = new ArrayList<>();
        for (AllocationSystem s : AllocationSystems.all()) {
            if (!index.decides(s)) {
                continue;
            }
            var picks = index.picks(s, Math.floorDiv(x, 16), Math.floorDiv(z, 16));
            StringBuilder b = new StringBuilder(s.id()).append(": ");
            if (picks == null) {
                b.append("stock");
            } else {
                for (int i = 0; i < picks.size(); i++) {
                    var p = picks.get(i);
                    b.append(i > 0 ? ", " : "").append(p.target().isEmpty() ? "(empty)" : p.target())
                            .append(String.format(" x%.2f", p.richness())).append(p.painted() ? " painted" : "");
                }
            }
            out.add(b.toString());
        }
        return out;
    }
}
