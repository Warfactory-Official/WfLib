package com.wf.wflib.world.client;

import com.wf.wflib.world.WorldSystem;
import com.wf.wflib.core.api.WFLib;

import com.wf.wflib.world.client.editor.WfEditorScreen;
import com.wf.wflib.world.preview.LithostitchedCompat;
import com.wf.wflib.world.preview.PreviewEngine;
import com.wf.wflib.world.preview.PreviewSource;
import com.wf.wflib.world.road.WorldgenPackProvider;
import com.wf.wflib.world.gen.WfConfig;
import com.wf.wflib.world.gen.WfPack;
import com.wf.wflib.world.live.WfBase;

import com.wf.wflib.world.live.WfLive;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.RegisterPresetEditorsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

/**
 * Create World: {@link #WARFACTORY} preselected once per screen; its Customize and the "Preview" button open the wfworld
 * editor over the selected datapacks. Apply writes the pack to the screen's temp datapack dir (copied into the world
 * on create) as {@code file/wfworld}, replacing {@code wf_worldgen}; Create without either generates the default.
 */
public final class CreateWorldPreview {

    public static final ResourceKey<WorldPreset> WARFACTORY = ResourceKey.create(Registries.WORLD_PRESET,
            ResourceLocation.fromNamespaceAndPath(WFLib.MODID, "warfactory"));
    private static final Set<CreateWorldScreen> DEFAULTED = Collections.newSetFromMap(new WeakHashMap<>());
    /** Create to resume once the applied pack reloaded; vanilla re-shows the screen on success, consumer = failure. */
    private static final Map<CreateWorldScreen, Runnable> RESUME = new WeakHashMap<>();

    private CreateWorldPreview() {}

    public static void onPresetEditors(RegisterPresetEditorsEvent event) {
        event.register(WARFACTORY, (screen, ctx) -> editor(screen));
    }

    /** Re-shown screens only reposition (no Init): resume on opening, after the reload's setSettings. */
    @SubscribeEvent
    public static void onOpening(ScreenEvent.Opening event) {
        if (event.getNewScreen() instanceof CreateWorldScreen screen) {
            Runnable resume = RESUME.remove(screen);
            if (resume != null && screen.getUiState().getSettings().dataConfiguration().dataPacks().getEnabled()
                    .contains("file/" + WfBase.PACK_DIR)) {
                Minecraft.getInstance().tell(resume);
            }
        }
    }

    @SubscribeEvent
    public static void onInit(ScreenEvent.Init.Post event) {
        if (event.getScreen() instanceof CreateWorldScreen screen) {
            if (DEFAULTED.add(screen)) {
                var ui = screen.getUiState();
                ui.getSettings().worldgenLoadContext().registryOrThrow(Registries.WORLD_PRESET).getHolder(WARFACTORY)
                        .ifPresent(p -> ui.setWorldType(new WorldCreationUiState.WorldTypeEntry(p)));
            }
            event.addListener(Button.builder(Component.translatable("screen.wflib.worldgen_preview.button"),
                    b -> Minecraft.getInstance().setScreen(editor(screen))).bounds(8, screen.height - 26, 80, 20)
                    .build());
        }
    }

    /** Editor, or the plain viewer when the selection cannot host one (no lithosphere, non-noise overworld). */
    static Screen editor(CreateWorldScreen screen) {
        WorldCreationContext ctx = screen.getUiState().getSettings();
        WfBase base;
        try {
            base = base(screen, ctx);
        } catch (RuntimeException e) {
            WorldSystem.LOGGER.warn("wfworld editor unavailable, opening viewer", e);
            return viewer(screen);
        }
        WfConfig initial = base.initial;
        long seed = ctx.options().seed();
        String typed = screen.getUiState().getSeed();
        if (!typed.isBlank()) {
            initial.worldSeed = seed;
        }
        return new WfEditorScreen(screen, base, (cfg, pack) -> apply(screen, cfg, pack));
    }

    /**
     * Create with this preset and no generated pack selected: the starting config at the world's seed -> pack, then
     * {@code create}. False => create proceeds unchanged.
     */
    public static boolean generateBeforeCreate(CreateWorldScreen screen, Runnable create) {
        var ui = screen.getUiState();
        var preset = ui.getWorldType().preset();
        WorldCreationContext ctx = ui.getSettings();
        if (preset == null || !preset.is(WARFACTORY) || ctx.dataConfiguration().dataPacks().getEnabled().stream()
                .anyMatch(WfBase.GENERATED::contains)) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        mc.forceSetScreen(new GenericMessageScreen(Component.translatable("screen.wflib.worldgen_preview.generating")));
        long seed = ctx.options().seed();
        CompletableFuture.supplyAsync(() -> {
            try (WfBase base = base(screen, ctx)) {
                WfConfig cfg = base.initial;
                cfg.worldSeed = seed;
                WfLive live = WfLive.build(base, cfg, WfLive.terrain(base, cfg));
                return Map.entry(cfg, live.export(live.roads()));
            }
        }, Util.backgroundExecutor()).whenCompleteAsync((built, failure) -> {
            if (failure != null) {
                WorldSystem.LOGGER.error("wfworld default pack failed; world created without it", failure);
                SystemToast.add(mc.getToasts(), SystemToast.SystemToastId.PACK_LOAD_FAILURE,
                        Component.translatable("screen.wflib.worldgen_preview.failed"),
                        Component.literal(String.valueOf(failure.getCause() != null ? failure.getCause().getMessage()
                                : failure.getMessage())));
                mc.setScreen(screen);
                return;
            }
            RESUME.put(screen, create);
            apply(screen, built.getKey(), built.getValue());
        }, mc);
        return true;
    }

    private static WfBase base(CreateWorldScreen screen, WorldCreationContext ctx) {
        PackRepository repo = screen.getDataPackSelectionSettings(ctx.dataConfiguration()).getSecond();
        LevelStem stem = ctx.selectedDimensions().dimensions().get(LevelStem.OVERWORLD);
        if (stem == null) {
            throw new IllegalStateException("no overworld stem");
        }
        return new WfBase("new world", ctx.worldgenLoadContext(), repo.openAllSelected(), true, stem, null);
    }

    private static void apply(CreateWorldScreen screen, WfConfig cfg, WfPack pack) {
        Path dir = screen.getTempDataPackDir().resolve(WfBase.PACK_DIR);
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
        var ui = screen.getUiState();
        ui.setSeed(Long.toString(cfg.worldSeed));
        PackRepository repo = screen.getDataPackSelectionSettings(ui.getSettings().dataConfiguration()).getSecond();
        repo.reload();
        List<String> ids = new ArrayList<>(repo.getSelectedIds());
        String mine = "file/" + WfBase.PACK_DIR;
        ids.remove(WorldgenPackProvider.PACK_ID);
        ids.remove(mine);
        ids.add(mine);
        repo.setSelected(ids);
        screen.tryApplyNewDataPacks(repo, false, c -> {
            RESUME.remove(screen);
            Minecraft.getInstance().setScreen(screen);
        });
    }

    private static Screen viewer(CreateWorldScreen screen) {
        var ui = screen.getUiState();
        WorldCreationContext ctx = ui.getSettings();
        long seed = ctx.options().seed();
        var backend = new LocalBackend(() -> engine(ctx, seed, LevelStem.OVERWORLD), true);
        return new WorldPreviewScreen(screen, backend, ctx.worldgenLoadContext(), new WorldPreviewScreen.SeedHooks(
                ui.getSeed().isBlank() ? Long.toString(seed) : ui.getSeed(), text -> {
                    ui.setSeed(text);
                    Minecraft.getInstance().setScreen(viewer(screen));
                }), null, false);
    }

    /**
     * Lithostitched wraps + biome injectors applied the way server start would; registry fields captured while wrapped,
     * then undone (shared registries: the creating server reapplies them).
     */
    static PreviewEngine engine(WorldCreationContext ctx, long seed, ResourceKey<LevelStem> stemKey) {
        var registries = ctx.worldgenLoadContext();
        LevelStem stem = ctx.selectedDimensions().dimensions().get(stemKey);
        if (stem == null || !(stem.generator() instanceof NoiseBasedChunkGenerator generator)) {
            throw new IllegalStateException(stemKey.location() + " is not noise-generated ("
                    + (stem == null ? "absent" : stem.generator().getClass().getSimpleName())
                    + "): pick a noise world type, e.g. Warfactory");
        }
        ResourceKey<Level> dimension = Registries.levelStemToLevel(stemKey);
        NoiseGeneratorSettings settings = generator.generatorSettings().value();
        LithostitchedCompat compat = new LithostitchedCompat();
        try {
            var biomes = generator.getBiomeSource();
            compat.wrapFunctions(registries);
            settings = compat.wrapRouter(registries, dimension, settings);
            RandomState randomState = RandomState.create(settings, registries.lookupOrThrow(Registries.NOISE), seed);
            biomes = LithostitchedCompat.injectBiomes(registries, stemKey, settings, randomState, seed, biomes);
            DimensionType type = stem.type().value();
            PreviewEngine engine = new PreviewEngine(new PreviewSource("new world, seed " + seed, seed, settings,
                    randomState, biomes, settings.noiseSettings().clampToHeightAccessor(LevelHeightAccessor.create(
                            type.minY(), type.height())), settings.seaLevel(), registries, dimension, null));
            engine.captureRegistryFields();
            return engine;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("lithostitched emulation: " + e, e);
        } finally {
            compat.restore();
        }
    }
}
