package com.wf.wflib.world.reveal.client.journeymap;

import com.mojang.blaze3d.platform.NativeImage;
import com.wf.wflib.platform.gfx.Pixels;
import com.wf.wflib.world.reveal.client.RevealClient;
import com.wf.wflib.world.reveal.client.RevealPainter;

import journeymap.client.io.FileHandler;
import journeymap.client.model.map.MapType;
import journeymap.client.model.region.RegionImageCache;
import journeymap.client.data.DataCache;
import journeymap.client.io.RegionImageHandler;
import journeymap.client.model.region.ImageHolder;
import journeymap.client.model.region.RegionCoord;
import journeymap.client.model.region.RegionImageSet;
import journeymap.client.texture.RegionLodGenerator;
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
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** JourneyMap region images ({@code <jm world>/<dim>/<day|night|biome>/<rx>,<rz>.png}, 512 px = 512 blocks). */
public final class JourneyMapReveal {

    static final int REGION = 512;

    private static volatile Set<String> regionNames = Set.of();
    private static volatile long regionNamesHash;
    /** Last answers of {@link #withSnapshot}, by map type: asked every frame. */
    private static final Map<MapType, Merged> MERGED = new ConcurrentHashMap<>();

    /** {@code from} grows only => its size tells it apart. */
    private record Merged(long hash, int from, Set<String> live, Set<String> names) {}

    /** On JM's region tiles: drawn this frame. */
    public interface Tile {

        boolean wflib$shown();
    }

    /** JM has pixels of its own of this region; true when not told apart. */
    public static boolean live(MapType type, String name) {
        Merged m = MERGED.get(type);
        return RevealClient.painter() == null || m == null || m.live.contains(name);
    }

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
        int[] px = read != null ? Pixels.read(read) : new int[REGION * REGION];
        if (read != null) {
            painter.dropRough(x0, z0, REGION, 1, kind, px);
        }
        if (!painter.fill(x0, z0, REGION, 1, kind, px)) {
            return read;
        }
        if (read == null) {
            return Pixels.image(REGION, px);
        }
        Pixels.write(read, px);
        return read;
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
        Merged m = MERGED.get(type);
        if (m == null || m.hash != painter.hash || m.from != names.size()) {
            Set<String> out = new HashSet<>(names);
            out.addAll(regions);
            m = new Merged(painter.hash, names.size(), names, Collections.unmodifiableSet(out));
            MERGED.put(type, m);
        }
        return m.names;
    }

    /**
     * Zoomed-out tile of a region nobody has been to (left over from zooming out), painted at its own size, not as the
     * whole region halved seven times and kept in files. Null: JM's to make, there being live pixels.
     */
    @Nullable
    public static NativeImage tile(RegionCoord region, MapType type, int lod) {
        RevealPainter painter = RevealClient.painter();
        RevealPainter.Kind kind = JourneyMapUnderlay.kind(type);
        int x0 = region.regionX * REGION;
        int z0 = region.regionZ * REGION;
        if (painter == null || kind == null || !Level.OVERWORLD.equals(type.dimension)
                || !painter.covers(x0, z0, REGION)) {
            return null;
        }
        RegionImageSet live = DataCache.INSTANCE.getRegionImageSets().getIfPresent(RegionImageSet.Key.from(region));
        ImageHolder holder = live == null ? null : live.getExistingHolder(type);
        if (holder != null && holder.hasTexture() || RegionImageHandler.getRegionImageFile(region, type).isFile()) {
            return null;
        }
        int size = REGION >> lod;
        // Finer and halved again where the snapshot has more than a pixel shows.
        int halvings = Math.clamp(lod - 3, 0, 2);
        int fine = size << halvings;
        int[] px = new int[fine * fine];
        painter.fill(x0, z0, fine, REGION / fine, kind, px);
        NativeImage image = Pixels.image(fine, px);
        if (halvings == 0) {
            return image;
        }
        NativeImage[] steps = RegionLodGenerator.generate(image, halvings);
        for (int k = 0; k < halvings; k++) {
            steps[k].close();
        }
        return steps[halvings];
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
