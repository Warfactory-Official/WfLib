package com.wf.wflib.colony;

import com.wf.wflib.colony.api.GlyphidCastes;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/** {@code wflib/glyphid_body_plans}, {@code _castes}, {@code _doctrines}, {@code _spawns}; any bad file => whole load refused, previous kept. */
public final class GlyphidPackLoader extends SimplePreparableReloadListener<GlyphidPackLoader.Files> {

    private static final Logger LOGGER = LoggerFactory.getLogger("wflib/glyphid");
    private static final FileToIdConverter PLANS = FileToIdConverter.json("wflib/glyphid_body_plans");
    private static final FileToIdConverter CASTES = FileToIdConverter.json("wflib/glyphid_castes");
    private static final FileToIdConverter DOCTRINES = FileToIdConverter.json("wflib/glyphid_doctrines");
    private static final FileToIdConverter SPAWNS = FileToIdConverter.json("wflib/glyphid_spawns");

    record Files(Map<ResourceLocation, String> plans, Map<ResourceLocation, String> castes,
                 Map<ResourceLocation, String> doctrines, Map<ResourceLocation, String> spawns) {
    }

    @Override
    protected Files prepare(ResourceManager manager, ProfilerFiller profiler) {
        return new Files(read(manager, PLANS), read(manager, CASTES), read(manager, DOCTRINES), read(manager, SPAWNS));
    }

    private static Map<ResourceLocation, String> read(ResourceManager manager, FileToIdConverter dir) {
        Map<ResourceLocation, String> out = new HashMap<>();
        for (Map.Entry<ResourceLocation, Resource> e : dir.listMatchingResources(manager).entrySet()) {
            try (java.io.InputStream in = e.getValue().open()) {
                out.put(dir.fileToId(e.getKey()), new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            } catch (IOException ex) {
                throw new IllegalStateException("cannot read " + e.getKey(), ex);
            }
        }
        return out;
    }

    @Override
    protected void apply(Files files, ResourceManager manager, ProfilerFiller profiler) {
        try {
            GlyphidCastes.Table table = GlyphidCastes.parse(files.plans, files.castes, files.doctrines, files.spawns);
            GlyphidCastes.validate(table);
            GlyphidCastes.replace(table);
            LOGGER.info("Loaded {} glyphid castes, {} body plans, {} spawn profiles", table.all().size(), files.plans.size(),
                    table.profiles().size());
        } catch (IllegalArgumentException e) {
            LOGGER.error("Glyphid pack refused{}: {}", GlyphidCastes.loaded() ? ", previous tables kept" : "", e.getMessage());
        }
    }
}
