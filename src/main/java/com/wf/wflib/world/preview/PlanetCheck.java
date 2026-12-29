package com.wf.wflib.world.preview;

import com.mojang.brigadier.context.CommandContext;

import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.world.Levels;
import com.wf.wflib.world.WorldSystem;
import com.wf.wflib.world.api.PlanetShape;
import com.wf.wflib.world.api.PlanetShapes;
import com.wf.wflib.world.reveal.MapSnapshot;

import com.wf.wflib.world.road.RoadNetwork;
import com.wf.wflib.world.road.RoadRegistries;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.fml.loading.FMLPaths;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

import javax.imageio.ImageIO;

/**
 * {@code /wflib_preview planet}: is a planet's land right. Land share and heights over evenly strewn columns, steps over
 * cube edges against steps mid-face, and a picture of the six faces ({@code wflib/planet.png}).
 */
final class PlanetCheck {

    private static final int COLUMNS = 40_000, PAIRS = 6_000, PIXELS_PER_FACE = 320;

    private PlanetCheck() {}

    static int run(CommandContext<CommandSourceStack> ctx) {
        ServerLevel level = ctx.getSource().getLevel();
        PlanetShape planet = PlanetShapes.of(level.getChunkSource().getGenerator());
        PreviewEngine engine = PreviewCommands.engine(level);
        int sea = engine.src.seaLevel();
        if (planet == null) {
            var zone = MapSnapshot.zone(level.registryAccess()).orElse(null);
            if (zone == null) {
                ctx.getSource().sendFailure(Component.literal("no wfworld world"));
                return 0;
            }
            PreviewEngine.async(() -> flat(engine, zone, sea)).thenAcceptAsync(l -> PreviewCommands.reply(ctx, l),
                    level.getServer());
            return 1;
        }
        PreviewCommands.reply(ctx, roads(level, planet));
        PreviewEngine.async(() -> {
            try {
                return List.of(land(engine, planet, sea), seams(engine, planet), picture(engine, planet, sea,
                        FMLPaths.GAMEDIR.get().resolve("wflib/planet.png")));
            } catch (IOException | RuntimeException e) {
                WorldSystem.LOGGER.error("planet check failed", e);
                return List.of("planet check failed: " + e);
            }
        }).thenAcceptAsync(lines -> lines.forEach(l -> PreviewCommands.reply(ctx, l)), level.getServer());
        return 1;
    }

    /** The same of a flat world's zone, to compare with. */
    private static String flat(PreviewEngine engine, MapSnapshot.Zone zone, int sea) {
        int n = (int) Math.sqrt(COLUMNS);
        return land("flat zone", IntStream.range(0, n * n).parallel().mapToDouble(i -> height(engine,
                (int) (zone.x() + zone.halfX() * (2 * (i % n + 0.5) / n - 1)),
                (int) (zone.z() + zone.halfZ() * (2 * (i / n + 0.5) / n - 1)))).sorted().toArray(), sea);
    }

    private static String land(PreviewEngine engine, PlanetShape planet, int sea) {
        return land("planet", IntStream .range(0, COLUMNS).parallel().mapToDouble(i -> {
            double up = 1 - 2 * (i + 0.5) / COLUMNS, flat = Math.sqrt(1 - up * up), turn = i * Math.PI * (3 - Math.sqrt(5));
            double[] at = planet.column(new double[] { up, flat * Math.cos(turn), flat * Math.sin(turn) });
            return height(engine, (int) Math.floor(at[0]), (int) Math.floor(at[1]));
        }).sorted().toArray(), sea);
    }

    private static String land(String what, double[] h, int sea) {
        long dry = Arrays.stream(h).filter(y -> y >= sea).count();
        double[] land = Arrays.stream(h).filter(y -> y >= sea).toArray();
        return String.format("%s: %.1f%% land; land median y%.0f, p95 y%.0f, p99 y%.0f, top y%.0f; deepest y%.0f; sea y%d",
                what, 100.0 * dry / h.length, at(land, 0.5), at(land, 0.95), at(land, 0.99), h[h.length - 1], h[0], sea);
    }

    private static double at(double[] sorted, double q) {
        return sorted.length == 0 ? Double.NaN : sorted[(int) Math.min(sorted.length - 1, q * sorted.length)];
    }

    /** One terrain cell on over an edge, then the same length mid-face: equal spreads => no seam. */
    private static String seams(PreviewEngine engine, PlanetShape planet) {
        int n = planet.faceSize(), step = engine.cellWidth;
        double[] over = new double[PAIRS], within = new double[PAIRS];
        IntStream.range(0, PAIRS).parallel().forEach(i -> {
            int[] o = planet.faceOrigin(i % 6);
            int along = step * (int) ((i / 24 + 0.5) * n / (PAIRS / 24.0) / step);
            int side = i / 6 % 4;
            // Last cell corner on the face and the next one out, which stands for the neighbour's ground.
            int in = side % 2 == 0 ? n - step : 0, out = side % 2 == 0 ? n : -step;
            boolean x = side < 2;
            over[i] = Math.abs(height(engine, o[0] + (x ? in : along), o[1] + (x ? along : in))
                    - height(engine, o[0] + (x ? out : along), o[1] + (x ? along : out)));
            int mid = n / 3 / step * step;
            within[i] = Math.abs(height(engine, o[0] + (x ? mid : along), o[1] + (x ? along : mid))
                    - height(engine, o[0] + (x ? mid + step : along), o[1] + (x ? along : mid + step)));
        });
        Arrays.sort(over);
        Arrays.sort(within);
        return String.format("seams: %d-block steps over edges mean %.2f p99 %.0f max %.0f; mid-face mean %.2f p99 %.0f max %.0f",
                step, Arrays.stream(over).average().orElse(0), at(over, 0.99), over[PAIRS - 1],
                Arrays.stream(within).average().orElse(0), at(within, 0.99), within[PAIRS - 1]);
    }

    private static final int CROSSINGS = 8, ACROSS = 5;

    /** Makes the chunks at some roads over cube edges: the top blocks on either side of the edge, column by column. */
    private static String roads(ServerLevel level, PlanetShape planet) {
        List<RoadNetwork.Link> over = Levels.registry(level, RoadRegistries.ROAD_NETWORK).stream()
                .flatMap(r -> r.stream()).flatMap(n -> n.links().stream()).filter(l -> l.seam().isPresent()).toList();
        int columns = 0, level0 = 0, step = 0, same = 0, worst = 0, seen = 0;
        for (int i = 0; i < over.size(); i += Math.max(1, over.size() / CROSSINGS)) {
            RoadNetwork.Link l = over.get(i);
            RoadNetwork.Seam seam = l.seam().get();
            double mx = (l.x(0) + l.x(1)) / 2.0, mz = (l.z(0) + l.z(1)) / 2.0;
            int ox = Integer.signum(l.x(1) - l.x(0)), oz = Integer.signum(l.z(1) - l.z(0));
            seen++;
            for (int k = -ACROSS; k < ACROSS; k++) {
                // Column centres half a block either side of the edge.
                double x = mx - ox * 0.5 + Math.abs(oz) * (k + 0.5), z = mz - oz * 0.5 + Math.abs(ox) * (k + 0.5);
                BlockPos here = top(level, x, z);
                BlockPos there = top(level, seam.x(x + ox, z + oz), seam.z(x + ox, z + oz));
                int d = Math.abs(here.getY() - there.getY());
                columns++;
                level0 += d == 0 ? 1 : 0;
                step += d == 1 ? 1 : 0;
                worst = Math.max(worst, d);
                same += level.getBlockState(here).getBlock() == level.getBlockState(there).getBlock() ? 1 : 0;
            }
        }
        return String.format("roads: %d pieces over edges, %d looked at: %d columns, %d level, %d one step, worst %d; same block %d",
                over.size(), seen, columns, level0, step, worst, same);
    }

    private static BlockPos top(ServerLevel level, double x, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        level.getChunk(bx >> 4, bz >> 4);
        return new BlockPos(bx, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz) - 1, bz);
    }

    private static int height(PreviewEngine engine, int x, int z) {
        return engine.inspect(x, z, PreviewEngine.NO_FIELD, PreviewEngine.SURFACE).height();
    }

    private static String picture(PreviewEngine engine, PlanetShape planet, int sea, Path file) throws IOException {
        long started = System.nanoTime();
        int[] b = planet.bounds();
        double step = (double) planet.faceSize() / PIXELS_PER_FACE;
        int w = (int) ((b[2] - b[0]) / step), h = (int) ((b[3] - b[1]) / step);
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        IntStream.range(0, h).parallel().forEach(j -> {
            for (int i = 0; i < w; i++) {
                int x = (int) (b[0] + (i + 0.5) * step), z = (int) (b[1] + (j + 0.5) * step);
                if (!planet.onFace(x, z)) {
                    continue;
                }
                var c = engine.inspect(x, z, PreviewEngine.NO_FIELD, PreviewEngine.SURFACE);
                ResourceLocation biome = Ids.of(c.biome().unwrapKey().orElseThrow());
                int rgb;
                if (c.height() < sea - 1) {
                    double deep = Math.clamp((sea - c.height()) / 110.0, 0, 1);
                    rgb = (int) (60 - 45 * deep) << 16 | (int) (130 - 85 * deep) << 8 | (int) (190 - 90 * deep);
                } else {
                    // Grass colours are a client's.
                    int base = c.biome().value().getBaseTemperature() > 0.9 ? 0x9FA84A : c.biome().value().getBaseTemperature() > 0.4
                            ? 0x5F9A3E : 0x4F7F5A;
                    String p = biome.getPath();
                    if (p.contains("desert") || p.contains("beach")) {
                        base = 0xE0D29A;
                    } else if (p.contains("badlands")) {
                        base = 0xC0703A;
                    } else if (p.contains("snow") || p.contains("frozen") || p.contains("ice") || p.contains("grove")
                            || p.contains("jagged")) {
                        base = 0xF0F4F8;
                    }
                    double lit = Math.clamp(0.7 + (c.height() - sea) / 420.0, 0.5, 1.25);
                    rgb = (int) Math.min(255, (base >> 16 & 255) * lit) << 16
                            | (int) Math.min(255, (base >> 8 & 255) * lit) << 8 | (int) Math.min(255, (base & 255) * lit);
                }
                img.setRGB(i, j, rgb);
            }
        });
        java.nio.file.Files.createDirectories(file.getParent());
        ImageIO.write(img, "png", file.toFile());
        return "picture: " + file + ", " + (System.nanoTime() - started) / 1_000_000L + " ms";
    }
}
