package com.wf.wflib.tobacco;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

class TobaccoResourcesTest {
    private static final Path ROOT = Path.of("src/main/resources");
    private static final Path ASSETS = ROOT.resolve("assets/wflib");
    private static final List<String> BLOCKS = List.of("tobacco", "wild_tobacco", "opium_poppy");
    private static final List<String> ITEMS =
            List.of("tobacco_seeds",
            "tobacco_leaf", "dried_tobacco_leaf", "cut_tobacco", "wild_tobacco", "opium_poppy_seeds", "poppy_pod");
    private static final Pattern MODEL = Pattern.compile("\"model\":\\s*\"wflib:([^\"]+)\"");

    private static JsonObject json(Path path) throws IOException {
        JsonElement element = JsonParser.parseString(Files.readString(path));
        return element.getAsJsonObject();
    }

    @Test
    void everyTobaccoJsonParses() throws IOException {
        List<Path> files;
        try (var walk = Files.walk(ROOT)) {
            files = walk.filter(p -> p.toString().endsWith(".json") && (p.toString().contains("tobacco") || p.toString().contains("poppy"))).toList();
        }
        assertTrue(!files.isEmpty());
        for (Path file : files) {
            json(file);
        }
    }

    @Test
    void blocksAndItemsAreComplete() throws IOException {
        JsonObject lang = json(ASSETS.resolve("lang/en_us.json"));
        List<String> missing = new ArrayList<>();
        for (String block : BLOCKS) {
            Matcher models = MODEL.matcher(Files.readString(ASSETS.resolve("blockstates/" + block + ".json")));
            while (models.find()) {
                require(missing, ASSETS.resolve("models/" + models.group(1) + ".json"));
            }
            require(missing, ROOT.resolve("data/wflib/loot_table/blocks/" + block + ".json"));
            if (!lang.has("block.wflib." + block)) {
                missing.add("lang block " + block);
            }
        }
        for (String item : ITEMS) {
            require(missing, ASSETS.resolve("models/item/" + item + ".json"));
            if (!lang.has("item.wflib." + item) && !lang.has("block.wflib." + item)) {
                missing.add("lang item " + item);
            }
        }
        assertTrue(missing.isEmpty(), "missing: " + missing);
    }

    private static void require(List<String> missing, Path path) {
        if (!Files.isRegularFile(path)) {
            missing.add(path.toString());
        }
    }
}
