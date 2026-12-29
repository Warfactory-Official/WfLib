package com.wf.wflib.world.client;

import com.wf.wflib.core.api.WFLib;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.wf.wflib.world.preview.PreviewEngine;
import com.wf.wflib.world.preview.PreviewRoads;
import com.wf.wflib.world.preview.PreviewTile;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import com.wf.wflib.platform.ids.Ids;

/** Slippy map over a {@link PreviewBackend}: biomes / terrain / density field, roads, inspector, profile. */
public class WorldPreviewScreen extends Screen {

    public enum Layer { BIOMES, TERRAIN, FIELD }

    /** Create World extras: seed edit + apply. */
    public record SeedHooks(String seed, Consumer<String> apply) {}

    private static final int MAX_TILES = 768;
    private static final int TEXTURE_BUILDS_PER_FRAME = 24;
    protected static final int TOP = 26;
    private static final float[] SHADES = { 0.0F, 1.0F, 2.0F, 4.0F };
    private static final int[] QUALITY = { 1, 2, 4 };

    private final Screen parent;
    protected PreviewBackend backend;
    private final RegistryAccess registries;
    private final BiomeColors colors;
    @Nullable
    private final SeedHooks seedHooks;
    @Nullable
    private final double[] player;
    private final boolean teleport;

    private double cx;
    private double cz;
    /** Blocks per GUI pixel. */
    private double bpp = 16.0;
    private Layer layer = Layer.BIOMES;
    private int shade = 1;
    private float customShade = -1;
    private int quality;
    private boolean roads = true;
    private boolean grid = true;
    private String field = "router/continents";
    private int fieldY = PreviewEngine.SURFACE;
    private int style;
    private float fieldMin = -1.0F;
    private float fieldMax = 1.0F;

    private final LinkedHashMap<PreviewBackend.TileSpec, Entry> tiles = new LinkedHashMap<>(256, 0.75F, true);
    /** Previous backend's tiles: drawn until replaced, released on the next swap. */
    private final Map<PreviewBackend.TileSpec, Entry> stale = new HashMap<>();
    private final Set<PreviewBackend.TileSpec> pending = new HashSet<>();
    private long tileMicros;
    private int tileCount;
    private String tileBackend = "";

    private int hoverX = Integer.MIN_VALUE;
    private int hoverZ;
    private long hoverSince;
    private int inspectSeq;
    @Nullable
    private PreviewBackend.ColumnInfo inspected;
    private boolean dragging;
    private boolean childOpen;
    @Nullable
    private double[] profile;

    private Button layerButton;
    private Button shadeButton;
    private Button fieldButton;
    private Button roadsButton;
    private Button gridButton;
    private Button qualityButton;
    private EditBox yBox;
    private EditBox seedBox;

    private static final class Entry {
        final PreviewTile tile;
        DynamicTexture texture;
        ResourceLocation id;
        int style = -1;
        final float min;
        final float max;

        Entry(PreviewTile tile) {
            this.tile = tile;
            float lo = Float.POSITIVE_INFINITY;
            float hi = Float.NEGATIVE_INFINITY;
            if (tile.field != null && tile.fieldLabels == null) {
                for (float v : tile.field) {
                    if (Float.isFinite(v)) {
                        lo = Math.min(lo, v);
                        hi = Math.max(hi, v);
                    }
                }
            }
            min = lo;
            max = hi;
        }
    }

    public WorldPreviewScreen(Screen parent, PreviewBackend backend, RegistryAccess registries,
            @Nullable SeedHooks seedHooks, @Nullable double[] player, boolean teleport) {
        super(Component.translatable("screen.wflib.worldgen_preview"));
        this.parent = parent;
        this.backend = backend;
        this.registries = registries;
        this.colors = new BiomeColors(registries);
        this.seedHooks = seedHooks;
        this.player = player;
        this.teleport = teleport;
        if (player != null) {
            cx = player[0];
            cz = player[1];
            bpp = 4.0;
        }
    }

    @Override
    protected void init() {
        childOpen = false;
        int x = 4;
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(x, 4, 44, 18).build());
        x += 48;
        layerButton = addRenderableWidget(Button.builder(Component.empty(), b -> {
            layer = Layer.values()[(layer.ordinal() + 1) % Layer.values().length];
            restyle();
        }).bounds(x, 4, 80, 18).build());
        x += 84;
        shadeButton = addRenderableWidget(Button.builder(Component.empty(), b -> {
            shade = (shade + 1) % SHADES.length;
            customShade = -1;
            restyle();
        }).bounds(x, 4, 58, 18).build());
        x += 62;
        fieldButton = addRenderableWidget(Button.builder(Component.empty(), b -> {
            var info = backend.info();
            if (info != null) {
                childOpen = true;
                minecraft.setScreen(new FieldSelectScreen(this, info.fieldIds(), field, id -> {
                    field = id;
                    layer = Layer.FIELD;
                    restyle();
                }));
            }
        }).bounds(x, 4, 150, 18).build());
        x += 154;
        yBox = addRenderableWidget(new EditBox(font, x, 4, 44, 18, Component.literal("y")));
        yBox.setHint(Component.literal("surf y"));
        yBox.setValue(fieldY == PreviewEngine.SURFACE ? "" : Integer.toString(fieldY));
        yBox.setResponder(s -> {
            try {
                fieldY = s.isBlank() ? PreviewEngine.SURFACE : Integer.parseInt(s.trim());
            } catch (NumberFormatException e) {
                fieldY = PreviewEngine.SURFACE;
            }
            restyle();
        });
        x += 48;
        roadsButton = addRenderableWidget(Button.builder(Component.empty(), b -> roads = !roads)
                .bounds(x, 4, 54, 18).build());
        x += 58;
        gridButton = addRenderableWidget(Button.builder(Component.empty(), b -> grid = !grid)
                .bounds(x, 4, 48, 18).build());
        x += 52;
        qualityButton = addRenderableWidget(Button.builder(Component.empty(), b -> quality = (quality + 1)
                % QUALITY.length).bounds(x, 4, 56, 18).build());
        x += 60;
        if (seedHooks != null) {
            seedBox = addRenderableWidget(new EditBox(font, x, 4, 110, 18, Component.literal("seed")));
            seedBox.setMaxLength(64);
            seedBox.setValue(seedHooks.seed());
            x += 114;
            addRenderableWidget(Button.builder(Component.literal("Use seed"), b -> seedHooks.apply()
                    .accept(seedBox.getValue())).bounds(x, 4, 60, 18).build());
        }
        labels();
    }

    private void labels() {
        layerButton.setMessage(Component.literal("Layer: " + switch (layer) {
            case BIOMES -> "biomes";
            case TERRAIN -> "terrain";
            case FIELD -> "field";
        }));
        shadeButton.setMessage(Component.literal(shade == 0 ? "Shade off" : "Shade " + (int) SHADES[shade] + "x"));
        String f = field.startsWith("router/") ? field.substring(7) : field;
        fieldButton.setMessage(Component.literal("Field: " + (f.length() > 20 ? "..." + f.substring(f.length() - 18)
                : f)));
        roadsButton.setMessage(Component.literal(roads ? "Roads" : "§7Roads"));
        gridButton.setMessage(Component.literal(grid ? "Grid" : "§7Grid"));
        qualityButton.setMessage(Component.literal("Res 1/" + QUALITY[quality]));
    }

    private void restyle() {
        style++;
        labels();
    }

    protected void show(Layer l, String fieldId) {
        layer = l;
        if (fieldId != null) {
            field = fieldId;
            fieldY = PreviewEngine.SURFACE;
        }
        restyle();
    }

    /** Child screen returning here: keeps backend and tiles. */
    protected void openChild(Screen child) {
        childOpen = true;
        minecraft.setScreen(child);
    }

    protected Layer layer() {
        return layer;
    }

    protected String field() {
        return field;
    }

    /** Hillshade strength 0..4 (continuous). */
    protected void shade(float s) {
        customShade = s;
        restyle();
    }

    protected void recolor() {
        style++;
    }

    private String activeField() {
        return layer == Layer.FIELD ? field : PreviewEngine.NO_FIELD;
    }

    private int activeFieldY() {
        return layer == Layer.FIELD ? fieldY : PreviewEngine.SURFACE;
    }

    // ---- view math ----

    private int level(PreviewBackend.Info info) {
        double guiScale = minecraft.getWindow().getGuiScale();
        double want = bpp / guiScale * QUALITY[quality] / info.cellWidth();
        return Mth.clamp(want <= 1.0 ? 0 : Mth.ceil(Math.log(want) / Math.log(2.0) - 1e-9), 0, 14);
    }

    /** Map viewport left edge; a panel left of it takes the input there. */
    protected int mapLeft() {
        return 0;
    }

    private double midX() {
        return (mapLeft() + width) / 2.0;
    }

    protected double sx(double wx) {
        return midX() + (wx - cx) / bpp;
    }

    protected double sz(double wz) {
        return height / 2.0 + (wz - cz) / bpp;
    }

    protected double wx(double sx) {
        return cx + (sx - midX()) * bpp;
    }

    protected double wz(double sy) {
        return cz + (sy - height / 2.0) * bpp;
    }

    protected double bpp() {
        return bpp;
    }

    protected boolean onMap(double mouseX, double mouseY) {
        return mouseY >= TOP && mouseX >= mapLeft();
    }

    /** New backend: old tiles stay visible until the new ones cover them. */
    protected void swapBackend(PreviewBackend next) {
        stale.values().forEach(this::release);
        stale.clear();
        stale.putAll(tiles);
        tiles.clear();
        pending.clear();
        backend.close();
        backend = next;
        tileCount = 0;
        tileMicros = 0;
    }

    // ---- frame ----

    /** Map is the background; {@code Screen.render} calls this after the map is drawn. */
    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {}

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        backend.pump();
        g.fill(0, 0, width, height, 0xFF101214);
        PreviewBackend.Info info = backend.info();
        // They style the flat map's tiles.
        for (AbstractWidget w : List.of(layerButton, shadeButton, fieldButton, yBox, gridButton, qualityButton)) {
            w.visible = !round();
        }
        if (info != null) {
            if (round()) {
                drawRound(g, info, mouseX, mouseY);
            } else {
                drawMap(g, info);
                if (roads) {
                    drawRoads(g, info);
                }
                if (grid) {
                    drawGrid(g);
                }
                drawMarkers(g);
                drawOverlays(g, info, mouseX, mouseY);
                drawProfile(g, info);
            }
            hover(info, mouseX, mouseY);
        }
        g.fill(0, 0, width, TOP, 0xC0000000);
        super.render(g, mouseX, mouseY, partialTick);
        drawInfo(g, info, mouseX, mouseY);
        drawPanels(g, mouseX, mouseY, partialTick);
    }

    /** A planet as a ball in place of the flat map. */
    protected boolean round() {
        return false;
    }

    protected void drawRound(GuiGraphics g, PreviewBackend.Info info, int mouseX, int mouseY) {}

    /** A key that moves the flat map, for the ball. */
    protected boolean turnKey(int keyCode) {
        return false;
    }

    /** World {x, z} under the mouse, null where there is no ground. */
    protected double @Nullable [] pointed(double mouseX, double mouseY) {
        return new double[] { wx(mouseX), wz(mouseY) };
    }

    protected boolean roadsShown() {
        return roads;
    }

    /** Map-space overlays above tiles/roads/grid. */
    protected void drawOverlays(GuiGraphics g, PreviewBackend.Info info, int mouseX, int mouseY) {}

    /** Screen-space panels above everything. */
    protected void drawPanels(GuiGraphics g, int mouseX, int mouseY, float partialTick) {}

    /** Extra info lines under the hover readout. */
    protected List<String> extraInfo() {
        return List.of();
    }

    private void drawMap(GuiGraphics g, PreviewBackend.Info info) {
        int level = level(info);
        int spacing = info.cellWidth() << level;
        double world = (double) PreviewTile.SIZE * spacing;
        int tx0 = Mth.floor(wx(mapLeft()) / world);
        int tx1 = Mth.floor(wx(width) / world);
        int tz0 = Mth.floor(wz(TOP) / world);
        int tz1 = Mth.floor(wz(height) / world);
        String f = activeField();
        int fy = activeFieldY();
        List<PreviewBackend.TileSpec> missing = new ArrayList<>();
        float lo = Float.POSITIVE_INFINITY;
        float hi = Float.NEGATIVE_INFINITY;
        int builds = 0;
        for (int tz = tz0; tz <= tz1; tz++) {
            for (int tx = tx0; tx <= tx1; tx++) {
                var spec = new PreviewBackend.TileSpec(level, tx, tz, f, fy);
                Entry e = tiles.get(spec);
                if (e == null) {
                    if (!pending.contains(spec)) {
                        missing.add(spec);
                    }
                    drawFallback(g, info, spec, world);
                    continue;
                }
                lo = Math.min(lo, e.min);
                hi = Math.max(hi, e.max);
                if (e.style != style && builds < TEXTURE_BUILDS_PER_FRAME) {
                    build(e, info);
                    builds++;
                }
                if (e.texture != null) {
                    blitTile(g, e, tx * world, tz * world, world, 0, 0, PreviewTile.SIZE);
                }
            }
        }
        if (layer == Layer.FIELD && lo <= hi) {
            float span = Math.max(hi - lo, 1e-6F);
            if (Math.abs(lo - fieldMin) > 0.05F * span || Math.abs(hi - fieldMax) > 0.05F * span) {
                fieldMin = lo;
                fieldMax = hi;
                style++;
            }
        }
        double mx = cx;
        double mz = cz;
        missing.sort(Comparator.comparingDouble(s -> {
            double dx = (s.tx() + 0.5) * world - mx;
            double dz = (s.tz() + 0.5) * world - mz;
            return dx * dx + dz * dz;
        }));
        for (var spec : missing) {
            if (!backend.request(spec, tile -> arrive(spec, tile))) {
                break;
            }
            pending.add(spec);
        }
    }

    private void arrive(PreviewBackend.TileSpec spec, @Nullable PreviewTile tile) {
        pending.remove(spec);
        if (tile == null) {
            return;
        }
        tiles.put(spec, new Entry(tile));
        tileMicros += tile.micros;
        tileCount++;
        tileBackend = tile.backend;
        while (tiles.size() > MAX_TILES) {
            Iterator<Map.Entry<PreviewBackend.TileSpec, Entry>> it = tiles.entrySet().iterator();
            release(it.next().getValue());
            it.remove();
        }
    }

    private void drawFallback(GuiGraphics g, PreviewBackend.Info info, PreviewBackend.TileSpec spec, double world) {
        Entry old = stale.get(spec);
        if (old != null && old.texture != null) {
            blitTile(g, old, spec.tx() * world, spec.tz() * world, world, 0, 0, PreviewTile.SIZE);
            return;
        }
        for (int up = 1; up <= 7; up++) {
            int lvl = spec.level() + up;
            int ptx = spec.tx() >> up;
            int ptz = spec.tz() >> up;
            var parent = new PreviewBackend.TileSpec(lvl, ptx, ptz, spec.field(), spec.fieldY());
            Entry e = tiles.get(parent);
            if (e == null) {
                e = stale.get(parent);
            }
            if (e == null && !spec.field().isEmpty()) {
                e = tiles.get(new PreviewBackend.TileSpec(lvl, ptx, ptz, PreviewEngine.NO_FIELD,
                        PreviewEngine.SURFACE));
            }
            if (e == null || e.texture == null) {
                continue;
            }
            int sub = PreviewTile.SIZE >> up;
            int u = (spec.tx() - (ptx << up)) * sub;
            int v = (spec.tz() - (ptz << up)) * sub;
            blitTile(g, e, spec.tx() * world, spec.tz() * world, world, u, v, sub);
            return;
        }
    }

    private void blitTile(GuiGraphics g, Entry e, double wx, double wz, double world, int u, int v, int size) {
        double x0 = sx(wx);
        double z0 = sz(wz);
        double x1 = sx(wx + world);
        double z1 = sz(wz + world);
        if (x1 < mapLeft() || z1 < TOP || x0 > width || z0 > height) {
            return;
        }
        var pose = g.pose();
        pose.pushPose();
        pose.translate(x0, z0, 0);
        pose.scale((float) ((x1 - x0) / size), (float) ((z1 - z0) / size), 1.0F);
        g.blit(e.id, 0, 0, size, size, u, v, size, size, PreviewTile.SIZE, PreviewTile.SIZE);
        pose.popPose();
    }

    private void release(Entry e) {
        if (e.texture != null) {
            minecraft.getTextureManager().release(e.id);
            e.texture = null;
        }
    }

    // ---- tile colouring ----

    private void build(Entry e, PreviewBackend.Info info) {
        PreviewTile t = e.tile;
        if (e.texture == null) {
            e.texture = new DynamicTexture(new NativeImage(NativeImage.Format.RGBA, PreviewTile.SIZE,
                    PreviewTile.SIZE, false));
            e.id = Ids.of(WFLib.MODID, "preview/" + System.identityHashCode(e)
                    + "_" + t.level + "_" + t.tx + "_" + t.tz);
            minecraft.getTextureManager().register(e.id, e.texture);
        }
        NativeImage img = e.texture.getPixels();
        int sea = info.seaLevel();
        float strength = customShade >= 0 ? customShade : SHADES[shade];
        int[] biomeRgb = new int[t.palette.size()];
        for (int i = 0; i < biomeRgb.length; i++) {
            biomeRgb[i] = colors.color(t.palette.get(i));
        }
        float span = Math.max(fieldMax - fieldMin, 1e-6F);
        boolean diverging = fieldMin < 0 && fieldMax > 0;
        float mag = Math.max(Math.abs(fieldMin), Math.abs(fieldMax));
        int s = PreviewTile.SPAN;
        for (int j = 0; j < PreviewTile.SIZE; j++) {
            for (int i = 0; i < PreviewTile.SIZE; i++) {
                int h = t.height[(j + 1) * s + i + 1];
                boolean wet = h < sea - 1;
                int rgb = switch (layer) {
                    case BIOMES -> wet ? mix(biomeRgb[t.biome[j * PreviewTile.SIZE + i]], water(sea - 1 - h), 0.35F)
                            : biomeRgb[t.biome[j * PreviewTile.SIZE + i]];
                    case TERRAIN -> wet ? water(sea - 1 - h) : land(h - (sea - 1));
                    case FIELD -> {
                        if (t.field == null) {
                            yield 0x404040;
                        }
                        float v = t.field[j * PreviewTile.SIZE + i];
                        if (t.fieldLabels != null) {
                            int k = (int) v;
                            yield k < 0 ? scale(land(Math.max(h - (sea - 1), 0)), 0.35F)
                                    : categorical(t.fieldLabels.get(k));
                        }
                        int c = diverging ? diverging(v / mag) : sequential((v - fieldMin) / span);
                        if (i + 1 < PreviewTile.SIZE && j + 1 < PreviewTile.SIZE
                                && (crosses(v, t.field[j * PreviewTile.SIZE + i + 1])
                                        || crosses(v, t.field[(j + 1) * PreviewTile.SIZE + i]))) {
                            c = 0x101010;
                        }
                        yield c;
                    }
                };
                if (strength > 0) {
                    float sh = hillshade(t, i, j, sea, strength);
                    if (layer == Layer.FIELD) {
                        sh = 0.6F + 0.4F * sh;
                    }
                    rgb = scale(rgb, sh);
                }
                img.setPixelRGBA(i, j, FastColor.ABGR32.color(255, rgb & 0xFF, (rgb >> 8) & 0xFF, (rgb >> 16) & 0xFF));
            }
        }
        e.texture.upload();
        e.style = style;
    }

    private static boolean crosses(float a, float b) {
        return (a > 0) != (b > 0);
    }

    private static float hillshade(PreviewTile t, int i, int j, int sea, float strength) {
        int s = PreviewTile.SPAN;
        int c = (j + 1) * s + i + 1;
        float l = Math.max(t.height[c - 1], sea - 1);
        float r = Math.max(t.height[c + 1], sea - 1);
        float u = Math.max(t.height[c - s], sea - 1);
        float d = Math.max(t.height[c + s], sea - 1);
        float dx = (r - l) / (2.0F * t.spacing) * strength;
        float dz = (d - u) / (2.0F * t.spacing) * strength;
        // light from the north-west, 35 degrees up; flat => 1
        float lx = -0.5735F;
        float ly = 0.5878F;
        float lz = -0.5735F;
        float len = Mth.sqrt(dx * dx + 1.0F + dz * dz);
        float dot = (-dx * lx + ly - dz * lz) / len;
        return Mth.clamp(dot / ly, 0.35F, 1.45F);
    }

    private static int land(int e) {
        int[][] stops = { { 0, 0x5E9A4E }, { 24, 0x8DB360 }, { 64, 0xB9B56A }, { 120, 0xA08C64 }, { 200, 0x8A7E74 },
                { 300, 0xD8D8D8 }, { 450, 0xFFFFFF } };
        return gradient(stops, e);
    }

    private static int water(int depth) {
        int[][] stops = { { 0, 0x4A8FD8 }, { 12, 0x2E6CB8 }, { 40, 0x1A4A90 }, { 120, 0x0A2050 } };
        return gradient(stops, depth);
    }

    private static int gradient(int[][] stops, int v) {
        if (v <= stops[0][0]) {
            return stops[0][1];
        }
        for (int i = 1; i < stops.length; i++) {
            if (v <= stops[i][0]) {
                float t = (float) (v - stops[i - 1][0]) / (stops[i][0] - stops[i - 1][0]);
                return mix(stops[i - 1][1], stops[i][1], t);
            }
        }
        return stops[stops.length - 1][1];
    }

    private static int diverging(float t) {
        t = Mth.clamp(t, -1.0F, 1.0F);
        return t < 0 ? mix(0xF2F2F2, 0x2152A8, -t) : mix(0xF2F2F2, 0xB2182B, t);
    }

    private static int categorical(String label) {
        int h = label.hashCode() * 0x9E3779B1;
        float hue = ((h >>> 8) & 0xFFFF) / 65536.0F;
        return java.awt.Color.HSBtoRGB(hue, 0.75F, 0.95F) & 0xFFFFFF;
    }

    private static int sequential(float t) {
        int[][] stops = { { 0, 0x440154 }, { 25, 0x3B528B }, { 50, 0x21908D }, { 75, 0x5DC963 }, { 100, 0xFDE725 } };
        return gradient(stops, Math.round(Mth.clamp(t, 0, 1) * 100));
    }

    private static int mix(int a, int b, float t) {
        int r = Math.round(Mth.lerp(t, (a >> 16) & 0xFF, (b >> 16) & 0xFF));
        int g = Math.round(Mth.lerp(t, (a >> 8) & 0xFF, (b >> 8) & 0xFF));
        int bl = Math.round(Mth.lerp(t, a & 0xFF, b & 0xFF));
        return (r << 16) | (g << 8) | bl;
    }

    private static int scale(int rgb, float f) {
        int r = Mth.clamp(Math.round(((rgb >> 16) & 0xFF) * f), 0, 255);
        int g = Mth.clamp(Math.round(((rgb >> 8) & 0xFF) * f), 0, 255);
        int b = Mth.clamp(Math.round((rgb & 0xFF) * f), 0, 255);
        return (r << 16) | (g << 8) | b;
    }

    // ---- overlays ----

    protected void line(GuiGraphics g, double x0, double y0, double x1, double y1, float w, int argb) {
        double dx = x1 - x0;
        double dy = y1 - y0;
        double len = Math.sqrt(dx * dx + dy * dy);
        if (len < 1e-6) {
            return;
        }
        float nx = (float) (-dy / len * w * 0.5);
        float ny = (float) (dx / len * w * 0.5);
        Matrix4f m = g.pose().last().pose();
        VertexConsumer vc = g.bufferSource().getBuffer(RenderType.gui());
        // GuiGraphics.fill winding; reversed => back-face culled
        vc.addVertex(m, (float) x0 - nx, (float) y0 - ny, 0).setColor(argb);
        vc.addVertex(m, (float) x0 + nx, (float) y0 + ny, 0).setColor(argb);
        vc.addVertex(m, (float) x1 + nx, (float) y1 + ny, 0).setColor(argb);
        vc.addVertex(m, (float) x1 - nx, (float) y1 - ny, 0).setColor(argb);
    }

    protected void drawRoads(GuiGraphics g, PreviewBackend.Info info) {
        float w = (float) Mth.clamp(6.0 / bpp, 1.0, 3.0);
        for (PreviewRoads.Line l : info.roads()) {
            int argb = l.track() ? 0xE0C8A878 : 0xF0FFD060;
            for (int i = 0; i + 1 < l.x().length; i++) {
                double x0 = sx(l.x()[i]);
                double y0 = sz(l.z()[i]);
                double x1 = sx(l.x()[i + 1]);
                double y1 = sz(l.z()[i + 1]);
                if (Math.max(x0, x1) < 0 || Math.min(x0, x1) > width || Math.max(y0, y1) < TOP
                        || Math.min(y0, y1) > height) {
                    continue;
                }
                line(g, x0, y0, x1, y1, l.track() ? w * 0.7F : w, argb);
            }
        }
        g.flush();
    }

    private void drawGrid(GuiGraphics g) {
        double target = 64 * bpp;
        int step = 16;
        while (step < target && step < (1 << 20)) {
            step *= 2;
        }
        int argb = step == 16 ? 0x30FFFFFF : 0x40FFFFFF;
        long x0 = Math.floorDiv((long) wx(0), step) * step;
        for (long x = x0; sx(x) <= width; x += step) {
            g.fill((int) sx(x), TOP, (int) sx(x) + 1, height, x == 0 ? 0x80FF4040 : argb);
        }
        long z0 = Math.floorDiv((long) wz(TOP), step) * step;
        for (long z = z0; sz(z) <= height; z += step) {
            g.fill(0, (int) sz(z), width, (int) sz(z) + 1, z == 0 ? 0x80FF4040 : argb);
        }
    }

    private void drawMarkers(GuiGraphics g) {
        if (player != null) {
            int px = (int) sx(player[0]);
            int pz = (int) sz(player[1]);
            g.fill(px - 3, pz - 3, px + 3, pz + 3, 0xFF000000);
            g.fill(px - 2, pz - 2, px + 2, pz + 2, 0xFFFF3030);
        }
    }

    private void drawProfile(GuiGraphics g, PreviewBackend.Info info) {
        if (profile == null) {
            return;
        }
        line(g, sx(profile[0]), sz(profile[1]), sx(profile[2]), sz(profile[3]), 1.5F, 0xFFFFFFFF);
        g.flush();
        int n = 240;
        int pw = n;
        int ph = 80;
        int x0 = width - pw - 6;
        int y0 = height - ph - 6;
        g.fill(x0 - 2, y0 - 12, x0 + pw + 2, y0 + ph + 2, 0xC0000000);
        int[] h = new int[n];
        int lo = Integer.MAX_VALUE;
        int hi = Integer.MIN_VALUE;
        for (int i = 0; i < n; i++) {
            double t = i / (double) (n - 1);
            h[i] = heightAt(info, profile[0] + t * (profile[2] - profile[0]), profile[1] + t * (profile[3]
                    - profile[1]));
            if (h[i] != Integer.MIN_VALUE) {
                lo = Math.min(lo, h[i]);
                hi = Math.max(hi, h[i]);
            }
        }
        double length = Math.hypot(profile[2] - profile[0], profile[3] - profile[1]);
        g.drawString(font, String.format("profile %.0f blocks, y %d..%d", length, lo, hi), x0, y0 - 10,
                0xFFFFFFFF, false);
        if (lo > hi) {
            return;
        }
        lo = Math.min(lo, info.seaLevel() - 8);
        hi = Math.max(hi, info.seaLevel() + 8);
        int seaY = y0 + ph - (int) ((double) (info.seaLevel() - 1 - lo) / (hi - lo) * ph);
        g.fill(x0, seaY, x0 + pw, seaY + 1, 0xFF4A8FD8);
        for (int i = 0; i < n; i++) {
            if (h[i] == Integer.MIN_VALUE) {
                continue;
            }
            int top = y0 + ph - (int) ((double) (h[i] - lo) / (hi - lo) * ph);
            g.fill(x0 + i, top, x0 + i + 1, y0 + ph, h[i] < info.seaLevel() - 1 ? 0xFF2E6CB8 : 0xFF8DB360);
        }
    }

    /** Best loaded height at a world point, MIN_VALUE if none. */
    private int heightAt(PreviewBackend.Info info, double x, double z) {
        int base = level(info);
        for (int lvl = base; lvl <= base + 7; lvl++) {
            int spacing = info.cellWidth() << lvl;
            int world = PreviewTile.SIZE * spacing;
            int tx = Math.floorDiv((int) Math.floor(x), world);
            int tz = Math.floorDiv((int) Math.floor(z), world);
            Entry e = tiles.get(new PreviewBackend.TileSpec(lvl, tx, tz, activeField(), activeFieldY()));
            if (e == null) {
                e = tiles.get(new PreviewBackend.TileSpec(lvl, tx, tz, PreviewEngine.NO_FIELD, PreviewEngine.SURFACE));
            }
            if (e == null) {
                continue;
            }
            int i = Mth.clamp((int) Math.round((x - (double) tx * world) / spacing), 0, PreviewTile.SIZE - 1);
            int j = Mth.clamp((int) Math.round((z - (double) tz * world) / spacing), 0, PreviewTile.SIZE - 1);
            return e.tile.heightAt(i, j);
        }
        return Integer.MIN_VALUE;
    }

    @Nullable
    private String biomeAt(PreviewBackend.Info info, double x, double z) {
        int base = level(info);
        for (int lvl = base; lvl <= base + 7; lvl++) {
            int spacing = info.cellWidth() << lvl;
            int world = PreviewTile.SIZE * spacing;
            int tx = Math.floorDiv((int) Math.floor(x), world);
            int tz = Math.floorDiv((int) Math.floor(z), world);
            Entry e = tiles.get(new PreviewBackend.TileSpec(lvl, tx, tz, activeField(), activeFieldY()));
            if (e == null) {
                continue;
            }
            int i = Mth.clamp((int) Math.round((x - (double) tx * world) / spacing), 0, PreviewTile.SIZE - 1);
            int j = Mth.clamp((int) Math.round((z - (double) tz * world) / spacing), 0, PreviewTile.SIZE - 1);
            return e.tile.palette.get(e.tile.biome[j * PreviewTile.SIZE + i]).toString();
        }
        return null;
    }

    private void hover(PreviewBackend.Info info, int mouseX, int mouseY) {
        double[] at = onMap(mouseX, mouseY) ? pointed(mouseX, mouseY) : null;
        if (at == null) {
            return;
        }
        int cell = info.cellWidth();
        int x = Math.floorDiv((int) Math.floor(at[0]), cell) * cell;
        int z = Math.floorDiv((int) Math.floor(at[1]), cell) * cell;
        if (x != hoverX || z != hoverZ) {
            hoverX = x;
            hoverZ = z;
            hoverSince = System.currentTimeMillis();
            inspected = null;
            inspectSeq++;
            return;
        }
        if (inspected == null && hoverSince > 0 && System.currentTimeMillis() - hoverSince > 120) {
            hoverSince = 0;
            int seq = inspectSeq;
            String f = layer == Layer.FIELD ? field : PreviewEngine.NO_FIELD;
            backend.inspect(x, z, f, fieldY).thenAcceptAsync(c -> {
                if (seq == inspectSeq) {
                    inspected = c;
                }
            }, minecraft);
        }
    }

    private void drawInfo(GuiGraphics g, @Nullable PreviewBackend.Info info, int mouseX, int mouseY) {
        List<String> lines = new ArrayList<>();
        String error = backend.error();
        if (info == null) {
            lines.add(error != null ? "§c" + error : "compiling worldgen...");
        } else {
            if (hoverX != Integer.MIN_VALUE && onMap(mouseX, mouseY)) {
                int h = heightAt(info, hoverX, hoverZ);
                String b = biomeAt(info, hoverX, hoverZ);
                lines.add(round() ? String.format("x %d  z %d", hoverX, hoverZ) : String.format("x %d  z %d  %s  %s",
                        hoverX, hoverZ, h == Integer.MIN_VALUE ? "y ?" : (h < info.minY() ? "void" : "y " + h),
                        b != null ? b : ""));
                if (inspected != null) {
                    double[] c = inspected.climate();
                    lines.add(String.format("exact y %d %s  T %.3f V %.3f C %.3f E %.3f D %.3f W %.3f",
                            inspected.height(), inspected.biome(), c[0], c[1], c[2], c[3], c[4], c[5]));
                    if (layer == Layer.FIELD && !Double.isNaN(inspected.field()) && !field.startsWith("alloc/pick/")) {
                        lines.add(String.format("%s @ %s = %.5f", field, fieldY == PreviewEngine.SURFACE ? "surface"
                                : "y " + fieldY, inspected.field()));
                    }
                    inspected.notes().forEach(n -> lines.add("§b" + n));
                }
            }
            int level = level(info);
            lines.add(String.format("§7%s  L%d %d b/sample  %.1f b/px  tiles %d (+%d)  %s %.1f ms/tile  %s",
                    info.label(), level, info.cellWidth() << level, bpp / minecraft.getWindow().getGuiScale(),
                    tiles.size(), pending.size(), tileBackend, tileCount == 0 ? 0.0 : tileMicros / 1e3 / tileCount,
                    backend.executor()));
            lines.add("§8" + info.program());
            if (layer == Layer.FIELD && !round()) {
                lines.add(String.format("§7field range %.4f .. %.4f (black = 0 contour)", fieldMin, fieldMax));
            }
            if (error != null) {
                lines.add("§c" + error);
            }
            lines.addAll(extraInfo());
            lines.add("§8" + (round() ? "drag turns, wheel zooms, right-drag moves the light" : "drag pan, wheel zoom, right-drag profile") + (teleport ? ", middle-click teleport" : ""));
        }
        int y = height - 4 - lines.size() * 10;
        int w = 0;
        for (String s : lines) {
            w = Math.max(w, font.width(s));
        }
        int left = mapLeft();
        g.fill(left + 2, y - 2, left + 6 + w, height - 2, 0xB0000000);
        for (String s : lines) {
            g.drawString(font, s, left + 4, y, 0xFFFFFFFF, false);
            y += 10;
        }
    }

    // ---- input ----

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (!onMap(mouseX, mouseY)) {
            return false;
        }
        setFocused(null);
        if (mapPressed(wx(mouseX), wz(mouseY), button)) {
            return true;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            dragging = true;
            return true;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            profile = new double[] { wx(mouseX), wz(mouseY), wx(mouseX), wz(mouseY) };
            return true;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE && teleport && minecraft.player != null) {
            PreviewBackend.Info info = backend.info();
            int x = (int) Math.floor(wx(mouseX));
            int z = (int) Math.floor(wz(mouseY));
            int h = info == null ? Integer.MIN_VALUE : heightAt(info, x, z);
            int y = h == Integer.MIN_VALUE ? 320 : Math.max(h, info.seaLevel() - 1) + 2;
            minecraft.player.connection.sendCommand("tp @s " + x + " " + y + " " + z);
            onClose();
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (mapDragged(wx(mouseX), wz(mouseY), button)) {
            return true;
        }
        if (dragging && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            cx -= dragX * bpp;
            cz -= dragY * bpp;
            return true;
        }
        if (profile != null && button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            profile[2] = wx(mouseX);
            profile[3] = wz(mouseY);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (mapReleased(wx(mouseX), wz(mouseY), button)) {
            dragging = false;
            return true;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            dragging = false;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && profile != null
                && Math.hypot(profile[2] - profile[0], profile[3] - profile[1]) < 4 * bpp) {
            profile = null;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!onMap(mouseX, mouseY)) {
            return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        }
        double ax = wx(mouseX);
        double az = wz(mouseY);
        bpp = Mth.clamp(bpp * Math.pow(1.25, -scrollY), 1.0 / 16.0, 4096.0);
        cx = ax - (mouseX - midX()) * bpp;
        cz = az - (mouseY - height / 2.0) * bpp;
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (getFocused() instanceof EditBox && keyCode != GLFW.GLFW_KEY_ESCAPE) {
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
        if (round() && turnKey(keyCode)) {
            return true;
        }
        double step = 64 * bpp;
        switch (keyCode) {
            case GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_A -> cx -= step;
            case GLFW.GLFW_KEY_RIGHT, GLFW.GLFW_KEY_D -> cx += step;
            case GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_W -> cz -= step;
            case GLFW.GLFW_KEY_DOWN, GLFW.GLFW_KEY_S -> cz += step;
            case GLFW.GLFW_KEY_R -> {
                cx = player != null ? player[0] : 0;
                cz = player != null ? player[1] : 0;
            }
            default -> {
                return super.keyPressed(keyCode, scanCode, modifiers);
            }
        }
        return true;
    }

    /** Map press in world coords; true => consumed (no pan). */
    protected boolean mapPressed(double x, double z, int button) {
        return false;
    }

    protected boolean mapDragged(double x, double z, int button) {
        return false;
    }

    protected boolean mapReleased(double x, double z, int button) {
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public void removed() {
        if (childOpen) {
            return;
        }
        tiles.values().forEach(this::release);
        tiles.clear();
        stale.values().forEach(this::release);
        stale.clear();
        pending.clear();
        backend.close();
    }

    /** View state carried across a Create World seed change. */
    public double[] view() {
        return new double[] { cx, cz, bpp };
    }

    public void view(double[] v) {
        cx = v[0];
        cz = v[1];
        bpp = v[2];
    }
}
