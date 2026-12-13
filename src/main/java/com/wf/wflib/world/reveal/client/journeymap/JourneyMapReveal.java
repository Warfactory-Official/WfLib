package com.wf.wflib.world.reveal.client.journeymap;

import com.mojang.blaze3d.platform.NativeImage;
import com.wf.wflib.world.reveal.client.RevealClient;
import com.wf.wflib.world.reveal.client.RevealPainter;

import journeymap.client.io.FileHandler;
import journeymap.client.model.region.RegionImageCache;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.nio.file.Path;

/** JourneyMap region images ({@code <jm world>/<dim>/<day|night|biome>/<rx>,<rz>.png}, 512 px = 512 blocks). */
public final class JourneyMapReveal {

    static final int REGION = 512;

    private JourneyMapReveal() {}

    /** {@code readRegionImage} result with unexplored pixels painted from the snapshot. */
    @Nullable
    public static NativeImage fill(File file, @Nullable NativeImage read) {
        NativeImage dbgOut = fill0(file, read);
        if (RevealClient.painter() != null && DBG.incrementAndGet() < 40) {
            com.wf.wflib.world.WorldSystem.LOGGER.info("DBG reveal fill {} read={} out={} painter={} ow={}", file, read != null, dbgOut != read, RevealClient.painter() != null, file.getParentFile() != null && overworld(file.getParentFile().getParentFile()));
        }
        return dbgOut;
    }

    private static final java.util.concurrent.atomic.AtomicInteger DBG = new java.util.concurrent.atomic.AtomicInteger();

    private static NativeImage fill0(File file, @Nullable NativeImage read) {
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
        }
        if (!painter.fill(x0, z0, REGION, kind, px)) {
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

    /** Drops loaded region textures so visible regions re-read through {@link #fill}. */
    public static void refresh() {
        RegionImageCache.INSTANCE.flushToDisk(true);
        RegionImageCache.INSTANCE.clear();
    }
}
