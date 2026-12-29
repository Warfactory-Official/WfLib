package com.wf.wflib.world.preview;

import com.wf.wflib.world.WorldSystem;
import com.wf.wflib.core.api.WFLib;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import com.wf.wflib.platform.ids.Ids;

/** Server-side engines per level + {@code /wflib_preview selftest|bench}. */
public final class PreviewCommands {

    private static final Map<ResourceKey<Level>, PreviewEngine> ENGINES = new ConcurrentHashMap<>();

    private PreviewCommands() {}

    public static PreviewEngine engine(ServerLevel level) {
        return ENGINES.computeIfAbsent(level.dimension(), k -> new PreviewEngine(PreviewSource.of(level)));
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            ENGINES.remove(level.dimension());
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        ENGINES.clear();
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("wflib_preview")
                .requires(s -> s.hasPermission(2))
                .then(Commands.literal("selftest")
                        .executes(c -> selftest(c, 256))
                        .then(Commands.argument("points", IntegerArgumentType.integer(1, 100_000))
                                .executes(c -> selftest(c, IntegerArgumentType.getInteger(c, "points")))))
                .then(Commands.literal("planet").executes(PlanetCheck::run))
                .then(Commands.literal("bench")
                        .executes(c -> bench(c, 0))
                        .then(Commands.argument("level", IntegerArgumentType.integer(0, 12))
                                .executes(c -> bench(c, IntegerArgumentType.getInteger(c, "level"))))));
    }

    /** VM vs vanilla: heights vs {@code getBaseHeight}, router + registry functions vs {@code compute}, bitwise. */
    private static int selftest(CommandContext<CommandSourceStack> ctx, int points) {
        ServerLevel level = ctx.getSource().getLevel();
        try {
            long started = System.nanoTime();
            PreviewEngine engine = engine(level);
            long compiled = System.nanoTime();
            var generator = level.getChunkSource().getGenerator();
            var randomState = level.getChunkSource().randomState();
            NoiseRouter router = randomState.router();
            Random rnd = new Random(points * 31L + level.getSeed());
            int range = (int) Math.min(30_000, level.getWorldBorder().getSize() / 2);
            int cell = engine.cellWidth;

            List<String> fields = new ArrayList<>(PreviewEngine.ROUTER.keySet().stream().map(k -> "router/" + k)
                    .toList());
            level.registryAccess().registryOrThrow(Registries.DENSITY_FUNCTION).keySet().stream()
                    .map(ResourceLocation::toString).sorted().limit(24).forEach(fields::add);

            int heightBad = 0;
            int heightMaxOff = 0;
            String heightFirst = "";
            long vmNs = 0;
            long mcNs = 0;
            for (int i = 0; i < points; i++) {
                int x = Math.floorDiv(rnd.nextInt(2 * range) - range, cell) * cell;
                int z = Math.floorDiv(rnd.nextInt(2 * range) - range, cell) * cell;
                long t0 = System.nanoTime();
                int vm = engine.inspect(x, z, PreviewEngine.NO_FIELD, PreviewEngine.SURFACE).height();
                long t1 = System.nanoTime();
                int mc = generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, randomState) - 1;
                long t2 = System.nanoTime();
                vmNs += t1 - t0;
                mcNs += t2 - t1;
                if (vm != mc) {
                    if (heightBad == 0) {
                        heightFirst = " first (" + x + ", " + z + ") vm " + vm + " mc " + mc;
                    }
                    heightBad++;
                    heightMaxOff = Math.max(heightMaxOff, Math.abs(vm - mc));
                }
            }
            reply(ctx, String.format("height: %d/%d differ (max %d)%s; vm %.1f us/col, vanilla %.1f us/col",
                    heightBad, points, heightMaxOff, heightFirst, vmNs / 1e3 / points, mcNs / 1e3 / points));

            int fieldPoints = Math.max(16, points / 4);
            for (String field : fields) {
                DensityFunction df = field.startsWith("router/")
                        ? PreviewEngine.ROUTER.get(field.substring(7)).apply(router)
                        : level.registryAccess().registryOrThrow(Registries.DENSITY_FUNCTION)
                                .get(Ids.parse(field));
                if (!field.startsWith("router/")) {
                    df = engine.src.onSphere(df).mapAll(engine.src.wiring());
                }
                int bad = 0;
                double maxDiff = 0;
                String first = "";
                for (int i = 0; i < fieldPoints; i++) {
                    int x = Math.floorDiv(rnd.nextInt(2 * range) - range, cell) * cell;
                    int z = Math.floorDiv(rnd.nextInt(2 * range) - range, cell) * cell;
                    int y = engine.minY + rnd.nextInt(engine.height);
                    double vm = engine.inspect(x, z, field, y).field();
                    double mc = df.compute(new DensityFunction.SinglePointContext(x, y, z));
                    if (Double.doubleToLongBits(vm) != Double.doubleToLongBits(mc)) {
                        if (bad == 0) {
                            first = " first (" + x + ", " + y + ", " + z + ") vm " + vm + " mc " + mc;
                        }
                        bad++;
                        maxDiff = Math.max(maxDiff, Math.abs(vm - mc));
                    }
                }
                if (bad > 0) {
                    reply(ctx, String.format("%s: %d/%d differ, max %.3g%s", field, bad, fieldPoints, maxDiff,
                            first));
                }
            }
            reply(ctx, String.format("%d fields checked; compile %d ms, total %d ms; %s", fields.size(),
                    (compiled - started) / 1_000_000L, (System.nanoTime() - started) / 1_000_000L,
                    engine.program(PreviewEngine.NO_FIELD).summary()));
            return 1;
        } catch (RuntimeException e) {
            WorldSystem.LOGGER.error("preview selftest failed", e);
            ctx.getSource().sendFailure(Component.literal("selftest failed: " + e));
            return 0;
        }
    }

    private static int bench(CommandContext<CommandSourceStack> ctx, int lvl) {
        ServerLevel level = ctx.getSource().getLevel();
        PreviewEngine engine = engine(level);
        engine.tile(lvl, 0, 0, PreviewEngine.NO_FIELD, PreviewEngine.SURFACE);
        long total = 0;
        int tiles = 4;
        for (int i = 0; i < tiles; i++) {
            total += engine.tile(lvl, i + 1, -i, PreviewEngine.NO_FIELD, PreviewEngine.SURFACE).micros;
        }
        double perTile = total / 1e3 / tiles;
        double perColumn = (double) total / tiles / (PreviewTile.SPAN * PreviewTile.SPAN);
        reply(ctx, String.format("cpu tile L%d: %.1f ms/tile, %.2f us/column wall (%d threads)", lvl, perTile,
                perColumn, Runtime.getRuntime().availableProcessors() - 1));
        return 1;
    }

    static void reply(CommandContext<CommandSourceStack> ctx, String s) {
        WorldSystem.LOGGER.info("[preview] {}", s);
        ctx.getSource().sendSuccess(() -> Component.literal(s), false);
    }
}
