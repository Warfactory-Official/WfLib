package com.wf.wflib.world.client.editor;

import com.wf.wflib.world.WorldSystem;
import com.wf.wflib.core.api.WFLib;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.annotations.SerializedName;
import com.mojang.blaze3d.platform.NativeImage;
import com.wf.wflib.world.client.FieldSelectScreen;
import com.wf.wflib.world.client.LocalBackend;
import com.wf.wflib.world.client.PreviewBackend;
import com.wf.wflib.world.client.WorldPreviewScreen;
import com.wf.wflib.world.preview.PreviewEngine;
import com.wf.wflib.world.gen.AnomalyRules;
import com.wf.wflib.world.gen.Climate;
import com.wf.wflib.world.api.AllocationExtension;
import com.wf.wflib.world.api.AllocationExtensions;
import com.wf.wflib.world.api.AnomalySiteSystem;
import com.wf.wflib.world.api.GoFmt;
import com.wf.wflib.world.api.ResourceGenerators;
import com.wf.wflib.world.gen.ResourcesGen;
import com.wf.wflib.world.gen.RoadRouter;
import com.wf.wflib.world.gen.WfConfig;
import com.wf.wflib.world.live.WfBase;
import com.wf.wflib.world.live.WfLive;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.world.api.AllocationIndex;
import com.wf.wflib.world.api.PlanetShape;
import com.wf.wflib.world.api.client.PlanetGlobe;

/** wfworld editor: Go preview page's controls over the exact in-game preview. */
public final class WfEditorScreen extends WorldPreviewScreen {

    private static final int PANEL_W = 236;
    private static final int TOP = 26;
    /** Go page SLIDERS: key, label, lo, hi, step, integer. */
    private static final Object[][] SLIDERS = {
            { "size", "Zone size", 4000, 200000, 1, true },
            { "planet_face", "Planet face", WfConfig.MIN_PLANET_FACE, 100000, 16, true },
            { "continents", "Continents", 1, 12, 1, true },
            { "land_fraction", "Land fraction", 0.05, 0.85, 0.005, false },
            { "coast_detail", "Coast detail", 0, 0.6, 0.005, false },
            { "warp_amplitude", "Coast warp", 0, 8000, 10, false },
            { "shelf_width", "Shelf width", 0.02, 0.5, 0.005, false },
            { "river_width", "River width", 0, 0.3, 0.001, false },
            { "ridges_floor", "Ridges floor", 0, 0.9, 0.005, false },
            { "mountain_amplitude", "Mtn height", 0, 3, 0.01, false },
            { "mountain_coverage", "Mtn coverage", 0, 2, 0.01, false },
            { "natural_relief", "Natural ranges", 0, 1, 0.01, false },
            { "cliff_amplitude", "Sea cliffs", 0, 3, 0.01, false },
            { "land_relief", "Land relief", 0.2, 2.5, 0.01, false },
            { "land_height", "Land height", -120, 200, 1, false },
            { "temp_dither", "Temp dither", 0, 0.5, 0.005, false },
            { "moist_dither", "Moist dither", 0, 0.5, 0.005, false },
            { "orographic", "Orographic", 0, 1, 0.01, false } };
    private static final Set<String> SHOWN_ELSEWHERE = Set.of("size", "planet_face", "continents", "land_fraction", "coast_detail",
            "warp_amplitude", "shelf_width", "river_width", "ridges_floor", "mountain_amplitude", "mountain_coverage",
            "natural_relief", "cliff_amplitude", "land_relief", "land_height", "temp_dither", "moist_dither", "orographic", "world_seed",
            "layout_seed", "roads", "zone_shape", "road_seed", "bands", "temperature", "moisture", "resources",
            "anomalies", "spawns");
    private static final int[] LAYER_COLOURS = { 0xe6194b, 0x3cb44b, 0x4363d8, 0xf58231, 0x911eb4, 0x42d4f4,
            0xf032e6, 0xbfef45, 0x469990, 0x9a6324 };
    private static final int SPAWN_COLOUR = 0xFF40F0A0;
    private static final List<String> GRIDS = List.of("256", "384", "512", "768");
    private static final List<String> VIEWS = List.of("biomes", "classes", "terrain", "density", "richness", "zone");
    /** Adds the planet as it looks from space. */
    private static final List<String> PLANET_VIEWS = List.of("real", "biomes", "classes", "terrain", "density", "richness", "zone");

    private final Screen parent;
    private final WfSession session;
    @Nullable
    private final CreateWorldApply apply;
    private final Panel panel = new Panel(0, PANEL_W);
    private WfConfig cfg;
    @Nullable
    private WfSession.Snapshot shown;
    private int grid = 384;
    private float shadeAmount = 1.0F;
    private boolean shadeBiomes;
    private String view = "biomes";
    private final Set<String> open = new HashSet<>(Set.of("World", "Terrain", "Resource layers", "Output"));
    private String status = "";
    private String notice = "";

    // resource-layer UI state (Go page: layerOn, edit, placed, selZone)
    private final List<Boolean> layerOn = new ArrayList<>();
    private int edit = -1;
    private final List<Object[]> placed = new ArrayList<>();
    @Nullable
    private String selZone;
    private String newSystem = "ore_vein";
    private String newTarget = "";
    private String newZoneName = "";
    private String newZoneType = "circle";
    private boolean placing;
    private boolean anomPlacing;
    private boolean spawnPlacing;
    private double placeR = 2000, placeW = 4, placeF = 30, anomR = 1500, spawnR = 500;
    @Nullable
    private double[] drag;
    private double dragTo;

    // overlays
    private List<WfLive.RuleView> overlays = List.of();
    private long overlayKey;
    @Nullable
    private DynamicTexture tint;
    private DynamicTexture classTex;
    private ResourceLocation classId;
    private String classKey = "";
    private ResourceLocation tintId;

    // chunk window (Go page win/painter)
    private int winCx, winCz, winN = 128;
    private String winSystem = "";
    private boolean painting, erasing, chunksOpen, chartsOpen, layoutOpen;
    private String paintTarget = "";
    private static final List<String> SITE_CHOICES = List.of("none", "known", "unknown");
    private String paintSite = SITE_CHOICES.getFirst();
    private double paintRich = 1;
    private int brush = 1;
    @Nullable
    private WfLive.Assign winAssign;
    @Nullable
    private WfLive.Eval winSurface;
    private String winKey = "";
    @Nullable
    private DynamicTexture winTex;
    private ResourceLocation winTexId;
    @Nullable
    private int[] hoverChunk;
    private List<String> inspect = List.of("hover a chunk");
    @Nullable
    private LinkedHashMap<String, int[]> stroke;

    // Go page: Generate ore distribution
    final List<GeneratorTab> generators = ResourceGenerators.REGISTRY.values().stream().map(GeneratorTab::new)
            .toList();

    /** Create World only: write + select the pack. */
    public interface CreateWorldApply {
        void apply(WfConfig cfg, com.wf.wflib.world.gen.WfPack pack);
    }

    /** Null on a flat world, or while nothing was built. */
    @Nullable
    private PlanetGlobe globe;
    /** What the globe shows: newer than {@link #shown} while figures and roads are worked out. */
    @Nullable
    private WfSession.Land land;
    /** Planet: globe, else the six faces laid flat (chunk painting, profiles). */
    private boolean round = true;
    /** What the mouse button that went down on the globe turns; -1 none. */
    private int turning = -1;
    /** Road links as directions, for {@link #roadsOf}. */
    private List<double[][]> roadPaths = List.of();
    @Nullable
    private RoadRouter.Network roadsOf;

    /** Create World on a planet: opens the star system editor, which comes back to this screen. */
    @Nullable
    private Consumer<WfEditorScreen> starSystem;

    public WfEditorScreen withStarSystem(Consumer<WfEditorScreen> open) {
        starSystem = open;
        return this;
    }

    /** Another screen over this one, which stays as it is. */
    public void leaveFor(Screen child) {
        openChild(child);
    }

    public WfEditorScreen(Screen parent, WfBase base, @Nullable CreateWorldApply apply) {
        this(parent, new WfSession(base), base.initial, apply);
    }

    private WfEditorScreen(Screen parent, WfSession session, WfConfig initial, @Nullable CreateWorldApply apply) {
        super(parent, new Pending(), session.base.context, null, null, false);
        this.parent = parent;
        this.session = session;
        this.apply = apply;
        this.cfg = initial.copy();
        status = "config from " + session.base.initialSource;
        session.submit(cfg, grid);
    }

    @Override
    protected int mapLeft() {
        return PANEL_W;
    }

    @Override
    protected void init() {
        super.init();
        panel.top = TOP;
        panel.bottom = height;
        rebuild();
    }

    private void changed() {
        session.submit(cfg, grid);
    }

    // ---------- snapshot ----------

    private void poll() {
        if (session.land != land) {
            land = session.land;
            showGlobe();
        }
        WfSession.Snapshot s = session.snapshot;
        if (s == null || s == shown) {
            return;
        }
        boolean engineChanged = shown == null || shown.live() != s.live();
        if (shown == null) {
            // Go preview frames ±EXTENT*R.
            double[] m = s.cfg().isPlanet() ? WfLive.planetView(s.cfg())
                    : new double[] { 0, 0, WfLive.EXTENT * s.cfg().zoneRadius() };
            view(new double[] { m[0], m[1], 2 * m[2] / Math.max(1, Math.min(width - mapLeft(), height - TOP)) });
        }
        shown = s;
        if (s.cfg().isPlanet() && globe == null) {
            globe = PlanetGlobe.Provider.create();
            view = "real";
            rebuild();
        }
        if (engineChanged) {
            WfLive live = s.live();
            swapBackend(new LocalBackend(() -> live.engine, true));
            show(layer(), null);
        }
        overlayKey = -1;
        winKey = "";
        applyView();
        status = String.format(Locale.ROOT, "exact terrain %d ms (%d² grid), registries %d ms, total %d ms",
                s.evalMs(), s.overview().n, s.terrainMs(), s.totalMs());
    }

    private int ruleOffset() {
        WfLive live = shown == null ? null : shown.live();
        if (live == null || live.allocation == null) {
            return 0;
        }
        return live.allocation.ruleCount() - rules().size();
    }

    private void applyView() {
        switch (view) {
            case "real", "biomes" -> show(Layer.BIOMES, null);
            case "terrain", "classes" -> show(Layer.TERRAIN, null);
            case "density", "richness" -> {
                if (edit >= 0 && shown != null && shown.live().allocation != null) {
                    show(Layer.FIELD, "alloc/" + (view.equals("density") ? "rule/" : "richness/") + (ruleOffset() +
                            edit));
                } else {
                    show(Layer.TERRAIN, null);
                }
            }
            case "zone" -> {
                if (selZone != null && shown != null && shown.live().allocation != null &&
                        shown.live().allocation.zoneNames().contains(selZone)) {
                    show(Layer.FIELD, "alloc/zone/" + selZone);
                } else {
                    show(Layer.TERRAIN, null);
                }
            }
            default -> {}
        }
        shade((view.equals("biomes") || view.equals("real")) && !shadeBiomes ? 0 : shadeAmount);
        if (view.equals("classes")) {
            paintClasses();
        }
        showGlobe();
    }

    /** Go biome-class map: overview classes, hillshaded (Go hillshade, zf 6k) when Shade biomes. */
    private void paintClasses() {
        WfSession.Snapshot s = shown;
        if (s == null) {
            return;
        }
        String key = s.gen() + "|" + shadeBiomes + "|" + shadeAmount;
        if (key.equals(classKey)) {
            return;
        }
        classKey = key;
        WfLive.Eval e = s.overview();
        int n = e.n;
        if (classTex == null || classTex.getPixels().getWidth() != n) {
            if (classTex != null) {
                minecraft.getTextureManager().release(classId);
            }
            classTex = new DynamicTexture(new NativeImage(NativeImage.Format.RGBA, n, n, true));
            classId = Ids.of(WFLib.MODID, "wfworld/classes_" +
                    System.identityHashCode(this));
            minecraft.getTextureManager().register(classId, classTex);
        }
        double zf = shadeBiomes ? 6 * shadeAmount : 0;
        double spacing = e.xs[1] - e.xs[0];
        double lx = -0.5, lup = 0.5, lz = Math.sqrt(0.5);
        NativeImage img = classTex.getPixels();
        for (int r = 0; r < n; r++) {
            for (int c = 0; c < n; c++) {
                int col = Integer.parseInt(WfLive.BIOMES[s.classes()[r * n + c]][1].substring(1), 16);
                double sh = 1;
                if (zf > 0) {
                    // Rows run +z = screen down; Go's run +z = screen up.
                    double dx = (e.height[r * n + Math.min(n - 1, c + 1)] - e.height[r * n + Math.max(0, c - 1)])
                            / (2 * spacing) * zf;
                    double dup = (e.height[Math.max(0, r - 1) * n + c] - e.height[Math.min(n - 1, r + 1) * n + c])
                            / (2 * spacing) * zf;
                    double d = (-dx * lx - dup * lup + lz) / Math.sqrt(dx * dx + dup * dup + 1);
                    sh = Math.min(1.35, Math.max(0.35, d / lz));
                }
                int rr = (int) Math.min(255, ((col >> 16) & 255) * sh);
                int gg = (int) Math.min(255, ((col >> 8) & 255) * sh);
                int bb = (int) Math.min(255, (col & 255) * sh);
                img.setPixelRGBA(c, r, FastColor.ABGR32.color(255, bb, gg, rr));
            }
        }
        classTex.upload();
    }

    // ---------- resources model ----------

    private List<JsonObject> rules() {
        return cfg.resources.rules();
    }

    private TreeMap<String, JsonObject> zones() {
        return cfg.resources.zones;
    }

    private static String sysName(String s) {
        for (var e : ResourcesGen.systems().entrySet()) {
            if (e.getValue().equals(s)) {
                return e.getKey();
            }
        }
        return s;
    }

    private static String str(JsonObject o, String k) {
        return o.get(k) instanceof JsonPrimitive p ? p.getAsString() : "";
    }

    private static List<String> ruleTargets(JsonObject r) {
        List<String> out = new ArrayList<>();
        if (r.get("mix") instanceof JsonArray mix) {
            mix.forEach(m -> out.add(str(m.getAsJsonObject(), "target")));
        } else if (r.get("targets") instanceof JsonArray t) {
            t.forEach(x -> out.add(x.getAsString()));
        }
        return out;
    }

    private static String ruleLabel(JsonObject r) {
        String n = str(r, "name");
        if (!n.isEmpty()) {
            return n;
        }
        String t = String.join(",", ruleTargets(r));
        return t.isEmpty() ? "(no target)" : t;
    }

    private static List<String> zoneRefs(JsonObject z) {
        List<String> out = new ArrayList<>();
        for (String k : List.of("zones", "subtract")) {
            if (z.get(k) instanceof JsonArray a) {
                a.forEach(e -> out.add(e.getAsString()));
            }
        }
        if (z.get("zone") instanceof JsonPrimitive p) {
            out.add(p.getAsString());
        }
        return out;
    }

    private List<String> zoneUsers(String name) {
        List<String> out = new ArrayList<>();
        zones().forEach((k, z) -> {
            if (zoneRefs(z).contains(name)) {
                out.add("zone " + k);
            }
        });
        for (JsonObject r : rules()) {
            boolean uses = str(r, "select").equals(name);
            if (r.get("layers") instanceof JsonArray ls) {
                for (JsonElement l : ls) {
                    uses |= str(l.getAsJsonObject(), "zone").equals(name);
                }
            }
            if (uses) {
                out.add("layer " + ruleLabel(r));
            }
        }
        return out;
    }

    private static JsonArray strings(List<String> v) {
        JsonArray a = new JsonArray();
        v.forEach(a::add);
        return a;
    }

    private static List<String> listOf(String s) {
        List<String> out = new ArrayList<>();
        for (String p : s.split(",")) {
            if (!p.trim().isEmpty()) {
                out.add(p.trim());
            }
        }
        return out;
    }

    private static void setNum(JsonObject o, String k, @Nullable Double v) {
        if (v == null || v.isNaN()) {
            o.remove(k);
        } else {
            o.addProperty(k, v);
        }
    }

    private void resetResources() {
        layerOn.clear();
        edit = -1;
        overlays = List.of();
        placed.clear();
        selZone = null;
        winSystem = "";
    }

    // ---------- panel ----------

    private boolean section(String name) {
        boolean on = open.contains(name);
        panel.row(Panel.button((on ? "▾ " : "▸ ") + name, b -> {
            if (!open.remove(name)) {
                open.add(name);
            }
            rebuild();
        }));
        return on;
    }

    private void rebuild() {
        for (AbstractWidget w : panel.widgets()) {
            removeWidget(w);
        }
        panel.clear();
        while (layerOn.size() < rules().size()) {
            layerOn.add(true);
        }
        while (layerOn.size() > rules().size()) {
            layerOn.removeLast();
        }
        if (edit >= rules().size()) {
            edit = rules().size() - 1;
        }
        if (edit < 0 && !rules().isEmpty()) {
            edit = 0;
        }
        if (selZone != null && !zones().containsKey(selZone)) {
            selZone = null;
        }
        if (section("World")) {
            worldSection();
        }
        if (section("Spawn areas")) {
            spawnSection();
        }
        if (section("Terrain")) {
            terrainSection();
        }
        if (section("Band thickness")) {
            bandSection();
        }
        if (section("All settings")) {
            allSettings();
        }
        for (GeneratorTab tab : generators) {
            if (section(tab.name())) {
                tab.section(this, panel);
            }
        }
        if (section("Anomaly sites")) {
            anomalySection();
        }
        if (section("Resource layers")) {
            layerSection();
        }
        if (section("Zones")) {
            zoneSection();
        }
        if (section("Chunks")) {
            chunkSection();
        }
        if (section("Output")) {
            outputSection();
        }
        panel.space(8);
        for (AbstractWidget w : panel.widgets()) {
            addWidget(w);
        }
        panel.layout();
    }

    private void worldSection() {
        List<String> presets = new ArrayList<>(List.of("(current)"));
        presets.addAll(new java.util.TreeSet<>(WfConfig.presets().keySet()));
        panel.field("Preset", Panel.cycle("", presets, "(current)", v -> {
            WfConfig p = WfConfig.presets().get(v);
            if (p != null) {
                if (cfg.isPlanet()) {
                    p.onPlanet(cfg.planetFace);
                }
                WfConfig old = cfg;
                cfg = session.base.withDefaultResources(p).copy();
                cfg.worldSeed = old.worldSeed;
                cfg.layoutSeed = old.layoutSeed;
                cfg.roadSeed = old.roadSeed;
                resetResources();
                rebuild();
                changed();
            }
        }));
        panel.field("Grid", Panel.cycle("", GRIDS, Integer.toString(grid), v -> {
            grid = Integer.parseInt(v);
            changed();
        }));
        panel.field("World seed", Panel.integer(cfg.worldSeed, v -> {
            cfg.worldSeed = v;
            changed();
        }));
        panel.field("Layout seed", Panel.integer(cfg.layoutSeed, v -> {
            cfg.layoutSeed = v;
            changed();
        }));
        panel.row(Panel.button("Reroll", b -> {
            cfg.layoutSeed = new Random().nextInt(1_000_000);
            rebuild();
            changed();
        }), Panel.button("Reroute", b -> {
            cfg.roadSeed = new Random().nextInt(1_000_000);
            cfg.roads = true;
            rebuild();
            changed();
        }), Panel.toggle("Roads", cfg.roads, v -> {
            cfg.roads = v;
            changed();
        }));
        panel.row(Panel.slider("Relief shading", 0, 3, 0.05, shadeAmount, false, v -> {
            shadeAmount = (float) v;
            applyView();
        }));
        AbstractWidget shadeToggle = Panel.toggle("Shade biomes", shadeBiomes, v -> {
            shadeBiomes = v;
            applyView();
        });
        if (cfg.isPlanet()) {
            panel.row(shadeToggle);
            if (starSystem != null) {
                panel.row(Panel.button("Star system...", b -> starSystem.accept(this)));
            }
        } else {
            panel.row(shadeToggle, Panel.cycle("Zone", List.of("square", "circle"), cfg.zoneShape, v -> {
                cfg.zoneShape = v;
                changed();
            }));
        }
        if (globe != null) {
            panel.row(Panel.toggle("Globe", round, v -> round = v));
        }
        panel.field("View", Panel.cycle("", cfg.isPlanet() ? PLANET_VIEWS : VIEWS, view, v -> {
            view = v;
            applyView();
        }));
        panel.row(Panel.toggle("Charts", chartsOpen, v -> chartsOpen = v),
                Panel.toggle("Layout", layoutOpen, v -> layoutOpen = v),
                Panel.toggle("Chunks", chunksOpen, v -> chunksOpen = v));
    }

    private void terrainSection() {
        JsonObject tree = cfg.toJsonTree();
        for (Object[] s : SLIDERS) {
            String key = (String) s[0];
            boolean integer = (Boolean) s[5];
            if (key.equals(cfg.isPlanet() ? "size" : "planet_face")) {
                continue;
            }
            panel.row(Panel.slider((String) s[1], ((Number) s[2]).doubleValue(), ((Number) s[3]).doubleValue(),
                    ((Number) s[4]).doubleValue(), tree.get(key).getAsDouble(), integer, v -> {
                        setKey(key, integer ? new JsonPrimitive((long) v) : new JsonPrimitive(v));
                        changed();
                    }));
        }
    }

    /** One config key through JSON (field types from the schema). */
    private void setKey(String key, JsonElement v) {
        JsonObject tree = cfg.toJsonTree();
        tree.add(key, v);
        try {
            cfg = WfConfig.parse(tree.toString());
            notice = "";
        } catch (RuntimeException e) {
            notice = String.valueOf(e.getMessage());
        }
    }

    private void bandSection() {
        if (cfg.temperature != null && !cfg.temperature.isEmpty()) {
            panel.hint("explicit temperature curve: band widths do nothing");
        }
        double[] edges = Climate.bandEdges(cfg.bands);
        for (int i = 0; i < cfg.bands.size(); i++) {
            WfConfig.Band b = cfg.bands.get(i);
            int at = i;
            String thick = GoFmt.comma((edges[i + 1] - edges[i]) * cfg.zoneRadius()) + " blk";
            panel.row(Panel.slider(b.name + " (" + thick + ")", 0.01, 0.6, 0.005, Mth.clamp(b.width, 0.01, 0.6),
                    false, v -> {
                        b.width = v;
                        changed();
                    }));
            panel.cols(new int[] { 70, 64, 52, 30 }, Panel.edit(b.name, "name", v -> {
                b.name = v;
                changed();
            }), Panel.cycle("", Climate.BAND_ORDER, b.temperature, v -> {
                b.temperature = v;
                changed();
            }), Panel.number(b.moisture, false, "moist", v -> {
                if (v != null) {
                    b.moisture = v;
                    changed();
                }
            }), Panel.button("×", x -> {
                cfg.bands.remove(at);
                rebuild();
                changed();
            }));
        }
        panel.row(Panel.button("+ band", b -> {
            cfg.bands.add(new WfConfig.Band("band" + cfg.bands.size(), 0.1, "temperate", 0.0));
            rebuild();
            changed();
        }));
        panel.field("Temperature", Panel.edit(knots(cfg.temperature), "lat:value, ... (blank = bands)", v -> {
            cfg.temperature = parseKnots(v);
            changed();
        }));
        panel.field("Moisture", Panel.edit(knots(cfg.moisture), "lat:value, ... (blank = bands)", v -> {
            cfg.moisture = parseKnots(v);
            changed();
        }));
    }

    private static String knots(@Nullable List<double[]> k) {
        if (k == null) {
            return "";
        }
        List<String> out = new ArrayList<>();
        k.forEach(p -> out.add(Panel.fmt(p[0]) + ":" + Panel.fmt(p[1])));
        return String.join(", ", out);
    }

    @Nullable
    private static List<double[]> parseKnots(String s) {
        if (s.isBlank()) {
            return null;
        }
        List<double[]> out = new ArrayList<>();
        for (String p : listOf(s)) {
            String[] kv = p.split(":");
            try {
                out.add(new double[] { Double.parseDouble(kv[0].trim()), Double.parseDouble(kv[1].trim()) });
            } catch (RuntimeException e) {
                return null;
            }
        }
        return out;
    }

    /** Every scalar config key not on a slider/button above, typed by the schema. */
    private void allSettings() {
        for (Field f : WfConfig.class.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())) {
                continue;
            }
            SerializedName sn = f.getAnnotation(SerializedName.class);
            String key = sn != null ? sn.value() : f.getName();
            if (SHOWN_ELSEWHERE.contains(key)) {
                continue;
            }
            Class<?> t = f.getType();
            Object v;
            try {
                v = f.get(cfg);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
            if (t == boolean.class) {
                panel.field(key, Panel.toggle("", (Boolean) v, x -> {
                    setKey(key, new JsonPrimitive(x));
                    changed();
                }));
            } else if (t == String.class) {
                panel.field(key, Panel.edit(v == null ? "" : (String) v, key.equals("resource_catalog") ? "null" : "",
                        x -> {
                            setKey(key, key.equals("resource_catalog") && x.isBlank() ? com.google.gson.JsonNull
                                    .INSTANCE : new JsonPrimitive(x));
                            changed();
                        }));
            } else if (t == int.class || t == long.class || t == Integer.class) {
                panel.field(key, Panel.number(v == null ? 0 : ((Number) v).doubleValue(), v == null,
                        t == Integer.class ? "null" : "", x -> {
                            setKey(key, x == null ? com.google.gson.JsonNull.INSTANCE : new JsonPrimitive(
                                    (long) Math.rint(x)));
                            changed();
                        }));
            } else if (t == double.class || t == Double.class) {
                panel.field(key, Panel.number(v == null ? 0 : (Double) v, v == null, t == Double.class ? "null" : "",
                        x -> {
                            setKey(key, x == null ? com.google.gson.JsonNull.INSTANCE : new JsonPrimitive(x));
                            changed();
                        }));
            }
        }
        panel.hint("resources.grids (cells in chunks), dimension, extensions:");
        WfConfig.Resources r = cfg.resources;
        for (String sys : ResourcesGen.defaultGrids().keySet()) {
            int have = cfg.resourceGrids().get(sys);
            panel.field(sysName(sys) + " grid", Panel.number(have, false, "", x -> {
                if (x != null && x > 0) {
                    if (r.grids == null) {
                        r.grids = new TreeMap<>();
                    }
                    r.grids.put(sysName(sys), (int) Math.rint(x));
                    changed();
                }
            }));
        }
        panel.field("dimension", Panel.edit(r.dimension, "", x -> {
            r.dimension = x;
            changed();
        }));
        for (AllocationExtension<?> ext : AllocationExtensions.all()) {
            panel.field(ext.key(), Panel.edit(json(r.extensions.get(ext.key())), ext.hint(), x -> {
                List<JsonObject> l = jsonList(x);
                if (l == null) {
                    r.extensions.remove(ext.key());
                } else {
                    r.extensions.put(ext.key(), l);
                }
                changed();
            }));
        }
    }

    private static String json(@Nullable List<JsonObject> l) {
        return l == null ? "" : WfConfig.GSON.toJson(WfConfig.array(l)).replace("\n", "").replaceAll("\\s+", " ");
    }

    @Nullable
    private static List<JsonObject> jsonList(String s) {
        if (s.isBlank()) {
            return null;
        }
        try {
            List<JsonObject> out = new ArrayList<>();
            com.google.gson.JsonParser.parseString(s).getAsJsonArray().forEach(e -> out.add(e.getAsJsonObject()));
            return out;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void spawnSection() {
        panel.hint("Players start and respawn at a random dry spot inside one of these. Each player keeps the same " +
                "area; a bed or respawn anchor still wins. None = vanilla spawn.");
        panel.row(Panel.toggle("Place area", spawnPlacing, v -> {
            spawnPlacing = v;
            if (v) {
                placing = false;
                anomPlacing = false;
            }
            rebuild();
        }), Panel.button("Undo area", b -> {
            if (!cfg.spawns().isEmpty()) {
                cfg.spawns.removeLast();
                rebuild();
                changed();
            }
        }));
        panel.field("new area radius", Panel.number(spawnR, false, "", v -> {
            if (v != null) {
                spawnR = Math.max(1, v);
            }
        }));
        if (cfg.spawns().isEmpty()) {
            panel.hint("no areas: Place area, then click (or drag a radius on) the map");
        }
        for (int i = 0; i < cfg.spawns.size(); i++) {
            WfConfig.SpawnArea a = cfg.spawns.get(i);
            int at = i;
            panel.cols(new int[] { panel.inner() - 24, 22 }, Panel.button("spawn " + i, b -> {}), Panel.button("×",
                    b -> {
                        cfg.spawns.remove(at);
                        rebuild();
                        changed();
                    }));
            spawnNum("x", a.x, v -> a.x = v);
            spawnNum("z", a.z, v -> a.z = v);
            spawnNum("radius", a.radius, v -> a.radius = Math.max(1, v));
        }
    }

    private void spawnNum(String label, int v, java.util.function.IntConsumer set) {
        panel.field(label, Panel.number(v, false, "", x -> {
            if (x != null) {
                set.accept((int) Math.rint(x));
                changed();
            }
        }));
    }

    // ---------- anomalies (Go page buildAnomalies) ----------

    private static final double[] ANOM_TIERS = { 1, 0.5, 0, 0 };

    private void rematerialize() {
        cfg = cfg.copy();
        rebuild();
        changed();
    }

    private void anomalySection() {
        panel.hint("WFLib anomaly sites (tier 4 hardest, richest). Fields: peak tier at the middle, a tier less each " +
                "ring out. Outside fields each tier keeps its base share. Builds the \"anomalies: tier N\" layers.");
        WfConfig.Anomalies a = cfg.anomalies;
        panel.row(Panel.toggle("Anomalies", a != null, v -> {
            if (v) {
                WfConfig.Anomalies n = new WfConfig.Anomalies();
                n.tiers = new ArrayList<>(List.of(1.0, 0.5, 0.0, 0.0));
                n.fields = new ArrayList<>();
                cfg.anomalies = n;
            } else {
                cfg.anomalies = null;
            }
            rematerialize();
        }), Panel.toggle("Place field", anomPlacing, v -> {
            anomPlacing = v;
            if (v) {
                placing = false;
                spawnPlacing = false;
            }
            rebuild();
        }), Panel.button("Undo field", b -> {
            if (cfg.anomalies != null && cfg.anomalies.fields != null && !cfg.anomalies.fields.isEmpty()) {
                cfg.anomalies.fields.removeLast();
                rematerialize();
            }
        }));
        if (a == null) {
            return;
        }
        List<Double> tiers = a.tiers != null ? a.tiers : new ArrayList<>(List.of(1.0, 0.5, 0.0, 0.0));
        for (int i = 0; i < tiers.size(); i++) {
            int at = i;
            panel.field("base tier " + (i + 1), Panel.number(tiers.get(i), false, "", v -> {
                if (a.tiers == null) {
                    a.tiers = new ArrayList<>(tiers);
                }
                a.tiers.set(at, Math.max(0, v == null ? 0 : v));
                rematerialize();
            }));
        }
        panel.row(Panel.toggle("Auto fields", a.auto != null, v -> {
            if (v) {
                WfConfig.AnomalyAuto au = new WfConfig.AnomalyAuto();
                au.cellSize = 6000;
                au.share = 0.12;
                au.depth = 2000;
                au.peak = 4;
                au.density = 4;
                au.warp = 300;
                au.seed = "anomalies";
                a.auto = au;
            } else {
                a.auto = null;
            }
            rematerialize();
        }));
        if (a.auto != null) {
            WfConfig.AnomalyAuto au = a.auto;
            anomNum("cell_size", au.cellSize, x -> au.cellSize = x);
            anomNum("share", au.share, x -> au.share = x);
            anomNum("depth", au.depth, x -> au.depth = x);
            anomNum("peak", au.peak, x -> au.peak = (int) Math.rint(x));
            anomNum("density", au.density, x -> au.density = x);
            anomNum("warp", au.warp, x -> au.warp = x);
            panel.field("seed", Panel.edit(au.seed == null ? "" : au.seed, "anomalies", x -> {
                au.seed = x;
                rematerialize();
            }));
        }
        List<WfConfig.AnomalyField> fields = a.fields();
        if (fields.isEmpty()) {
            panel.hint("no fields: Place field, then click (or drag a radius on) the map");
        }
        for (int i = 0; i < fields.size(); i++) {
            WfConfig.AnomalyField f = fields.get(i);
            int at = i;
            panel.cols(new int[] { panel.inner() - 24, 22 }, Panel.button("field " + i + ": " + GoFmt.comma(f.x) + ", "
                    + GoFmt.comma(f.z), b -> {}), Panel.button("×", b -> {
                        fields.remove(at);
                        rematerialize();
                    }));
            anomNum("radius", f.radius, x -> f.radius = x);
            anomNum("peak tier", f.peak, x -> f.peak = (int) Math.rint(x));
            anomNum("density", f.density, x -> f.density = x);
            anomNum("falloff", f.falloff, x -> f.falloff = x);
        }
        panel.field("new field radius", Panel.number(anomR, false, "", x -> {
            if (x != null) {
                anomR = x;
            }
        }));
        if (cfg.anomalies.caves == null) {
            panel.row(Panel.button("+ cave fields", b -> {
                WfConfig.AnomalyCaves ca = new WfConfig.AnomalyCaves();
                ca.count = 8;
                ca.artefacts = 40;
                cfg.anomalies.caves = ca;
                rematerialize();
            }));
        } else {
            WfConfig.AnomalyCaves ca = cfg.anomalies.caves;
            panel.cols(new int[] { panel.inner() - 24, 22 }, Panel.button("cave fields", b -> {}),
                    Panel.button("×", b -> {
                        cfg.anomalies.caves = null;
                        rematerialize();
                    }));
            anomNum("count", ca.count, x -> ca.count = (int) Math.rint(x));
            anomNum("artefacts", ca.artefacts, x -> ca.artefacts = (int) Math.rint(x));
            anomNum("spacing", ca.spacing, x -> ca.spacing = x);
        }
    }

    private void anomNum(String label, double v, java.util.function.DoubleConsumer set) {
        panel.field(label, Panel.number(v, false, "", x -> {
            if (x != null) {
                set.accept(x);
                rematerialize();
            }
        }));
    }

    // ---------- resource layers (Go page buildLayers / buildRuleEditor) ----------

    private void layerSection() {
        List<JsonObject> rs = rules();
        if (rs.isEmpty()) {
            panel.hint("no resource layers: pick a system + target and add one");
        }
        for (int i = 0; i < rs.size(); i++) {
            JsonObject r = rs.get(i);
            int at = i;
            String tag = ("assign".equals(str(r, "mode")) ? "assign " : "") + sysName(str(r, "system"));
            WfLive.RuleView o = overlays.stream().filter(x -> x.index() == at).findFirst().orElse(null);
            String stats = o == null ? "" : String.format(Locale.ROOT, " §8%.2f", o.mean());
            var name = Panel.button((i == edit ? "§e" : "") + ruleLabel(r) + " §7" + tag + stats, b -> {
                edit = at;
                rebuild();
                applyView();
                overlayKey = -1;
            });
            if (o != null) {
                name.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(o.label() + "\n" +
                        landStats(o))));
            }
            panel.cols(new int[] { 20, panel.inner() - 46, 22 }, Panel.button(layerOn.get(i) ? "§a■" : "§8□", b -> {
                layerOn.set(at, !layerOn.get(at));
                overlayKey = -1;
                rebuild();
            }), name, Panel.button("×", b -> deleteRule(at)));
        }
        List<String> systems = new ArrayList<>(ResourcesGen.systems().keySet());
        // The default one comes with an ore mod.
        if (!systems.isEmpty() && !systems.contains(newSystem)) {
            newSystem = systems.getFirst();
        }
        panel.cols(new int[] { 80, panel.inner() - 104, 22 }, Panel.cycle("", systems, newSystem, v -> newSystem = v),
                Panel.edit(newTarget, "target id", v -> newTarget = v), Panel.button("…", b -> pickTarget(newSystem,
                        newTarget, v -> {
                            newTarget = v;
                            rebuild();
                        })));
        panel.row(Panel.button("+ weight", b -> addRule("weight")), Panel.button("+ assign", b -> addRule("assign")));
        ruleEditor();
        panel.row(Panel.toggle("Place", placing, v -> {
            placing = v;
            if (v) {
                anomPlacing = false;
                spawnPlacing = false;
            }
            rebuild();
        }), Panel.button("Undo zone", b -> undoPlace()));
        panel.cols(new int[] { 70, 70, 70 }, Panel.number(placeR, false, "R", v -> {
            if (v != null) {
                placeR = v;
            }
        }), Panel.number(placeW, false, "W", v -> {
            if (v != null) {
                placeW = v;
            }
        }), Panel.number(placeF, false, "F%", v -> {
            if (v != null) {
                placeF = v;
            }
        }));
        panel.hint("Place: click the map = circle radius R into the selected layer; drag = radius. W = density " +
                "inside, F% = falloff. Shift-click without Place = move the chunk window.");
    }

    private void pickTarget(String system, String current, Consumer<String> set) {
        List<String> ids = new ArrayList<>();
        session.base.catalogEntries(ResourcesGen.systemId(system)).forEach(e -> ids.add(e.get("id").getAsString()));
        if (ResourcesGen.systemId(system).equals(AnomalySiteSystem.INSTANCE.id())) {
            for (int t = 1; t <= AnomalyRules.TIERS; t++) {
                ids.add(AnomalySiteSystem.TARGET_PREFIX + t);
            }
        }
        ids.add("*");
        ids.add("");
        openChild(new FieldSelectScreen(Component.literal(system + " targets"), this, ids, current, set));
    }

    private void addRule(String mode) {
        String target = newTarget.trim();
        if (target.isEmpty()) {
            notice = "layer needs a target id";
            return;
        }
        JsonObject r = new JsonObject();
        r.addProperty("name", target);
        r.addProperty("system", newSystem);
        r.add("targets", strings(List.of(target)));
        r.addProperty("base", mode.equals("assign") ? 0 : 1);
        r.add("layers", new JsonArray());
        if (mode.equals("assign")) {
            r.addProperty("mode", "assign");
        }
        rules().add(r);
        edit = rules().size() - 1;
        rebuild();
        changed();
    }

    private void deleteRule(int i) {
        JsonObject gone = rules().remove(i);
        if (edit >= i) {
            edit--;
        }
        if (gone.get("layers") instanceof JsonArray ls) {
            for (JsonElement l : ls) {
                String z = str(l.getAsJsonObject(), "zone");
                if (z.startsWith("place_") && zoneUsers(z).isEmpty()) {
                    zones().remove(z);
                }
            }
        }
        placed.removeIf(p -> p[0] == gone);
        rebuild();
        changed();
    }

    private void ruleEditor() {
        if (edit < 0 || edit >= rules().size()) {
            return;
        }
        JsonObject r = rules().get(edit);
        boolean assign = "assign".equals(str(r, "mode"));
        panel.text("§fLayer: " + ruleLabel(r), 0xFFFFFFFF);
        panel.field("name", Panel.edit(str(r, "name"), "", v -> {
            if (v.isEmpty()) {
                r.remove("name");
            } else {
                r.addProperty("name", v);
            }
            changed();
        }));
        panel.field("system", Panel.cycle("", new ArrayList<>(ResourcesGen.systems().keySet()), sysName(str(r,
                "system")), v -> {
                    r.addProperty("system", v);
                    changed();
                }));
        panel.field("mode", Panel.cycle("", List.of("weight", "assign"), assign ? "assign" : "weight", v -> {
            if (v.equals("assign")) {
                r.addProperty("mode", "assign");
            } else {
                r.remove("mode");
                r.remove("select");
                r.remove("known");
                r.remove("count");
                r.remove("spacing");
                if (r.has("mix")) {
                    r.add("targets", strings(ruleTargets(r)));
                    r.remove("mix");
                }
            }
            rebuild();
            changed();
        }));
        panel.cols(new int[] { 96, panel.inner() - 120, 22 }, null, Panel.edit(String.join(", ", ruleTargets(r)),
                assign ? "a, b" : "a, b or *", v -> setTargets(r, listOf(v))), Panel.button("…", b -> pickTarget(
                        sysName(str(r, "system")), "", v -> {
                            List<String> t = new ArrayList<>(ruleTargets(r));
                            t.add(v);
                            setTargets(r, t);
                            rebuild();
                        })));
        if (assign) {
            List<String> shares = new ArrayList<>();
            if (r.get("mix") instanceof JsonArray mix) {
                mix.forEach(m -> shares.add(Panel.fmt(m.getAsJsonObject().get("share").getAsDouble())));
            }
            panel.field("shares", Panel.edit(String.join(", ", shares), "equal", v -> {
                List<String> s = listOf(v);
                List<String> t = ruleTargets(r);
                if (!s.isEmpty()) {
                    JsonArray mix = new JsonArray();
                    for (int k = 0; k < t.size(); k++) {
                        JsonObject m = new JsonObject();
                        m.addProperty("target", t.get(k));
                        double sh = 1;
                        try {
                            sh = k < s.size() ? Double.parseDouble(s.get(k)) : 1;
                        } catch (NumberFormatException ignored) {
                        }
                        m.addProperty("share", sh);
                        mix.add(m);
                    }
                    r.add("mix", mix);
                    r.remove("targets");
                } else if (r.has("mix")) {
                    r.add("targets", strings(t));
                    r.remove("mix");
                }
                changed();
            }));
            List<String> names = new ArrayList<>(List.of(""));
            names.addAll(zones().keySet());
            panel.field("select by", Panel.cycle("", names, str(r, "select"), v -> {
                if (v.isEmpty()) {
                    r.remove("select");
                } else {
                    r.addProperty("select", v);
                }
                changed();
            }));
            panel.field("known chance", Panel.number(r.has("known") ? r.get("known").getAsDouble() : 0,
                    !r.has("known"), "no map sites", v -> {
                        setNum(r, "known", v == null ? null : Math.min(Math.max(v, 0), 1));
                        changed();
                    }));
            panel.field("exact count", Panel.number(r.has("count") ? r.get("count").getAsDouble() : 0,
                    !r.has("count"), "by probability", v -> {
                        setNum(r, "count", v == null ? null : (double) Math.clamp(Math.round(v), 1, 10_000));
                        if (v == null) {
                            r.remove("spacing");
                        }
                        changed();
                    }));
            panel.field("spacing", Panel.number(r.has("spacing") ? r.get("spacing").getAsDouble() : 0,
                    !r.has("spacing"), "0", v -> {
                        setNum(r, "spacing", v == null || !r.has("count") ? null : Math.max(v, 0));
                        changed();
                    }));
        }
        panel.field(assign ? "base prob." : "base density", Panel.number(r.has("base") ? r.get("base").getAsDouble() :
                1, false, "", v -> {
                    r.addProperty("base", Math.max(0, v == null ? 0 : v));
                    changed();
                }));
        panel.field("base richness", Panel.number(r.has("richness") ? r.get("richness").getAsDouble() : 0,
                !r.has("richness"), "1", v -> {
                    setNum(r, "richness", v);
                    changed();
                }));
        panel.hint("zone | " + (assign ? "prob." : "density") + " | richness");
        if (!(r.get("layers") instanceof JsonArray)) {
            r.add("layers", new JsonArray());
        }
        JsonArray layers = r.getAsJsonArray("layers");
        List<String> zoneNames = new ArrayList<>(zones().keySet());
        for (int k = 0; k < layers.size(); k++) {
            JsonObject l = layers.get(k).getAsJsonObject();
            int at = k;
            panel.cols(new int[] { panel.inner() - 132, 54, 50, 22 }, Panel.cycle("", zoneNames, str(l, "zone"), v -> {
                l.addProperty("zone", v);
                changed();
            }), Panel.number(l.has("weight") ? l.get("weight").getAsDouble() : 0, false, "", v -> {
                l.addProperty("weight", Math.max(0, v == null ? 0 : v));
                changed();
            }), Panel.number(l.has("richness") ? l.get("richness").getAsDouble() : 0, !l.has("richness"), "-", v -> {
                setNum(l, "richness", v);
                changed();
            }), Panel.button("×", b -> {
                layers.remove(at);
                rebuild();
                changed();
            }));
        }
        panel.row(Panel.button("+ zone layer", b -> {
            String z = selZone != null ? selZone : zones().isEmpty() ? null : zones().firstKey();
            if (z == null) {
                notice = "make a zone first";
                return;
            }
            JsonObject l = new JsonObject();
            l.addProperty("zone", z);
            l.addProperty("weight", assign ? 1 : 2);
            layers.add(l);
            rebuild();
            changed();
        }));
        panel.hint(assign ? "Per system cell: hash < probability => this layer holds the cell; earlier layers win " +
                "overlaps; shares (or the select zone's value) pick the target." : "Multiplier on the game's own " +
                "roll; layers lerp density (and richness when set) towards their value by zone membership.");
    }

    private void setTargets(JsonObject r, List<String> t) {
        if (r.get("mix") instanceof JsonArray mix) {
            JsonArray next = new JsonArray();
            for (int k = 0; k < t.size(); k++) {
                JsonObject m = new JsonObject();
                m.addProperty("target", t.get(k));
                m.addProperty("share", k < mix.size() ? mix.get(k).getAsJsonObject().get("share").getAsDouble() : 1);
                next.add(m);
            }
            r.add("mix", next);
        } else {
            r.add("targets", strings(t));
        }
        changed();
    }

    private void undoPlace() {
        if (placed.isEmpty()) {
            return;
        }
        Object[] p = placed.removeLast();
        JsonObject rule = (JsonObject) p[0];
        String name = (String) p[1];
        JsonArray keep = new JsonArray();
        if (rule.get("layers") instanceof JsonArray ls) {
            ls.forEach(l -> {
                if (!str(l.getAsJsonObject(), "zone").equals(name)) {
                    keep.add(l);
                }
            });
        }
        rule.add("layers", keep);
        zones().remove(name);
        rebuild();
        changed();
    }

    // ---------- zones (Go page buildZones / buildZoneEditor) ----------

    private JsonObject zoneDefaults(String type) {
        String first = zones().isEmpty() ? "" : zones().firstKey();
        JsonObject inline = inlineNoise();
        String json = switch (type) {
            case "circle" -> "{\"x\":0,\"z\":0,\"radius\":2000,\"falloff\":500}";
            case "rect" -> "{\"min_x\":-1000,\"min_z\":-1000,\"max_x\":1000,\"max_z\":1000,\"falloff\":300}";
            case "density" -> "{\"function\":\"" + cfg.namespace + ":landmask\",\"min\":-0.11}";
            case "noise" -> "{\"noise\":" + inline + ",\"min\":0.2,\"falloff\":0.1}";
            case "cells" -> "{\"size\":512,\"jitter\":1,\"min\":0,\"max\":0.5,\"falloff\":32}";
            case "intersect", "union", "multiply", "add", "blend" -> "{\"zones\":[]}";
            case "subtract" -> "{\"zone\":\"" + first + "\",\"subtract\":[]}";
            case "invert" -> "{\"zone\":\"" + first + "\"}";
            case "remap" -> "{\"zone\":\"" + first + "\",\"low\":0.3,\"high\":0.7}";
            case "warp" -> "{\"zone\":\"" + first + "\",\"noise\":" + inline + ",\"amplitude\":300}";
            case "continent" -> "{\"index\":0,\"falloff\":300}";
            case "band" -> "{\"band\":\"" + (cfg.bands.isEmpty() ? "" : cfg.bands.getFirst().name) + "\"}";
            case "latitude" -> "{\"min\":0,\"max\":0.3,\"falloff\":400}";
            case "land", "ocean" -> "{\"falloff\":200}";
            default -> "{}";
        };
        JsonObject o = new JsonObject();
        o.addProperty("type", type);
        com.google.gson.JsonParser.parseString(json).getAsJsonObject().entrySet().forEach(e -> o.add(e.getKey(),
                e.getValue()));
        return o;
    }

    private static JsonObject inlineNoise() {
        JsonObject n = new JsonObject();
        n.addProperty("first_octave", -7);
        n.add("amplitudes", com.google.gson.JsonParser.parseString("[1,1]"));
        return n;
    }

    private static final Map<String, String> ZONE_HELP = Map.of(
            "noise", "Registered id (e.g. minecraft:ore_veininess) or inline 'octave: amplitudes'. min/max/falloff in " +
                    "noise units; none => (n+1)/2.",
            "cells", "Voronoi patches ~size blocks across; each cell draws a uniform v. min/max keep cells with v in " +
                    "[min, max): same seed + disjoint ranges = interleaved resources. No min/max => v.",
            "warp", "Displaces the zone's edges by noise * amplitude blocks; zones below must not read density.",
            "blend", "Weighted mean (weights default 1).", "remap", "Smoothstep of the zone between low and high.",
            "subtract", "Zone minus the listed zones, floored at 0.", "multiply", "Product of zones.",
            "add", "Sum, capped at 1.");

    private void zoneSection() {
        if (zones().isEmpty()) {
            panel.hint("no zones");
        }
        for (String name : zones().keySet()) {
            JsonObject z = zones().get(name);
            panel.cols(new int[] { panel.inner() - 24, 22 }, Panel.button((name.equals(selZone) ? "§e" : "") + name +
                    " §7" + str(z, "type"), b -> {
                        selZone = name;
                        view = "zone";
                        rebuild();
                        applyView();
                    }), Panel.button("×", b -> {
                        List<String> users = zoneUsers(name);
                        if (!users.isEmpty()) {
                            notice = name + " still used by " + String.join(", ", users);
                            return;
                        }
                        zones().remove(name);
                        rebuild();
                        changed();
                    }));
        }
        panel.cols(new int[] { panel.inner() - 132, 80, 48 }, Panel.edit(newZoneName, "zone name", v -> newZoneName = v),
                Panel.cycle("", new ArrayList<>(ResourcesGen.ZONE_KEYS.keySet()), newZoneType, v -> newZoneType = v),
                Panel.button("+ zone", b -> {
                    String name = newZoneName.trim();
                    if (name.isEmpty() || zones().containsKey(name)) {
                        notice = "zone needs a new name";
                        return;
                    }
                    zones().put(name, zoneDefaults(newZoneType));
                    selZone = name;
                    newZoneName = "";
                    view = "zone";
                    rebuild();
                    changed();
                }));
        zoneEditor();
    }

    private void zoneEditor() {
        JsonObject z = selZone == null ? null : zones().get(selZone);
        if (z == null) {
            return;
        }
        String type = str(z, "type");
        List<String> allowed = ResourcesGen.ZONE_KEYS.getOrDefault(type, List.of());
        List<String> required = ResourcesGen.ZONE_REQUIRED.getOrDefault(type, List.of());
        List<String> others = new ArrayList<>(zones().keySet());
        others.remove(selZone);
        panel.text("§fZone: " + selZone + " (" + type + ")", 0xFFFFFFFF);
        for (String k : allowed) {
            String label = k + (required.contains(k) ? " *" : "");
            switch (k) {
                case "zone" -> panel.field(label, Panel.cycle("", others, str(z, "zone"), v -> {
                    z.addProperty("zone", v);
                    changed();
                }));
                case "zones", "subtract" -> panel.field(label, Panel.edit(String.join(", ", zoneList(z, k)),
                        String.join(", ", others.subList(0, Math.min(3, others.size()))), v -> {
                            z.add(k, strings(listOf(v)));
                            changed();
                        }));
                case "weights" -> panel.field(label, Panel.edit(String.join(", ", zoneList(z, k)), "1, 1", v -> {
                    List<String> w = listOf(v);
                    if (w.isEmpty()) {
                        z.remove(k);
                    } else {
                        JsonArray a = new JsonArray();
                        for (String s : w) {
                            try {
                                a.add(Double.parseDouble(s));
                            } catch (NumberFormatException e) {
                                return;
                            }
                        }
                        z.add(k, a);
                    }
                    changed();
                }));
                case "noise" -> {
                    JsonElement n = z.get("noise");
                    boolean id = n instanceof JsonPrimitive;
                    panel.field(label, Panel.edit(id ? n.getAsString() : "", "id; blank = inline", v -> {
                        if (v.isBlank()) {
                            z.add("noise", inlineNoise());
                        } else {
                            z.addProperty("noise", v.trim());
                        }
                        changed();
                    }));
                    if (!id) {
                        JsonObject in = n instanceof JsonObject o ? o : inlineNoise();
                        List<String> amps = new ArrayList<>();
                        if (in.get("amplitudes") instanceof JsonArray a) {
                            a.forEach(x -> amps.add(Panel.fmt(x.getAsDouble())));
                        }
                        panel.field("  octave: amps", Panel.edit((in.has("first_octave") ? in.get("first_octave")
                                .getAsInt() : -7) + ": " + String.join(", ", amps), "first_octave: amplitudes", v -> {
                                    String[] p = v.split(":", 2);
                                    try {
                                        JsonObject o = new JsonObject();
                                        o.addProperty("first_octave", (int) Double.parseDouble(p[0].trim()));
                                        JsonArray a = new JsonArray();
                                        for (String s : listOf(p.length > 1 ? p[1] : "")) {
                                            a.add(Double.parseDouble(s));
                                        }
                                        o.add("amplitudes", a);
                                        z.add("noise", o);
                                        changed();
                                    } catch (RuntimeException ignored) {
                                    }
                                }));
                    }
                }
                case "band" -> panel.field(label, Panel.edit(String.join(", ", zoneList(z, "band")), "", v -> {
                    List<String> b = listOf(v);
                    if (b.size() == 1) {
                        z.addProperty("band", b.getFirst());
                    } else {
                        z.add("band", strings(b));
                    }
                    changed();
                }));
                case "function", "seed" -> panel.field(label, Panel.edit(str(z, k), k.equals("seed") ? selZone : "",
                        v -> {
                            if (v.isBlank()) {
                                z.remove(k);
                            } else {
                                z.addProperty(k, v.trim());
                            }
                            changed();
                        }));
                default -> panel.field(label, Panel.number(z.has(k) ? z.get(k).getAsDouble() : 0, !z.has(k), "", v -> {
                    setNum(z, k, v);
                    changed();
                }));
            }
        }
        String help = ZONE_HELP.get(type);
        if (help != null) {
            panel.hint(help);
        }
    }

    private static List<String> zoneList(JsonObject z, String k) {
        List<String> out = new ArrayList<>();
        JsonElement v = z.get(k);
        if (v instanceof JsonArray a) {
            a.forEach(e -> out.add(e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber() ? Panel.fmt(e
                    .getAsDouble()) : e.getAsString()));
        } else if (v instanceof JsonPrimitive p) {
            out.add(p.getAsString());
        }
        return out;
    }

    // ---------- chunk window (Go page buildWindowControls / paint) ----------

    private List<String> systemsInUse() {
        Set<String> out = new LinkedHashSet<>();
        rules().forEach(r -> out.add(sysName(str(r, "system"))));
        cfg.resources.paint().forEach(p -> out.add(sysName(str(p, "system"))));
        return new ArrayList<>(out);
    }

    private void chunkSection() {
        if (winSystem.isEmpty()) {
            List<String> inUse = systemsInUse();
            winSystem = inUse.isEmpty() ? ResourcesGen.systems().keySet().iterator().next() : inUse.getFirst();
        }
        panel.row(Panel.toggle("Show", chunksOpen, v -> chunksOpen = v), Panel.cycle("size", List.of("64", "128",
                "256"), Integer.toString(winN), v -> {
                    winN = Integer.parseInt(v);
                    winKey = "";
                }));
        panel.field("system", Panel.cycle("", new ArrayList<>(ResourcesGen.systems().keySet()), winSystem, v -> {
            winSystem = v;
            winKey = "";
        }));
        panel.row(Panel.toggle("Paint", painting, v -> painting = v), Panel.toggle("Erase", erasing, v -> erasing = v));
        panel.cols(new int[] { panel.inner() - 24, 22 }, Panel.edit(paintTarget, "target ('' = empty)",
                v -> paintTarget = v), Panel.button("…", b -> pickTarget(winSystem, paintTarget, v -> {
                    paintTarget = v;
                    rebuild();
                })));
        panel.cols(new int[] { 100, 100 }, Panel.number(paintRich, false, "richness", v -> {
            if (v != null) {
                paintRich = v;
            }
        }), Panel.cycle("brush", List.of("1", "3", "5", "9"), Integer.toString(brush),
                v -> brush = Integer.parseInt(v)));
        panel.field("map site", Panel.cycle("", SITE_CHOICES, paintSite, v -> paintSite = v));
        panel.hint("Colour = target assigned before the stock roll (paint, then assign rules); outlined = painted; " +
                "dark = forced empty; clear = stock roll. Brightness = richness. Window: chunk " + winCx + ", " + winCz);
    }

    private static String siteChoice(JsonObject paint) {
        return !paint.has("known") ? SITE_CHOICES.getFirst() : paint.get("known").getAsBoolean() ? "known" : "unknown";
    }

    /** Go paintChunks: exclusive systems keep one entry per chunk; features one per (chunk, target). */
    private void paintChunks(List<int[]> chunks) {
        String system = winSystem;
        String target = paintTarget.trim();
        double richness = Math.max(0, paintRich);
        List<JsonObject> list = cfg.resources.paint();
        boolean feature = "minecraft:placed_feature".equals(ResourcesGen.systemId(system));
        Set<String> keys = new HashSet<>();
        chunks.forEach(c -> keys.add(c[0] + "," + c[1]));
        for (JsonObject p : list) {
            if (sysName(str(p, "system")).equals(system) && (erasing || !feature || str(p, "target").equals(target))) {
                JsonArray keep = new JsonArray();
                p.getAsJsonArray("chunks").forEach(c -> {
                    JsonArray a = c.getAsJsonArray();
                    if (!keys.contains(a.get(0).getAsInt() + "," + a.get(1).getAsInt())) {
                        keep.add(a);
                    }
                });
                p.add("chunks", keep);
            }
        }
        if (!erasing) {
            JsonObject e = list.stream().filter(p -> sysName(str(p, "system")).equals(system) && str(p, "target")
                    .equals(target) && (p.has("richness") ? p.get("richness").getAsDouble() : 1) == richness
                    && siteChoice(p).equals(paintSite)).findFirst().orElse(null);
            if (e == null) {
                e = new JsonObject();
                e.addProperty("system", system);
                e.addProperty("target", target);
                e.addProperty("richness", richness);
                if (!paintSite.equals(SITE_CHOICES.getFirst())) {
                    e.addProperty("known", paintSite.equals("known"));
                }
                e.add("chunks", new JsonArray());
                list.add(e);
            }
            JsonArray cs = e.getAsJsonArray("chunks");
            for (int[] c : chunks) {
                JsonArray a = new JsonArray();
                a.add(c[0]);
                a.add(c[1]);
                cs.add(a);
            }
        }
        list.removeIf(p -> p.getAsJsonArray("chunks").isEmpty());
    }

    // ---------- output ----------

    private void outputSection() {
        if (apply != null) {
            panel.row(Panel.button("§aApply to new world", b -> applyToWorld()));
        } else {
            panel.hint("what-if: this world's terrain is already generated; export or save to use the result.");
        }
        panel.row(Panel.button("Export pack", b -> export()), Panel.button("Save cfg", b -> save()),
                Panel.button("Load cfg", b -> load()));
        if (!status.isEmpty()) {
            panel.hint(status);
        }
    }

    private java.nio.file.Path dir() {
        return net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().resolve(WfBase.PACK_DIR);
    }

    private void withNetwork(Consumer<com.wf.wflib.world.gen.WfPack> then) {
        WfSession.Snapshot s = shown;
        if (s == null || session.busy) {
            notice = "preview still building";
            return;
        }
        then.accept(s.live().export(s.roads()));
    }

    private void applyToWorld() {
        withNetwork(p -> {
            WfConfig c = shown.cfg();
            close();
            apply.apply(c, p);
        });
    }

    private void export() {
        withNetwork(p -> {
            java.nio.file.Path zip = dir().resolve(cfg.namespace + "_worldgen.zip");
            try {
                java.nio.file.Files.createDirectories(zip.getParent());
                try (var out = new java.util.zip.ZipOutputStream(java.nio.file.Files.newOutputStream(zip))) {
                    for (var e : p.files.entrySet()) {
                        out.putNextEntry(new java.util.zip.ZipEntry(e.getKey()));
                        out.write(e.getValue());
                        out.closeEntry();
                    }
                }
                status = "exported " + p.files.size() + " files -> " + zip;
            } catch (java.io.IOException e) {
                notice = "export failed: " + e.getMessage();
            }
            rebuild();
        });
    }

    private void save() {
        java.nio.file.Path f = dir().resolve("world.json");
        try {
            java.nio.file.Files.createDirectories(f.getParent());
            java.nio.file.Files.writeString(f, cfg.json() + "\n");
            status = "saved -> " + f;
        } catch (java.io.IOException e) {
            notice = "save failed: " + e.getMessage();
        }
        rebuild();
    }

    private void load() {
        List<String> files = new ArrayList<>();
        try (var s = java.nio.file.Files.list(dir())) {
            s.filter(p -> p.toString().endsWith(".json")).forEach(p -> files.add(p.getFileName().toString()));
        } catch (java.io.IOException e) {
            notice = "no configs in " + dir();
            return;
        }
        files.sort(null);
        openChild(new FieldSelectScreen(Component.literal("Load config from " + dir()), this, files, "", name -> {
            try {
                cfg = WfConfig.parse(java.nio.file.Files.readString(dir().resolve(name)));
                // The world type says whether it is a planet, not the file.
                if (session.base.planet == null) {
                    cfg.planetFace = null;
                } else if (!cfg.isPlanet()) {
                    cfg.onPlanet(session.base.planet.faceSize());
                }
                resetResources();
                status = "loaded " + name;
                rebuild();
                changed();
            } catch (java.io.IOException | RuntimeException e) {
                notice = name + ": " + e.getMessage();
            }
        }));
    }

    void rebuildPanel() {
        rebuild();
    }

    void loadResources(WfConfig.Resources r) {
        cfg.resources = r;
        cfg = cfg.copy();
        resetResources();
        rebuild();
        changed();
    }

    WfConfig cfg() {
        return cfg;
    }

    @Nullable
    WfSession.Snapshot shown() {
        return shown;
    }

    WfSession session() {
        return session;
    }

    void openScreen(Screen s) {
        openChild(s);
    }

    /** Until the first build lands. */
    private static final class Pending implements PreviewBackend {
        @Override
        public Info info() {
            return null;
        }

        @Override
        public String error() {
            return null;
        }

        @Override
        public String executor() {
            return "building";
        }

        @Override
        public boolean request(TileSpec spec, Consumer<com.wf.wflib.world.preview.PreviewTile> done) {
            return false;
        }

        @Override
        public void pump() {}

        @Override
        public java.util.concurrent.CompletableFuture<ColumnInfo> inspect(int x, int z, String field, int fieldY) {
            return java.util.concurrent.CompletableFuture.failedFuture(new IllegalStateException("building"));
        }

        @Override
        public void close() {}
    }

    // ---------- frame ----------

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        poll();
        refreshOverlays();
        refreshWindow();
        super.render(g, mouseX, mouseY, partialTick);
    }

    /** Go layer tooltip: "{density|probability} on land: mean, zero %, >1 %". */
    private static String landStats(WfLive.RuleView o) {
        return String.format(Locale.ROOT, "%s on land: mean %.2f, zero %.0f%%, >1 %.0f%%",
                o.assign() ? "probability" : "density", o.mean(), o.zero() * 100, o.above() * 100);
    }

    @Override
    protected List<String> extraInfo() {
        List<String> out = new ArrayList<>();
        if (view.equals("density") || view.equals("richness")) {
            WfLive.RuleView sel = overlays.stream().filter(o -> o.index() == edit).findFirst().orElse(null);
            if (sel != null) {
                out.add("§7" + sel.label() + " · " + landStats(sel));
            }
        }
        if (session.busy) {
            out.add("§eupdating...");
        }
        if (session.error != null) {
            out.add("§c" + session.error);
        }
        if (!notice.isEmpty()) {
            out.add("§c! " + notice);
        }
        WfSession.Snapshot s = shown;
        if (s != null) {
            double[] st = s.stats();
            WfConfig c = s.cfg();
            out.add(String.format(Locale.ROOT, "§7%d continent(s), %s blocks across" + (c.isPlanet() ? " each face" : "") + ", layout %d, level seed %d · land %.1f%% " +
                    "of view · river %.2f%%", c.continents, GoFmt.comma(c.isPlanet() ? c.planetFace : c.size), c.layoutSeed, c.worldSeed,
                    s.landPct(), s.riverPct()));
            if (st[0] > 0) {
                out.add(String.format(Locale.ROOT, "§7median y%.0f, 95th y%.0f, peak y%.0f · grade %s typical, %s " +
                        "at the 95th (per grid step)", st[1], st[2], st[3], ratio(st[4]), ratio(st[5])));
            }
            for (String p : s.problems()) {
                out.add("§6! " + p);
            }
            out.add("§8" + status);
        }
        return out;
    }

    private static String ratio(double g) {
        return g < 1e-4 ? "flat" : "1:" + GoFmt.f(1 / g, 0);
    }

    @Override
    protected void drawRoads(GuiGraphics g, PreviewBackend.Info info) {
        WfSession.Snapshot s = shown;
        if (s == null || !s.cfg().roads) {
            return;
        }
        float w = (float) Mth.clamp(6.0 / bpp(), 1.0, 3.0);
        for (RoadRouter.Link l : s.roads().links) {
            boolean track = l.kind.equals("track");
            int argb = track ? 0xE08C6B4F : l.passage ? 0xF0E07B39 : 0xF0B83030;
            float lw = track ? w * 0.6F : l.passage ? w * 1.3F : w;
            for (int i = 0; i + 1 < l.points.length; i++) {
                if (track && (i & 1) == 1) {
                    continue;
                }
                double x0 = sx(l.points[i][0]), y0 = sz(l.points[i][1]);
                double x1 = sx(l.points[i + 1][0]), y1 = sz(l.points[i + 1][1]);
                if (Math.max(x0, x1) < mapLeft() || Math.min(x0, x1) > width || Math.max(y0, y1) < TOP ||
                        Math.min(y0, y1) > height) {
                    continue;
                }
                line(g, x0, y0, x1, y1, lw, argb);
            }
        }
        g.flush();
        for (RoadRouter.Node n : s.roads().nodes) {
            int px = (int) sx(n.x()), pz = (int) sz(n.z());
            if (px > mapLeft() && pz > TOP) {
                g.fill(px - 3, pz - 3, px + 3, pz + 3, 0xC0FFFFFF);
                g.fill(px - 2, pz - 2, px + 2, pz + 2, 0xFF3B0D0D);
            }
        }
    }

    @Override
    protected void drawOverlays(GuiGraphics g, PreviewBackend.Info info, int mouseX, int mouseY) {
        WfSession.Snapshot s = shown;
        if (s == null) {
            return;
        }
        WfConfig c = s.cfg();
        double r = c.zoneRadius();
        if (view.equals("classes") && classTex != null) {
            double[] xs = s.overview().xs;
            double half = (xs[1] - xs[0]) / 2;
            double[] zs = s.overview().zs;
            blitWorld(g, classId, xs[0] - half, zs[0] - half, xs[xs.length - 1] + half, zs[zs.length - 1] + half,
                    s.overview().n);
            int lx = mapLeft() + 6, ly = TOP + 4;
            for (String[] b : WfLive.BIOMES) {
                int w = font.width(b[0]) + 14;
                if (lx + w > width - 4) {
                    lx = mapLeft() + 6;
                    ly += 11;
                }
                g.fill(lx - 2, ly - 2, lx + w, ly + 10, 0xA0000000);
                g.fill(lx, ly, lx + 8, ly + 8, 0xFF000000 | Integer.parseInt(b[1].substring(1), 16));
                g.drawString(font, b[0], lx + 11, ly, 0xFFD8D4CC, false);
                lx += w + 4;
            }
        }
        if (view.equals("terrain") && tint != null) {
            double[] xs = s.overview().xs;
            double half = (xs[1] - xs[0]) / 2;
            double[] zs = s.overview().zs;
            blitWorld(g, tintId, xs[0] - half, zs[0] - half, xs[xs.length - 1] + half, zs[zs.length - 1] + half,
                    s.overview().n);
        }
        // zone outline
        int red = 0x88D02020;
        if (c.isPlanet()) {
            drawPlanet(g, c, red);
        } else if (c.square()) {
            dashedRect(g, -r, -r, r, r, red);
        } else {
            int seg = 128;
            for (int i = 0; i < seg; i += 2) {
                double a0 = 2 * Math.PI * i / seg, a1 = 2 * Math.PI * (i + 1) / seg;
                line(g, sx(r * Math.cos(a0)), sz(r * Math.sin(a0)), sx(r * Math.cos(a1)), sz(r * Math.sin(a1)), 1.2F,
                        red);
            }
        }
        // climate bands
        if (!c.isPlanet() && (c.temperature == null || c.temperature.isEmpty())) {
            double[] e = Climate.bandEdges(c.bands);
            for (int i = 0; i < c.bands.size(); i++) {
                for (int sgn : new int[] { 1, -1 }) {
                    if (i < c.bands.size() - 1) {
                        int y = (int) sz(sgn * e[i + 1] * r);
                        for (int x = mapLeft(); x < width; x += 6) {
                            g.fill(x, y, x + 3, y + 1, 0x70000000);
                        }
                    }
                    int y = (int) sz(sgn * (e[i] + e[i + 1]) / 2 * r);
                    if (y > TOP + 4 && y < height - 4) {
                        String name = c.bands.get(i).name;
                        g.fill(mapLeft() + 4, y - 5, mapLeft() + 8 + font.width(name), y + 5, 0xB0FFFFFF);
                        g.drawString(font, name, mapLeft() + 6, y - 4, 0xFF111111, false);
                    }
                }
            }
        }
        g.flush();
        // extension point markers
        for (AllocationExtension<?> ext : AllocationExtensions.all()) {
            List<JsonObject> entries = c.resources.extensions.get(ext.key());
            if (ext.markerArgb() == 0 || entries == null) {
                continue;
            }
            for (JsonObject n : entries) {
                if (n.has("x") && n.has("z")) {
                    int px = (int) sx(n.get("x").getAsDouble()), pz = (int) sz(n.get("z").getAsDouble());
                    g.fill(px - 3, pz - 3, px + 3, pz + 3, ext.markerArgb());
                }
            }
        }
        // selected layer's zone contours
        WfLive.RuleView sel = overlays.stream().filter(o -> o.index() == edit).findFirst().orElse(null);
        if (sel != null) {
            contours(g, s.overview(), sel, 0xFF000000 | LAYER_COLOURS[Math.floorMod(edit, LAYER_COLOURS.length)]);
        }
        for (int i = 0; i < cfg.spawns().size(); i++) {
            WfConfig.SpawnArea a = cfg.spawns.get(i);
            circle(g, a.x, a.z, a.radius, 1, SPAWN_COLOUR);
            String label = "spawn " + i;
            int px = (int) sx(a.x), pz = (int) sz(a.z), w = font.width(label);
            g.fill(px - 2, pz - 2, px + 2, pz + 2, SPAWN_COLOUR);
            g.fill(px + 4, pz - 5, px + 8 + w, pz + 5, 0xB0000000);
            g.drawString(font, label, px + 6, pz - 4, SPAWN_COLOUR, false);
        }
        // chunk window outline
        double x0 = (winCx - winN / 2.0) * 16, z0 = (winCz - winN / 2.0) * 16, span = winN * 16;
        rect(g, x0, z0, x0 + span, z0 + span, 0xFFFFFFFF, 2);
        rect(g, x0, z0, x0 + span, z0 + span, 0xFF000000, 1);
        // place drag
        if (drag != null) {
            circle(g, drag[0], drag[1], dragTo, 2, spawnPlacing ? SPAWN_COLOUR : anomPlacing ? 0xFFFF40FF
                    : 0xFF000000 | LAYER_COLOURS[Math.floorMod(edit, LAYER_COLOURS.length)]);
        }
    }

    /** Everything between the faces blacked out, face outlines, climate band edges as circles of latitude. */
    private void drawPlanet(GuiGraphics g, WfConfig c, int outline) {
        PlanetShape planet = c.planet();
        int[] b = planet.bounds();
        int n = planet.faceSize(), gap = (b[2] - b[0] - 3 * n) / 2, black = 0xFF101014;
        double far = 40.0 * n;
        area(g, -far, -far, far, b[1], black);
        area(g, -far, b[3], far, far, black);
        area(g, -far, b[1], b[0], b[3], black);
        area(g, b[2], b[1], far, b[3], black);
        area(g, b[0], b[1] + n, b[2], b[1] + n + gap, black);
        for (int i = 0; i < 2; i++) {
            double x = b[0] + n + i * (n + gap);
            area(g, x, b[1], x + gap, b[3], black);
        }
        for (int f = 0; f < 6; f++) {
            int[] o = planet.faceOrigin(f);
            dashedRect(g, o[0], o[1], o[0] + n, o[1] + n, outline);
        }
        if (c.temperature != null && !c.temperature.isEmpty()) {
            return;
        }
        double[] e = Climate.bandEdges(c.bands);
        for (int i = 0; i < c.bands.size() - 1; i++) {
            for (int sign = -1; sign <= 1; sign += 2) {
                double lat = sign * e[i + 1] * Math.PI / 2;
                double[] was = null;
                for (int k = 0; k <= 720; k++) {
                    double lon = k * Math.PI / 360;
                    double[] at = planet.column(new double[] { Math.sin(lat), Math.cos(lat) * Math.cos(lon),
                            Math.cos(lat) * Math.sin(lon) });
                    // Longer than any step on one face: over an edge.
                    if (was != null && Math.hypot(at[0] - was[0], at[1] - was[1]) < n / 20.0) {
                        line(g, sx(was[0]), sz(was[1]), sx(at[0]), sz(at[1]), 1, 0x70000000);
                    }
                    was = at;
                }
            }
        }
        g.flush();
    }

    /** Fill in level coordinates, clipped to the map. */
    private void area(GuiGraphics g, double x0, double z0, double x1, double z1, int argb) {
        int a = (int) Math.max(mapLeft(), sx(x0)), b = (int) Math.max(TOP, sz(z0));
        int c = (int) Math.min(width, sx(x1)), d = (int) Math.min(height, sz(z1));
        if (a < c && b < d) {
            g.fill(a, b, c, d, argb);
        }
    }

    // ---------- globe ----------

    private void showGlobe() {
        WfSession.Land s = land;
        if (globe == null || s == null || !s.cfg().isPlanet()) {
            return;
        }
        WfLive live = s.live();
        AllocationIndex index = live.allocation;
        PlanetGlobe.Amount marks = null;
        if (index != null) {
            int rule = index.ruleCount() - rules().size() + edit;
            if ((view.equals("density") || view.equals("richness")) && edit >= 0 && rule >= 0 && rule < index.ruleCount()) {
                int part = view.equals("density") ? 0 : 1;
                marks = new LayerGlow(s.cfg().planet(), (x, z) -> index.rule(rule, x, z)[part]);
            } else if (view.equals("zone") && selZone != null && index.zoneNames().contains(selZone)) {
                String zone = selZone;
                marks = (x, z) -> index.zone(zone, x, z);
            }
        }
        globe.layer(switch (view) {
            case "biomes", "classes" -> PlanetGlobe.Layer.BIOMES;
            case "terrain" -> PlanetGlobe.Layer.HEIGHTS;
            default -> PlanetGlobe.Layer.REAL;
        });
        globe.show(new PlanetGlobe.Land(live.terrain.key(), s.cfg().planet(), live.terrain.registries(),
                live.terrain.settings(), live.source.biomes(), live.terrain.randomState(), s.cfg().worldSeed),
                s.gen() + "|" + view + "|" + edit + "|" + selZone, marks);
    }

    @Override
    protected boolean round() {
        return round && globe != null;
    }

    @Override
    protected double @Nullable [] pointed(double mouseX, double mouseY) {
        if (!round()) {
            return super.pointed(mouseX, mouseY);
        }
        double[] d = globe.direction(mouseX, mouseY);
        return d == null || shown == null ? null : shown.cfg().planet().column(d);
    }

    @Override
    protected void drawRound(GuiGraphics g, PreviewBackend.Info info, int mouseX, int mouseY) {
        WfSession.Snapshot s = shown;
        globe.frame();
        globe.painter(mapLeft(), TOP, width, height).paint(g);
        if (s == null || !s.cfg().isPlanet()) {
            return;
        }
        PlanetShape planet = s.cfg().planet();
        if (roadsShown() && s.cfg().roads) {
            drawRoundRoads(g, s, planet);
        }
        WfConfig c = s.cfg();
        if (c.temperature == null || c.temperature.isEmpty()) {
            double[] e = Climate.bandEdges(c.bands);
            for (int i = 0; i < c.bands.size() - 1; i++) {
                for (int sign = -1; sign <= 1; sign += 2) {
                    ring(g, new double[] { sign, 0, 0 }, (1 - e[i + 1]) * Math.PI / 2, 1, 0x60000000);
                }
            }
        }
        for (int i = 0; i < cfg.spawns().size(); i++) {
            WfConfig.SpawnArea a = cfg.spawns.get(i);
            double[] at = planet.direction((double) a.x, (double) a.z);
            ring(g, at, a.radius / planet.radius(), 2, SPAWN_COLOUR);
            float[] p = globe.place(at);
            if (p != null) {
                g.drawString(font, "spawn " + i, (int) p[0] + 6, (int) p[1] - 4, SPAWN_COLOUR, true);
            }
        }
        if (drag != null) {
            ring(g, planet.direction(drag[0], drag[1]), dragTo / planet.radius(), 2, spawnPlacing ? SPAWN_COLOUR
                    : anomPlacing ? 0xFFFF40FF : 0xFF000000 | LAYER_COLOURS[Math.floorMod(edit, LAYER_COLOURS.length)]);
        }
        g.flush();
    }

    private void drawRoundRoads(GuiGraphics g, WfSession.Snapshot s, PlanetShape planet) {
        if (roadsOf != s.roads()) {
            roadsOf = s.roads();
            roadPaths = roadsOf.links.stream().map(l -> Arrays.stream(l.points)
                    // The far end of a piece over a cube edge has the coordinates of the face it left.
                    .map(p -> Objects.requireNonNullElse(planet.real(p[0], p[1]), p))
                    .map(p -> planet.direction(p[0], p[1])).toArray(double[][]::new)).toList();
        }
        float w = (float) Mth.clamp(6.0 / globe.blocksPerPixel(), 1.0, 3.0);
        for (int i = 0; i < roadPaths.size(); i++) {
            RoadRouter.Link l = roadsOf.links.get(i);
            boolean track = l.kind.equals("track");
            // From afar tracks are a haze over the land.
            if (track && globe.blocksPerPixel() > 60) {
                continue;
            }
            int argb = track ? 0xE08C6B4F : l.passage ? 0xF0E07B39 : 0xF0B83030;
            float[] was = null;
            for (double[] d : roadPaths.get(i)) {
                float[] p = globe.place(d);
                if (p != null && was != null && (Math.abs(p[0] - was[0]) + Math.abs(p[1] - was[1]) < 1.5)) {
                    continue;
                }
                if (p != null && was != null && inView(p) && inView(was)) {
                    line(g, was[0], was[1], p[0], p[1], track ? w * 0.6F : w, argb);
                }
                was = p;
            }
        }
    }

    private boolean inView(float[] p) {
        return p[0] >= mapLeft() && p[0] <= width && p[1] >= TOP && p[1] <= height;
    }

    /** Circle on the ground, {@code angle} radians round a direction. */
    private void ring(GuiGraphics g, double[] at, double angle, float w, int argb) {
        double[] other = Math.abs(at[0]) < 0.8 ? new double[] { 1, 0, 0 } : new double[] { 0, 1, 0 };
        double[] u = { at[1] * other[2] - at[2] * other[1], at[2] * other[0] - at[0] * other[2],
                at[0] * other[1] - at[1] * other[0] };
        double n = Math.sqrt(u[0] * u[0] + u[1] * u[1] + u[2] * u[2]);
        u = new double[] { u[0] / n, u[1] / n, u[2] / n };
        double[] v = { at[1] * u[2] - at[2] * u[1], at[2] * u[0] - at[0] * u[2], at[0] * u[1] - at[1] * u[0] };
        float[] was = null;
        for (int k = 0; k <= 180; k++) {
            double t = k * Math.PI / 90, cos = Math.cos(angle), a = Math.sin(angle) * Math.cos(t);
            double b = Math.sin(angle) * Math.sin(t);
            float[] p = globe.place(new double[] { at[0] * cos + u[0] * a + v[0] * b, at[1] * cos + u[1] * a + v[1] * b,
                    at[2] * cos + u[2] * a + v[2] * b });
            if (p != null && was != null && inView(p) && inView(was)) {
                line(g, was[0], was[1], p[0], p[1], w, argb);
            }
            was = p;
        }
    }

    private double blocksPerPixel() {
        return round() ? globe.blocksPerPixel() : bpp();
    }

    @Override
    protected boolean turnKey(int keyCode) {
        double step = 24;
        switch (keyCode) {
            case GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_A -> globe.drag(step, 0);
            case GLFW.GLFW_KEY_RIGHT, GLFW.GLFW_KEY_D -> globe.drag(-step, 0);
            case GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_W -> globe.drag(0, step);
            case GLFW.GLFW_KEY_DOWN, GLFW.GLFW_KEY_S -> globe.drag(0, -step);
            default -> {
                return false;
            }
        }
        return true;
    }

    private boolean pressGlobe(double mouseX, double mouseY, int button) {
        double[] at = pointed(mouseX, mouseY);
        if (at == null || !mapPressed(at[0], at[1], button)) {
            turning = button;
        }
        setFocused(null);
        return true;
    }

    private void circle(GuiGraphics g, double x, double z, double r, int step, int argb) {
        int seg = 96;
        for (int i = 0; i < seg; i += step) {
            double a0 = 2 * Math.PI * i / seg, a1 = 2 * Math.PI * (i + 1) / seg;
            line(g, sx(x + r * Math.cos(a0)), sz(z + r * Math.sin(a0)), sx(x + r * Math.cos(a1)),
                    sz(z + r * Math.sin(a1)), 2, argb);
        }
        g.flush();
    }

    private void dashedRect(GuiGraphics g, double x0, double z0, double x1, double z1, int argb) {
        double step = 12 * bpp();
        for (double t = x0; t < x1; t += 2 * step) {
            line(g, sx(t), sz(z0), sx(Math.min(t + step, x1)), sz(z0), 1.2F, argb);
            line(g, sx(t), sz(z1), sx(Math.min(t + step, x1)), sz(z1), 1.2F, argb);
        }
        for (double t = z0; t < z1; t += 2 * step) {
            line(g, sx(x0), sz(t), sx(x0), sz(Math.min(t + step, z1)), 1.2F, argb);
            line(g, sx(x1), sz(t), sx(x1), sz(Math.min(t + step, z1)), 1.2F, argb);
        }
        g.flush();
    }

    private void rect(GuiGraphics g, double x0, double z0, double x1, double z1, int argb, int w) {
        int a = (int) sx(x0), b = (int) sz(z0), c = (int) sx(x1), d = (int) sz(z1);
        g.fill(a, b, c, b + w, argb);
        g.fill(a, d - w, c, d, argb);
        g.fill(a, b, a + w, d, argb);
        g.fill(c - w, b, c, d, argb);
    }

    private void blitWorld(GuiGraphics g, ResourceLocation id, double x0, double z0, double x1, double z1, int n) {
        var pose = g.pose();
        pose.pushPose();
        pose.translate(sx(x0), sz(z0), 0);
        pose.scale((float) ((sx(x1) - sx(x0)) / n), (float) ((sz(z1) - sz(z0)) / n), 1);
        g.blit(id, 0, 0, n, n, 0, 0, n, n, n, n);
        pose.popPose();
    }

    /** Edge cells of each layer zone (> 0.5). */
    private void contours(GuiGraphics g, WfLive.Eval e, WfLive.RuleView o, int argb) {
        int n = e.n;
        double step = e.xs[1] - e.xs[0];
        for (float[] f : o.layers().values()) {
            for (int r = 0; r < n; r++) {
                for (int c = 0; c < n; c++) {
                    boolean v = f[r * n + c] > 0.5;
                    if (v && ((c + 1 < n && !(f[r * n + c + 1] > 0.5)) || (r + 1 < n && !(f[(r + 1) * n + c] > 0.5)) ||
                            (c > 0 && !(f[r * n + c - 1] > 0.5)) || (r > 0 && !(f[(r - 1) * n + c] > 0.5)))) {
                        int px = (int) sx(e.xs[c] - step / 2), pz = (int) sz(e.zs[r] - step / 2);
                        int sz = Math.max(1, (int) (step / bpp()));
                        if (px + sz >= mapLeft()) {
                            g.fill(Math.max(px, mapLeft()), pz, px + sz, pz + sz, argb);
                        }
                    }
                }
            }
        }
    }

    // ---------- async overlays ----------

    private void refreshOverlays() {
        WfSession.Snapshot s = shown;
        if (s == null) {
            return;
        }
        long key = s.gen() * 31 + (layerOn.hashCode() * 17L) + edit;
        if (key == overlayKey) {
            return;
        }
        overlayKey = key;
        List<Integer> idxs = new ArrayList<>();
        for (int i = 0; i < layerOn.size(); i++) {
            if (layerOn.get(i) || i == edit) {
                idxs.add(i);
            }
        }
        long want = key;
        PreviewEngine.async(() -> s.live().rules(s.overview(), idxs)).thenAcceptAsync(views -> {
            if (overlayKey != want) {
                return;
            }
            overlays = views;
            paintTint(s.overview(), views);
        }, minecraft).exceptionally(x -> {
            WorldSystem.LOGGER.warn("wfworld layer views failed", x);
            minecraft.execute(() -> notice = "layer views: " + (x.getCause() != null ? x.getCause() : x));
            return null;
        });
    }

    /** Go tint: each visible layer normalised to its own min..max, alpha-stacked in rule order. */
    private void paintTint(WfLive.Eval e, List<WfLive.RuleView> views) {
        int n = e.n;
        if (tint == null || tint.getPixels().getWidth() != n) {
            if (tint != null) {
                minecraft.getTextureManager().release(tintId);
            }
            tint = new DynamicTexture(new NativeImage(NativeImage.Format.RGBA, n, n, false));
            tintId = Ids.of(WFLib.MODID, "wfworld/tint_" + System.identityHashCode(
                    this));
            minecraft.getTextureManager().register(tintId, tint);
        }
        float[] r = new float[n * n], gr = new float[n * n], b = new float[n * n], a = new float[n * n];
        for (WfLive.RuleView o : views) {
            if (o.index() >= layerOn.size() || !layerOn.get(o.index())) {
                continue;
            }
            float lo = Float.POSITIVE_INFINITY;
            for (float v : o.m()) {
                lo = Math.min(lo, v);
            }
            double span = o.max() - lo;
            if (span < 1e-9) {
                continue;
            }
            int col = LAYER_COLOURS[Math.floorMod(o.index(), LAYER_COLOURS.length)];
            for (int i = 0; i < n * n; i++) {
                float al = (float) (190.0 / 255 * (o.m()[i] - lo) / span);
                r[i] = r[i] * (1 - al) + ((col >> 16) & 255) * al;
                gr[i] = gr[i] * (1 - al) + ((col >> 8) & 255) * al;
                b[i] = b[i] * (1 - al) + (col & 255) * al;
                a[i] = a[i] + al * (1 - a[i]);
            }
        }
        NativeImage img = tint.getPixels();
        for (int row = 0; row < n; row++) {
            for (int c = 0; c < n; c++) {
                int i = row * n + c;
                float al = a[i];
                int rr = al > 0 ? (int) Math.min(255, r[i] / al) : 0, gg = al > 0 ? (int) Math.min(255, gr[i] / al) : 0,
                        bb = al > 0 ? (int) Math.min(255, b[i] / al) : 0;
                img.setPixelRGBA(c, row, FastColor.ABGR32.color((int) (al * 255), bb, gg, rr));
            }
        }
        tint.upload();
    }

    private void refreshWindow() {
        WfSession.Snapshot s = shown;
        if (s == null || !chunksOpen) {
            return;
        }
        if (winSystem.isEmpty()) {
            List<String> inUse = systemsInUse();
            winSystem = inUse.isEmpty() ? ResourcesGen.systems().keySet().iterator().next() : inUse.getFirst();
        }
        String key = s.gen() + "|" + winCx + "|" + winCz + "|" + winN + "|" + winSystem;
        if (key.equals(winKey)) {
            return;
        }
        winKey = key;
        int n = winN, cx0 = winCx - n / 2, cz0 = winCz - n / 2;
        String system = winSystem;
        PreviewEngine.async(() -> {
            WfLive.Eval surf = s.live().window(cx0 * 16 + 8, cz0 * 16 + 8, 16, n);
            return new Object[] { surf, s.live().assign(system, cx0, cz0, n) };
        }).thenAcceptAsync(res -> {
            if (!winKey.equals(key)) {
                return;
            }
            winSurface = (WfLive.Eval) res[0];
            winAssign = (WfLive.Assign) res[1];
            paintWindow();
        }, minecraft);
    }

    private static int targetColour(String t) {
        int h = 0;
        for (char ch : t.toCharArray()) {
            h = h * 31 + ch;
        }
        float hue = Math.floorMod(h, 360) / 360.0F;
        return java.awt.Color.HSBtoRGB(hue, 0.7F, 0.85F) & 0xFFFFFF;
    }

    private void paintWindow() {
        WfLive.Assign d = winAssign;
        WfLive.Eval surf = winSurface;
        if (d == null || surf == null) {
            return;
        }
        int n = d.n();
        if (winTex == null || winTex.getPixels().getWidth() != n) {
            if (winTex != null) {
                minecraft.getTextureManager().release(winTexId);
            }
            winTex = new DynamicTexture(new NativeImage(NativeImage.Format.RGBA, n, n, false));
            winTexId = Ids.of(WFLib.MODID, "wfworld/window_" +
                    System.identityHashCode(this));
            minecraft.getTextureManager().register(winTexId, winTex);
        }
        int sea = shown.cfg().seaLevel;
        byte[] classes = surf.classify();
        NativeImage img = winTex.getPixels();
        int[] tcol = d.targets().stream().mapToInt(WfEditorScreen::targetColour).toArray();
        for (int r = 0; r < n; r++) {
            for (int c = 0; c < n; c++) {
                int i = r * n + c;
                boolean land = classes[i] > 1;
                double h = surf.height[i];
                int rgb = land ? landColour((h - sea) / 200.0) : seaColour((sea - h) / 160.0);
                int code = d.code()[i];
                if (code == -2) {
                    rgb = scale(rgb, 0.25F);
                } else if (code >= 0) {
                    float br = Math.min(1.25F, 0.65F + 0.25F * d.rich()[i]);
                    rgb = scale(mixRgb(rgb, tcol[code], 0.7F), br);
                }
                img.setPixelRGBA(c, r, FastColor.ABGR32.color(255, rgb & 255, (rgb >> 8) & 255, (rgb >> 16) & 255));
            }
        }
        winTex.upload();
    }

    private static int landColour(double t) {
        int[][] stops = { { 0, 0x4DC36D }, { 20, 0xB2E67E }, { 45, 0xF2E99E }, { 65, 0xB0916B }, { 85, 0x947869 },
                { 100, 0xFFFFFF } };
        return grad(stops, (int) Math.round(Mth.clamp(t, 0, 1) * 100));
    }

    private static int seaColour(double t) {
        int[][] stops = { { 0, 0x2A6F97 }, { 40, 0x16466E }, { 100, 0x091E34 } };
        return grad(stops, (int) Math.round(Mth.clamp(t, 0, 1) * 100));
    }

    private static int grad(int[][] stops, int v) {
        for (int i = 1; i < stops.length; i++) {
            if (v <= stops[i][0]) {
                float t = (float) (v - stops[i - 1][0]) / (stops[i][0] - stops[i - 1][0]);
                return mixRgb(stops[i - 1][1], stops[i][1], t);
            }
        }
        return stops[stops.length - 1][1];
    }

    private static int mixRgb(int a, int b, float t) {
        int r = Math.round(Mth.lerp(t, (a >> 16) & 255, (b >> 16) & 255));
        int g = Math.round(Mth.lerp(t, (a >> 8) & 255, (b >> 8) & 255));
        int bl = Math.round(Mth.lerp(t, a & 255, b & 255));
        return (r << 16) | (g << 8) | bl;
    }

    private static int scale(int rgb, float f) {
        int r = Mth.clamp(Math.round(((rgb >> 16) & 255) * f), 0, 255);
        int g = Mth.clamp(Math.round(((rgb >> 8) & 255) * f), 0, 255);
        int b = Mth.clamp(Math.round((rgb & 255) * f), 0, 255);
        return (r << 16) | (g << 8) | b;
    }

    // ---------- floating panels: charts, layout, chunks ----------

    private int[] chunkBox() {
        int size = Math.min(260, Math.min(width - PANEL_W - 20, height - TOP - 120));
        return new int[] { width - size - 6, TOP + 6, size };
    }

    @Override
    protected void drawPanels(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        panel.render(g, mouseX, mouseY, partialTick);
        WfSession.Snapshot s = shown;
        if (s == null) {
            return;
        }
        int right = width - 6;
        int y = TOP + 6;
        if (chunksOpen) {
            y = drawChunks(g, s, mouseX, mouseY) + 6;
        }
        if (chartsOpen) {
            y = drawCharts(g, s, right, y) + 6;
        }
        if (layoutOpen) {
            drawLayout(g, s, right, y);
        }
    }

    private int drawChunks(GuiGraphics g, WfSession.Snapshot s, int mouseX, int mouseY) {
        int[] box = chunkBox();
        int x0 = box[0], y0 = box[1], size = box[2];
        g.fill(x0 - 3, y0 - 3, x0 + size + 3, y0 + size + 14 + inspect.size() * 9 + 3, 0xD0141618);
        WfLive.Assign d = winAssign;
        if (d != null && winTex != null) {
            int n = d.n();
            var pose = g.pose();
            pose.pushPose();
            pose.translate(x0, y0, 0);
            pose.scale((float) size / n, (float) size / n, 1);
            g.blit(winTexId, 0, 0, n, n, 0, 0, n, n, n, n);
            pose.popPose();
            float px = (float) size / n;
            if (d.cell() > 1) {
                for (int i = 0; i <= n; i++) {
                    if (Math.floorMod(d.cx0() + i, d.cell()) == 0) {
                        g.fill(x0 + (int) (i * px), y0, x0 + (int) (i * px) + 1, y0 + size, 0x60000000);
                    }
                    if (Math.floorMod(d.cz0() + i, d.cell()) == 0) {
                        g.fill(x0, y0 + (int) (i * px), x0 + size, y0 + (int) (i * px) + 1, 0x60000000);
                    }
                }
            }
            for (int r = 0; r < n; r++) {
                for (int c = 0; c < n; c++) {
                    if (d.painted()[r * n + c]) {
                        int ax = x0 + (int) (c * px), az = y0 + (int) (r * px);
                        if (r == 0 || !d.painted()[(r - 1) * n + c]) {
                            g.fill(ax, az, ax + Math.max(1, (int) px), az + 1, 0xFFFFFFFF);
                        }
                        if (r == n - 1 || !d.painted()[(r + 1) * n + c]) {
                            g.fill(ax, az + (int) px - 1, ax + Math.max(1, (int) px), az + (int) px, 0xFFFFFFFF);
                        }
                        if (c == 0 || !d.painted()[r * n + c - 1]) {
                            g.fill(ax, az, ax + 1, az + Math.max(1, (int) px), 0xFFFFFFFF);
                        }
                        if (c == n - 1 || !d.painted()[r * n + c + 1]) {
                            g.fill(ax + (int) px - 1, az, ax + (int) px, az + Math.max(1, (int) px), 0xFFFFFFFF);
                        }
                    }
                }
            }
            if (stroke != null) {
                for (int[] k : stroke.values()) {
                    int ax = x0 + (int) ((k[0] - d.cx0()) * px), az = y0 + (int) ((k[1] - d.cz0()) * px);
                    g.fill(ax, az, ax + Math.max(1, (int) px), az + Math.max(1, (int) px), erasing ? 0x80000000 :
                            0x80FFFFFF);
                }
            }
            int[] hc = chunkAt(mouseX, mouseY);
            if (hc != null) {
                if (hoverChunk == null || hoverChunk[0] != hc[0] || hoverChunk[1] != hc[1]) {
                    hoverChunk = hc;
                    int[] at = hc;
                    PreviewEngine.async(() -> s.live().chunkInfo(at[0], at[1])).thenAcceptAsync(l -> {
                        if (hoverChunk == at) {
                            inspect = l;
                        }
                    }, minecraft);
                }
                int ax = x0 + (int) ((hc[0] - d.cx0()) * px), az = y0 + (int) ((hc[1] - d.cz0()) * px);
                int e = Math.max(1, (int) px);
                g.fill(ax - 1, az - 1, ax + e + 1, az, 0xFFFFFF00);
                g.fill(ax - 1, az + e, ax + e + 1, az + e + 1, 0xFFFFFF00);
                g.fill(ax - 1, az, ax, az + e, 0xFFFFFF00);
                g.fill(ax + e, az, ax + e + 1, az + e, 0xFFFFFF00);
            }
            Map<Integer, Integer> counts = new HashMap<>();
            for (int c : d.code()) {
                counts.merge(c, 1, Integer::sum);
            }
            StringBuilder legend = new StringBuilder();
            for (int i = 0; i < d.targets().size(); i++) {
                legend.append(d.targets().get(i)).append(' ').append(counts.getOrDefault(i, 0)).append(" · ");
            }
            legend.append("empty ").append(counts.getOrDefault(-2, 0)).append(" · stock ").append(counts.getOrDefault(-1,
                    0));
            g.drawString(font, font.plainSubstrByWidth(n + "×" + n + " chunks · " + winSystem + " · " + legend, size),
                    x0, y0 + size + 3, 0xFFB0B0B0, false);
        } else {
            g.drawString(font, "chunk window: computing...", x0, y0 + 4, 0xFFB0B0B0, false);
        }
        int ty = y0 + size + 14;
        for (String l : inspect) {
            g.drawString(font, font.plainSubstrByWidth(l, size), x0, ty, 0xFFE8E6E1, false);
            ty += 9;
        }
        return ty;
    }

    @Nullable
    private int[] chunkAt(double mx, double my) {
        WfLive.Assign d = winAssign;
        if (!chunksOpen || d == null) {
            return null;
        }
        int[] box = chunkBox();
        if (mx < box[0] || my < box[1] || mx >= box[0] + box[2] || my >= box[1] + box[2]) {
            return null;
        }
        int c = (int) ((mx - box[0]) / box[2] * d.n()), r = (int) ((my - box[1]) / box[2] * d.n());
        return new int[] { d.cx0() + c, d.cz0() + r };
    }

    private int drawCharts(GuiGraphics g, WfSession.Snapshot s, int right, int y) {
        int w = 300, h = 90;
        int x0 = right - w;
        g.fill(x0 - 3, y - 3, right + 3, y + 2 * h + 30, 0xD0141618);
        g.drawString(font, "Elevation along z = 0", x0, y, 0xFFE8E6E1, false);
        WfLive.Eval e = s.overview();
        int n = e.n, row = n / 2, sea = s.cfg().seaLevel;
        double top = sea + 60;
        for (int c = 0; c < n; c++) {
            if (e.land[row * n + c]) {
                top = Math.max(top, e.height[row * n + c] + 15);
            }
        }
        double bot = sea - 25;
        int py = y + 10;
        for (int c = 0; c < n; c++) {
            int i = row * n + c;
            if (!e.land[i]) {
                continue;
            }
            int px = x0 + c * w / n;
            int yh = py + h - (int) ((e.height[i] - bot) / (top - bot) * h);
            int ys = py + h - (int) ((sea - bot) / (top - bot) * h);
            g.fill(px, Math.min(yh, ys), px + Math.max(1, w / n), Math.max(yh, ys), 0x888A7A5C);
            g.fill(px, yh, px + Math.max(1, w / n), yh + 1, 0xFF3A2C1A);
        }
        int ys = py + h - (int) ((sea - bot) / (top - bot) * h);
        for (int x = x0; x < right; x += 6) {
            g.fill(x, ys, x + 3, ys + 1, 0xFF2F7FBF);
        }
        g.drawString(font, "y " + (int) top, x0 + 2, py + 1, 0xFFB0B0B0, false);
        g.drawString(font, "sea y" + sea, x0 + 2, ys - 9, 0xFF6FAFDF, false);
        int cy = py + h + 8;
        g.drawString(font, "Climate by latitude (red T, blue V)", x0, cy, 0xFFE8E6E1, false);
        double[][] cl = s.live().climateProfile();
        int ch = h;
        int cyy = cy + 10;
        java.util.function.DoubleUnaryOperator Y = v -> cyy + (1 - (v + 1.05) / 2.1) * ch;
        for (double edge : WfLive.TEMP_EDGES) {
            int yy = (int) Y.applyAsDouble(edge);
            for (int x = x0; x < right; x += 4) {
                g.fill(x, yy, x + 2, yy + 1, 0x80999999);
            }
        }
        double[] edges = Climate.bandEdges(s.cfg().bands);
        for (int i = 1; i < edges.length - 1; i++) {
            int xx = x0 + (int) (edges[i] * w);
            for (int yy = cyy; yy < cyy + ch; yy += 4) {
                g.fill(xx, yy, xx + 1, yy + 2, 0x80999999);
            }
        }
        for (int k = 0; k < 2; k++) {
            int col = k == 0 ? 0xFFC0392B : 0xFF2874A6;
            for (int i = 1; i < cl[k].length; i++) {
                line(g, x0 + (i - 1) * w / 400.0, Y.applyAsDouble(cl[k][i - 1]), x0 + i * w / 400.0,
                        Y.applyAsDouble(cl[k][i]), 1.3F, col);
            }
        }
        g.flush();
        return cyy + ch;
    }

    private void drawLayout(GuiGraphics g, WfSession.Snapshot s, int right, int y) {
        List<String> lines = new ArrayList<>(s.live().continents());
        if (s.cfg().roads) {
            lines.add("");
            lines.addAll(s.roads().summary());
        }
        int w = 0;
        for (String l : lines) {
            w = Math.max(w, font.width(l));
        }
        w = Math.min(w, width - PANEL_W - 20);
        int x0 = right - w;
        g.fill(x0 - 3, y - 3, right + 3, y + lines.size() * 9 + 3, 0xD0141618);
        for (String l : lines) {
            g.drawString(font, font.plainSubstrByWidth(l, w), x0, y, 0xFFE8E6E1, false);
            y += 9;
        }
    }

    // ---------- input ----------

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        panel.layout();
        if (panel.contains(mouseX, mouseY)) {
            boolean hit = super.mouseClicked(mouseX, mouseY, button);
            if (!hit) {
                setFocused(null);
            }
            return true;
        }
        int[] c = chunkAt(mouseX, mouseY);
        if (c != null) {
            if (painting && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
                stroke = new LinkedHashMap<>();
                brushAt(c);
            }
            return true;
        }
        if (round() && onMap(mouseX, mouseY)) {
            return pressGlobe(mouseX, mouseY, button);
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void brushAt(int[] c) {
        int h = (brush - 1) / 2;
        for (int dz = -h; dz <= h; dz++) {
            for (int dx = -h; dx <= h; dx++) {
                stroke.put((c[0] + dx) + "," + (c[1] + dz), new int[] { c[0] + dx, c[1] + dz });
            }
        }
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (getFocused() instanceof AbstractWidget w && panel.widgets().contains(w)) {
            return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
        }
        if (stroke != null) {
            int[] c = chunkAt(mouseX, mouseY);
            if (c != null) {
                brushAt(c);
            }
            return true;
        }
        if (round()) {
            double[] at = pointed(mouseX, mouseY);
            if (drag != null) {
                return at == null || mapDragged(at[0], at[1], button);
            }
            if (turning == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
                globe.drag(dragX, dragY);
            } else if (turning >= 0) {
                globe.dragLight(dragX, dragY);
            }
            return turning >= 0;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        turning = -1;
        if (stroke != null) {
            paintChunks(new ArrayList<>(stroke.values()));
            stroke = null;
            rebuild();
            changed();
            return true;
        }
        if (round()) {
            return mapReleased(0, 0, button);
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (panel.contains(mouseX, mouseY)) {
            panel.scroll -= scrollY * 24;
            panel.layout();
            return true;
        }
        if (round() && onMap(mouseX, mouseY)) {
            globe.zoom(scrollY);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private double newRadius() {
        return spawnPlacing ? spawnR : anomPlacing ? anomR : placeR;
    }

    @Override
    protected boolean mapPressed(double x, double z, int button) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return false;
        }
        if (!placing && !anomPlacing && !spawnPlacing) {
            if (hasShiftDown()) {
                winCx = Mth.floor(x / 16);
                winCz = Mth.floor(z / 16);
                chunksOpen = true;
                return true;
            }
            return false;
        }
        if (placing && edit < 0) {
            notice = "Place needs a resource layer: add one under Resource layers";
            return true;
        }
        drag = new double[] { x, z };
        dragTo = newRadius();
        return true;
    }

    @Override
    protected boolean mapDragged(double x, double z, int button) {
        if (drag == null) {
            return false;
        }
        double d = cfg.isPlanet() ? cfg.planet().distance(x, z, drag[0], drag[1]) : Math.hypot(x - drag[0], z - drag[1]);
        dragTo = d / blocksPerPixel() < 4 ? Math.max(1, newRadius()) : Math.round(d);
        return true;
    }

    @Override
    protected boolean mapReleased(double x, double z, int button) {
        if (drag == null) {
            return false;
        }
        double radius = dragTo;
        double px = Math.round(drag[0]), pz = Math.round(drag[1]);
        drag = null;
        if (spawnPlacing) {
            WfConfig.SpawnArea a = new WfConfig.SpawnArea();
            a.x = (int) px;
            a.z = (int) pz;
            a.radius = (int) Math.round(radius);
            cfg.spawns().add(a);
            rebuild();
            changed();
            return true;
        }
        if (anomPlacing) {
            if (cfg.anomalies == null) {
                WfConfig.Anomalies a = new WfConfig.Anomalies();
                a.tiers = new ArrayList<>(List.of(1.0, 0.5, 0.0, 0.0));
                cfg.anomalies = a;
            }
            WfConfig.AnomalyField f = new WfConfig.AnomalyField();
            f.x = px;
            f.z = pz;
            f.radius = radius;
            f.peak = 4;
            f.density = 4;
            cfg.anomalies.fields().add(f);
            rematerialize();
            return true;
        }
        int k = 0;
        while (zones().containsKey("place_" + k)) {
            k++;
        }
        String name = "place_" + k;
        JsonObject zone = new JsonObject();
        zone.addProperty("type", "circle");
        zone.addProperty("x", px);
        zone.addProperty("z", pz);
        zone.addProperty("radius", radius);
        zone.addProperty("falloff", Math.round(radius * Math.max(0, placeF) / 100));
        zones().put(name, zone);
        JsonObject rule = rules().get(edit);
        if (!(rule.get("layers") instanceof JsonArray)) {
            rule.add("layers", new JsonArray());
        }
        JsonObject layer = new JsonObject();
        layer.addProperty("zone", name);
        layer.addProperty("weight", Math.max(0, placeW));
        rule.getAsJsonArray("layers").add(layer);
        placed.add(new Object[] { rule, name });
        rebuild();
        changed();
        return true;
    }

    private void close() {
        session.close();
        if (globe != null) {
            globe.close();
            globe = null;
        }
        if (tint != null) {
            minecraft.getTextureManager().release(tintId);
            tint = null;
        }
        if (classTex != null) {
            minecraft.getTextureManager().release(classId);
            classTex = null;
        }
        if (winTex != null) {
            minecraft.getTextureManager().release(winTexId);
            winTex = null;
        }
    }

    @Override
    public void onClose() {
        close();
        minecraft.setScreen(parent);
    }
}
