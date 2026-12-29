package com.wf.wflib.world.client;

import com.wf.wflib.world.api.PlanetShapes;
import com.wf.wflib.world.api.client.StarSystems;
import com.wf.wflib.world.WorldSystem;

import com.wf.wflib.world.client.editor.WfEditorScreen;
import com.wf.wflib.world.preview.LithostitchedCompat;
import com.wf.wflib.world.preview.PreviewEngine;
import com.wf.wflib.world.preview.PreviewSource;
import com.wf.wflib.world.road.WorldgenPackProvider;
import com.wf.wflib.world.gen.WfConfig;
import com.wf.wflib.world.gen.WfPack;
import com.wf.wflib.world.live.DefaultPack;
import com.wf.wflib.world.live.WfBase;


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
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.RegisterPresetEditorsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;

/**
 * Create World: {@link #DefaultPack.WARFACTORY} preselected once per screen; its Customize and the "Preview" button open the wfworld
 * editor over the selected datapacks. Apply writes the pack to the screen's temp datapack dir (copied into the world
 * on create) as {@code file/wfworld}, replacing {@code wf_worldgen}; Create without either generates the default.
 */
public final class CreateWorldPreview {

    private static final Set<CreateWorldScreen> DEFAULTED = Collections.newSetFromMap(new WeakHashMap<>());
    /** Create to resume once the applied pack reloaded; vanilla re-shows the screen on success, consumer = failure. */
    private static final Map<CreateWorldScreen, Runnable> RESUME = new WeakHashMap<>();

    /** The editor a star system was opened from: shown again in place of the Create World screen. */
    private static final Map<CreateWorldScreen, WfEditorScreen> BACK = new WeakHashMap<>();

    private CreateWorldPreview() {}

    public static void onPresetEditors(RegisterPresetEditorsEvent event) {
        event.register(DefaultPack.WARFACTORY, (screen, ctx) -> editor(screen));
        event.register(DefaultPack.WARFACTORY_PLANET, (screen, ctx) -> editor(screen));
    }

    /** Re-shown screens only reposition (no Init): resume on opening, after the reload's setSettings. */
    @SubscribeEvent
    public static void onOpening(ScreenEvent.Opening event) {
        if (event.getNewScreen() instanceof CreateWorldScreen screen) {
            WfEditorScreen back = BACK.remove(screen);
            if (back != null) {
                event.setNewScreen(back);
                return;
            }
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
                ui.getSettings().worldgenLoadContext().registryOrThrow(Registries.WORLD_PRESET).getHolder(DefaultPack.WARFACTORY)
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
        base.initialAt(ctx.options().seed());
        WfEditorScreen editor = new WfEditorScreen(screen, base, (cfg, pack) -> apply(screen, cfg, pack));
        return StarSystems.available() ? editor.withStarSystem(e -> {
            BACK.put(screen, e);
            e.leaveFor(StarSystems.editor(screen));
        }) : editor;
    }

    /**
     * Create with this preset and no generated pack selected: the starting config at the world's seed -> pack, then
     * {@code create}. False => create proceeds unchanged.
     */
    public static boolean generateBeforeCreate(CreateWorldScreen screen, Runnable create) {
        var ui = screen.getUiState();
        var preset = ui.getWorldType().preset();
        WorldCreationContext ctx = ui.getSettings();
        if (preset == null || !DefaultPack.isOurs(preset) || generated(screen, ctx)) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        mc.forceSetScreen(new GenericMessageScreen(Component.translatable("screen.wflib.worldgen_preview.generating")));
        long seed = ctx.options().seed();
        CompletableFuture.supplyAsync(() -> {
            try (WfBase base = base(screen, ctx)) {
                return DefaultPack.build(base, seed);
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
            apply(screen, built.config(), built.pack());
        }, mc);
        return true;
    }

    /** A generated pack of this world type's kind is selected: a flat map's does not fit a planet, nor the other way. */
    private static boolean generated(CreateWorldScreen screen, WorldCreationContext ctx) {
        if (ctx.dataConfiguration().dataPacks().getEnabled().stream().noneMatch(WfBase.GENERATED::contains)) {
            return false;
        }
        LevelStem stem = ctx.selectedDimensions().dimensions().get(LevelStem.OVERWORLD);
        List<PackResources> all = screen.getDataPackSelectionSettings(ctx.dataConfiguration()).getSecond().openAllSelected();
        try {
            return all.stream().allMatch(p -> WfBase.fits(p, stem));
        } finally {
            all.forEach(PackResources::close);
        }
    }

    /** One of our world types with no experimental game feature switched on. */
    public static boolean supported(CreateWorldScreen screen) {
        var preset = screen.getUiState().getWorldType().preset();
        return preset != null && DefaultPack.isOurs(preset) && !FeatureFlags.isExperimental(
                screen.getUiState().getSettings().dataConfiguration().enabledFeatures());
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
        DefaultPack.write(dir, pack);
        var ui = screen.getUiState();
        ui.setSeed(Long.toString(cfg.worldSeed));
        if (cfg.isPlanet()) {
            ui.updateDimensions((registries, world) -> PlanetShapes.resized(world, cfg.planetFace));
        }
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
            var planet = PlanetShapes.of(generator);
            if (planet != null) {
                settings = PlanetShapes.onSphere(planet, PlanetShapes.settings(generator).value());
            }
            settings = compat.wrapRouter(registries, dimension, settings);
            RandomState randomState = RandomState.create(settings, registries.lookupOrThrow(Registries.NOISE), seed);
            PlanetShapes.bind(randomState, planet);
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
