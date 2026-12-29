package com.wf.wflib.world.live;

import com.wf.wflib.platform.world.Levels;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.world.WorldSystem;
import com.wf.wflib.world.gen.WfConfig;
import com.wf.wflib.world.gen.WfPack;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.WorldStem;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.presets.WorldPreset;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Map;
import java.util.stream.Stream;

/** Pack generated for a new world of the {@link #WARFACTORY} preset that selects none. */
public final class DefaultPack {

    public static final ResourceKey<WorldPreset> WARFACTORY = ResourceKey.create(Registries.WORLD_PRESET,
            Ids.of(WFLib.MODID, "warfactory"));

    public record Built(WfConfig config, WfPack pack) {}

    private DefaultPack() {}

    public static Built build(WfBase base, long seed) {
        WfConfig cfg = base.initialAt(seed);
        WfLive.Terrain terrain = WfLive.terrain(base, cfg);
        WfLive live = WfLive.build(base, cfg, terrain);
        if (live.allocationError != null && !cfg.resources.isEmpty()) {
            WorldSystem.LOGGER.error("wfworld resource rules failed, world created without them: {}",
                    live.allocationError);
            cfg.resources = new WfConfig.Resources();
            live = WfLive.build(base, cfg, terrain);
        }
        return new Built(cfg, live.export(live.roads()));
    }

    /** Replaces {@code dir}. */
    public static void write(Path dir, WfPack pack) {
        try {
            if (Files.exists(dir)) {
                try (Stream<Path> s = Files.walk(dir)) {
                    for (Path p : s.sorted(Comparator.reverseOrder()).toList()) {
                        Files.delete(p);
                    }
                }
            }
            for (Map.Entry<String, byte[]> e : pack.files.entrySet()) {
                Path f = dir.resolve(e.getKey());
                Files.createDirectories(f.getParent());
                Files.write(f, e.getValue());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** New dedicated-server world: false => a generated pack is already selected, nothing written. */
    public static boolean generate(WorldStem loaded, PackRepository repo, Path datapacks) {
        if (repo.getSelectedIds().stream().anyMatch(WfBase.GENERATED::contains)) {
            return false;
        }
        RegistryAccess.Frozen access = loaded.registries().compositeAccess();
        LevelStem stem = Levels.overworldStem(access);
        long seed = loaded.worldData().worldGenOptions().seed();
        WorldSystem.LOGGER.info("Generating the default world pack, seed {}", seed);
        try (WfBase base = new WfBase("new world", access, repo.openAllSelected(), true, stem, null)) {
            write(datapacks.resolve(WfBase.PACK_DIR), build(base, seed).pack());
        }
        return true;
    }
}
