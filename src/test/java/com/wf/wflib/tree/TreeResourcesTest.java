package com.wf.wflib.tree;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wf.wflib.tree.api.WFWood;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

class TreeResourcesTest {
    private static final Path ROOT = Path.of("src/main/resources");
    private static final String BASE_64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    private static final List<String> BLOCKS = List.of("%s_log", "stripped_%s_log", "%s_planks", "%s_leaves", "%s_sapling");
    private static final List<String> DT_BLOCKS =
            List.of("%s_branch", "stripped_%s_branch", "dynamic_%s_leaves", "dynamic_%s_sapling");
    private static final List<String> PER_WOOD = List.of(
            "assets/wflib/models/item/%s_seed.json",
            "assets/wflib/models/item/%s_branch.json",
            "assets/wflib/models/block/%s_branch.json",
            "assets/wflib/models/block/stripped_%s_branch.json",
            "assets/wflib/models/block/saplings/%s.json",
            "data/wflib/loot_table/blocks/dynamic_%s_leaves.json",
            "data/wflib/loot_table/trees/leaves/%s.json",
            "data/wflib/loot_table/trees/voluntary/%s.json",
            "data/wflib/loot_table/trees/branches/%s.json",
            "data/wflib/loot_table/trees/branches/stripped_%s.json",
            "data/wflib/recipe/%s_planks.json",
            "data/wflib/tags/block/%s_logs.json",
            "data/wflib/tags/item/%s_logs.json",
            "data/wflib/worldgen/configured_feature/tree/%s.json",
            "trees/wflib/families/%s.json",
            "trees/wflib/species/%s.json",
            "trees/wflib/leaves_properties/%s.json",
            "trees/wflib/jo_codes/%s.txt");

    @Test
    void everyWoodHasItsFiles() throws IOException {
        JsonObject lang = JsonParser.parseString(Files.readString(ROOT.resolve("assets/wflib/lang/en_us.json")))
                .getAsJsonObject();
        List<String> missing = new ArrayList<>();
        for (WFWood wood : WFWood.values()) {
            String id = wood.id();
            List<String> files = new ArrayList<>();
            PER_WOOD.forEach(f -> files.add(f.formatted(id)));
            for (String pattern : BLOCKS) {
                String block = pattern.formatted(id);
                files.add("assets/wflib/blockstates/" + block + ".json");
                files.add("assets/wflib/models/item/" + block + ".json");
                files.add("data/wflib/loot_table/blocks/" + block + ".json");
                key(lang, "block.wflib." + block, missing);
            }
            DT_BLOCKS.forEach(p -> files.add("assets/wflib/blockstates/" + p.formatted(id) + ".json"));
            files.stream().filter(f -> !Files.isRegularFile(ROOT.resolve(f))).forEach(missing::add);
            key(lang, "block.wflib." + id + "_branch", missing);
            key(lang, "block.wflib.stripped_" + id + "_branch", missing);
            key(lang, "item.wflib." + id + "_seed", missing);
            key(lang, "species.wflib." + id, missing);
        }
        Assertions.assertEquals(List.of(), missing);
    }

    @Test
    void everyJsonParses() throws IOException {
        for (String dir : List.of("assets/wflib/blockstates", "assets/wflib/models", "data", "trees")) {
            try (Stream<Path> files = Files.walk(ROOT.resolve(dir))) {
                for (Path file : (Iterable<Path>) files.filter(f -> f.toString().endsWith(".json"))::iterator) {
                    String text = Files.readString(file);
                    Assertions.assertDoesNotThrow(() -> JsonParser.parseString(text), file.toString());
                }
            }
        }
    }

    /** DT joins every pair of adjacent branches and discards looped trees in worldgen. */
    @Test
    void worldgenShapesHaveNoTouchingBranches() throws IOException {
        List<String> looped = new ArrayList<>();
        for (WFWood wood : WFWood.values()) {
            for (String line : Files.readAllLines(ROOT.resolve("trees/wflib/jo_codes/" + wood.id() + ".txt"))) {
                if (touches(line.substring(line.indexOf(':') + 1))) {
                    looped.add(wood.id() + " " + line);
                }
            }
        }
        Assertions.assertEquals(List.of(), looped);
    }

    private static boolean touches(String code) {
        Map<BlockPos, BlockPos> parents = new HashMap<>();
        Deque<BlockPos> forks = new ArrayDeque<>();
        BlockPos at = BlockPos.ZERO;
        parents.put(at, at);
        for (int i = 0; i < code.length() * 2; i++) {
            int six = BASE_64.indexOf(code.charAt(i / 2));
            int step = i % 2 == 0 ? six >> 3 : six & 7;
            if (step == 6) {
                forks.push(at);
            } else if (step == 7) {
                if (forks.isEmpty()) {
                    break;
                }
                at = forks.pop();
            } else {
                BlockPos next = at.relative(Direction.from3DDataValue(step));
                parents.putIfAbsent(next, at);
                at = next;
            }
        }
        return parents.keySet().stream().anyMatch(a -> Arrays.stream(Direction.values()).map(a::relative)
                .anyMatch(b -> parents.containsKey(b) && !parents.get(a).equals(b) && !parents.get(b).equals(a)));
    }

    private static void key(JsonObject lang, String key, List<String> missing) {
        if (!lang.has(key)) {
            missing.add(key);
        }
    }
}
