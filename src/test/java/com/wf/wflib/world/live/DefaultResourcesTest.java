package com.wf.wflib.world.live;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wf.wflib.world.api.ResourceGenerator;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

class DefaultResourcesTest {

    private static final String RULES = """
            {"zones": {}, "rules": [
              {"name": "clumps", "system": "x:vein", "mode": "assign", "base": 0,
               "mix": [{"target": "a", "share": 0.5}, {"target": "b", "share": 0.5}]},
              {"name": "vein off", "system": "x:vein", "targets": ["*"], "base": 0},
              {"name": "a sites", "system": "x:deposit", "mode": "assign", "count": 2, "targets": ["c"]},
              {"name": "thinning", "system": "x:deposit", "mode": "assign", "targets": [""], "base": 0.5},
              {"name": "deposit off", "system": "x:deposit", "targets": ["*"], "base": 0},
              {"name": "fluid", "system": "x:fluid", "mode": "assign", "targets": ["d"]},
              {"name": "fluid off", "system": "x:fluid", "targets": ["e"], "base": 0}
            ]}""";

    private static List<String> names(Map<String, Set<String>> ids) {
        JsonObject out = DefaultResources.prune(JsonParser.parseString(RULES).getAsJsonObject(), ids);
        return out.getAsJsonArray("rules").asList().stream().map(r -> r.getAsJsonObject().get("name").getAsString())
                .toList();
    }

    @Test
    void completeCatalogKeepsAll() {
        assertEquals(7, names(Map.of("x:vein", Set.of("a", "b"), "x:deposit", Set.of("c"), "x:fluid",
                Set.of("d", "e"))).size());
    }

    @Test
    void partialMixStays() {
        JsonObject out = DefaultResources.prune(JsonParser.parseString(RULES).getAsJsonObject(),
                Map.of("x:vein", Set.of("b")));
        assertEquals("[{\"target\":\"b\",\"share\":0.5}]",
                out.getAsJsonArray("rules").get(0).getAsJsonObject().get("mix").toString());
    }

    @Test
    void emptiedSystemKeepsItsStockRoll() {
        assertEquals(List.of(), names(Map.of("x:fluid", Set.of())));
    }

    @Test
    void noGeneratorSupplies() {
        ResourceGenerator none = generator(null);
        assertNull(DefaultResources.of(List.of(none), new JsonObject(), Map.of()));
        assertNull(DefaultResources.of(List.of(), new JsonObject(), Map.of()));
    }

    @Test
    void failureIsContained() {
        assertNull(DefaultResources.of(List.of(generator(new IllegalStateException("boom"))), new JsonObject(),
                Map.of()));
    }

    private static ResourceGenerator generator(RuntimeException failure) {
        return new ResourceGenerator() {
            @Override
            public String name() {
                return "test";
            }

            @Override
            public String hint() {
                return "";
            }

            @Override
            public JsonObject defaultParams() {
                return new JsonObject();
            }

            @Override
            public JsonObject defaultResources(JsonObject catalog) {
                if (failure != null) {
                    throw failure;
                }
                return null;
            }

            @Override
            public Result generate(JsonObject params, JsonObject catalog, List<String> seeds) {
                throw new UnsupportedOperationException();
            }

            @Override
            public List<String> thumbnailZones() {
                return List.of();
            }

            @Override
            public String legend() {
                return "";
            }
        };
    }
}
