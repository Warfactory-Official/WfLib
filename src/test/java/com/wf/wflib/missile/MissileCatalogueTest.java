package com.wf.wflib.missile;

import com.wf.wflib.missile.api.MissilePreset;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MissileCatalogueTest {

    @BeforeAll
    static void defineCatalogue() {
        MissileCatalogue.define();
    }

    @Test
    void everyEntryHasItemModel() {
        for (MissilePreset p : MissileCatalogue.all()) {
            Path json = Path.of("src/main/resources/assets", p.id().getNamespace(), "models/item",
                    p.itemPath() + ".json");
            assertTrue(Files.isRegularFile(json), json.toString());
        }
    }

    @Test
    void objMaterialsAreInTheirLibrary() throws IOException {
        Path dir = Path.of("src/main/resources/assets/wflib/raw_models/missiles");
        try (Stream<Path> files = Files.list(dir)) {
            for (Path obj : files.filter(f -> f.toString().endsWith(".obj")).toList()) {
                Set<String> defined = new HashSet<>();
                for (String lib : names(obj, "mtllib ")) {
                    defined.addAll(names(dir.resolve(lib), "newmtl "));
                }
                Set<String> missing = names(obj, "usemtl ");
                missing.removeAll(defined);
                assertEquals(Set.of(), missing, obj.toString());
            }
        }
    }

    private static Set<String> names(Path file, String keyword) throws IOException {
        try (Stream<String> lines = Files.lines(file)) {
            return lines.filter(l -> l.startsWith(keyword)).map(l -> l.substring(keyword.length()).strip())
                    .collect(Collectors.toCollection(HashSet::new));
        }
    }
}
