package com.wf.wflib.world.reveal.client.journeymap;

import com.mojang.blaze3d.platform.NativeImage;
import com.wf.wflib.world.reveal.client.RevealClient;
import com.wf.wflib.world.reveal.client.RevealPainter;

import journeymap.client.io.FileHandler;
import journeymap.client.model.map.MapType;
import journeymap.client.model.region.RegionImageCache;
import journeymap.client.task.main.InvalidateLodsTask;
import journeymap.client.ui.fullscreen.Fullscreen;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

/** JourneyMap region images ({@code <jm world>/<dim>/<day|night|biome>/<rx>,<rz>.png}, 512 px = 512 blocks). */
public final class JourneyMapReveal {

    static final int REGION = 512;

    private static volatile Set<String> regionNames = Set.of();
    private static volatile long regionNamesHash;

    private JourneyMapReveal() {}

    /** {@code readRegionImage} result with unexplored pixels painted from the snapshot. */
    @Nullable
    public static NativeImage fill(File file, @Nullable NativeImage read) {
        RevealPainter painter = RevealClient.painter();
        if (painter == null || (read != null && (read.getWidth() != REGION || read.getHeight() != REGION))) {
            return read;
        }
        File dir = file.getParentFile();
        RevealPainter.Kind kind = switch (dir == null ? "" : dir.getName()) {
            case "day" -> RevealPainter.Kind.DAY;
            case "night" -> RevealPainter.Kind.NIGHT;
            case "biome" -> RevealPainter.Kind.BIOME;
            default -> null;
        };
        String name = file.getName();
        int comma = name.indexOf(',');
        if (kind == null || comma < 0 || !name.endsWith(".png") || !overworld(dir.getParentFile())) {
            return read;
        }
        int rx;
        int rz;
        try {
            rx = Integer.parseInt(name.substring(0, comma));
            rz = Integer.parseInt(name.substring(comma + 1, name.length() - 4));
        } catch (NumberFormatException e) {
            return read;
        }
        int x0 = rx * REGION;
        int z0 = rz * REGION;
        if (!painter.covers(x0, z0, REGION)) {
            return read;
        }
        int[] px = new int[REGION * REGION];
        if (read != null) {
            for (int z = 0; z < REGION; z++) {
                for (int x = 0; x < REGION; x++) {
                    px[z * REGION + x] = read.getPixelRGBA(x, z);
                }
            }
            painter.dropRough(x0, z0, REGION, 1, kind, px);
        }
        if (!painter.fill(x0, z0, REGION, 1, kind, px)) {
            return read;
        }
        NativeImage out = read != null ? read : new NativeImage(REGION, REGION, true);
        for (int z = 0; z < REGION; z++) {
            for (int x = 0; x < REGION; x++) {
                out.setPixelRGBA(x, z, px[z * REGION + x]);
            }
        }
        return out;
    }

    private static boolean overworld(@Nullable File dimDir) {
        Minecraft mc = Minecraft.getInstance();
        if (dimDir == null || mc.level == null) {
            return false;
        }
        Path ow = FileHandler.getDimPath(FileHandler.getJMWorldDir(mc), Level.OVERWORLD);
        return ow != null && ow.toAbsolutePath().normalize().equals(dimDir.toPath().toAbsolutePath().normalize());
    }

    /** JM draws only listed regions ({@code "<rx>,<rz>.png"}): adds the snapshot's for overworld day/night/biome. */
    public static Set<String> withSnapshot(Set<String> names, @Nullable MapType type) {
        RevealPainter painter = RevealClient.painter();
        if (painter == null || type == null || !Level.OVERWORLD.equals(type.dimension)
                || !(type.isDay() || type.isNight() || type.isBiome())) {
            return names;
        }
        Set<String> regions = regionNames;
        if (regionNamesHash != painter.hash) {
            regions = new HashSet<>();
            int r0x = Math.floorDiv(painter.minX(), REGION);
            int r0z = Math.floorDiv(painter.minZ(), REGION);
            int n = Math.floorDiv(painter.span() + REGION - 1, REGION) + 1;
            for (int rz = r0z; rz < r0z + n; rz++) {
                for (int rx = r0x; rx < r0x + n; rx++) {
                    if (painter.covers(rx * REGION, rz * REGION, REGION)) {
                        regions.add(rx + "," + rz + ".png");
                    }
                }
            }
            regionNames = regions;
            regionNamesHash = painter.hash;
        }
        Set<String> out = new HashSet<>(names);
        out.addAll(regions);
        return out;
    }

    /**
     * Persists live edits, drops region textures so views re-read through {@link #fill}. Saved LODs dropped only when
     * painted from another snapshot, or from none: map already open.
     */
    public static void refresh(long hash) {
        Minecraft mc = Minecraft.getInstance();
        RegionImageCache.INSTANCE.flushToDisk(true);
        Path marker = FileHandler.getJMWorldDir(mc).toPath().resolve("wflib_reveal_lods");
        String painted = Long.toHexString(hash);
        try {
            if (mc.screen instanceof Fullscreen || !Files.exists(marker) || !Files.readString(marker).equals(painted)) {
                InvalidateLodsTask.queue(true);
                Files.writeString(marker, painted);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        RegionImageCache.INSTANCE.clear();
    }
}
