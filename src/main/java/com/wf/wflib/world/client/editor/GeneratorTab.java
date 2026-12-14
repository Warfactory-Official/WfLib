package com.wf.wflib.world.client.editor;

import com.wf.wflib.world.WorldSystem;
import com.wf.wflib.core.api.WFLib;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import com.wf.wflib.world.preview.PreviewEngine;
import com.wf.wflib.world.api.ResourceGenerator;
import com.wf.wflib.world.gen.WfConfig;
import com.wf.wflib.world.live.WfLive;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import com.wf.wflib.platform.ids.Ids;

/** Go page "Generate ore distribution", over one {@link ResourceGenerator}: seeded attempts, thumbnails, load one. */
final class GeneratorTab {

    private static final int THUMB = 160;

    private final ResourceGenerator generator;
    private String params;
    private int attempts = 4;
    private String seed = "";
    private List<ResourceGenerator.Attempt> candidates = List.of();
    private String report = "";
    private String error = "";

    GeneratorTab(ResourceGenerator generator) {
        this.generator = generator;
        this.params = WfConfig.GSON.toJson(generator.defaultParams());
    }

    String name() {
        return generator.name();
    }

    void section(WfEditorScreen screen, Panel panel) {
        panel.hint(generator.hint());
        // MultiLineTextField width fixed at construction => real width now.
        MultiLineEditBox box = new MultiLineEditBox(screen.getMinecraft().font, 0, 0, panel.inner(), 110,
                Component.empty(),
                Component.literal("params"));
        box.setValue(params);
        box.setValueListener(v -> params = v);
        panel.tall(box, 110);
        panel.cols(new int[] { 90, panel.inner() - 92 }, Panel.number(attempts, false, "attempts", v -> {
            if (v != null) {
                attempts = Math.max(1, Math.min(12, (int) Math.rint(v)));
            }
        }), Panel.edit(seed, "seed (random)", v -> seed = v));
        panel.row(Panel.button("Generate", b -> generate(screen)), Panel.button("Reset dials", b -> {
            params = WfConfig.GSON.toJson(generator.defaultParams());
            screen.rebuildPanel();
        }), Panel.button("Show attempts", b -> {
            if (!candidates.isEmpty()) {
                screen.openScreen(new AttemptsScreen(screen));
            }
        }));
        if (!error.isEmpty()) {
            panel.text("§c! " + error, 0xFFFFFFFF);
        }
    }

    private void generate(WfEditorScreen screen) {
        JsonObject p;
        try {
            p = JsonParser.parseString(params).getAsJsonObject();
        } catch (RuntimeException e) {
            error = "bad JSON: " + e.getMessage();
            screen.rebuildPanel();
            return;
        }
        String base = seed.isBlank() ? Integer.toHexString(new Random().nextInt()) : seed.trim();
        seed = base;
        List<String> seeds = new ArrayList<>();
        for (int i = 0; i < attempts; i++) {
            seeds.add("_" + base + "_" + i);
        }
        try {
            ResourceGenerator.Result r = generator.generate(p, screen.session().base.catalog, seeds);
            candidates = r.attempts();
            report = r.report();
            error = "";
            screen.openScreen(new AttemptsScreen(screen));
        } catch (RuntimeException e) {
            error = String.valueOf(e.getMessage());
            screen.rebuildPanel();
        }
    }

    /** Go page modal: thumbnails paint {@link ResourceGenerator#thumbnailZones}; click one to load it. */
    final class AttemptsScreen extends Screen {

        private final WfEditorScreen editor;
        private final List<DynamicTexture> tex = new ArrayList<>();
        private final List<ResourceLocation> ids = new ArrayList<>();
        private final java.util.Map<Integer, String> failed = new java.util.concurrent.ConcurrentHashMap<>();
        private double scroll;

        AttemptsScreen(WfEditorScreen editor) {
            super(Component.literal("Generated attempts"));
            this.editor = editor;
        }

        @Override
        protected void init() {
            addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose()).bounds(width - 64, 4, 60,
                    18).build());
            if (!tex.isEmpty()) {
                return;
            }
            WfSession.Snapshot s = editor.shown();
            if (s == null) {
                return;
            }
            for (int i = 0; i < candidates.size(); i++) {
                DynamicTexture t = new DynamicTexture(new NativeImage(NativeImage.Format.RGBA, THUMB, THUMB, true));
                ResourceLocation id = Ids.of(WFLib.MODID, "wfworld/attempt_" + i +
                        "_" + System.identityHashCode(this));
                minecraft.getTextureManager().register(id, t);
                tex.add(t);
                ids.add(id);
                ResourceGenerator.Attempt a = candidates.get(i);
                int at = i;
                WfConfig trial = editor.cfg().copy();
                trial.resources = WfConfig.GSON.fromJson(a.resources(), WfConfig.Resources.class);
                PreviewEngine.async(() -> {
                    WfLive.Eval e = s.live().overview(THUMB);
                    return s.live().trialZones(trial, e, generator.thumbnailZones());
                }).thenAcceptAsync(ch -> paint(t, ch), minecraft).exceptionally(x -> {
                    WorldSystem.LOGGER.warn("attempt thumbnail failed", x);
                    failed.put(at, String.valueOf(x.getCause() != null ? x.getCause().getMessage() : x));
                    return null;
                });
            }
        }

        private void paint(DynamicTexture t, float[][] ch) {
            NativeImage img = t.getPixels();
            for (int r = 0; r < THUMB; r++) {
                for (int c = 0; c < THUMB; c++) {
                    int i = r * THUMB + c;
                    double land = ch[3] != null ? ch[3][i] : 1;
                    double base = 18 + 70 * land;
                    int rr = (int) Math.min(255, base + (ch[0] != null ? ch[0][i] : 0) * 230);
                    int gg = (int) Math.min(255, base + (ch[1] != null ? ch[1][i] : 0) * 230);
                    int bb = (int) Math.min(255, base + (ch[2] != null ? ch[2][i] : 0) * 230);
                    img.setPixelRGBA(c, r, FastColor.ABGR32.color(255, bb, gg, rr));
                }
            }
            t.upload();
        }

        private int cols() {
            return Math.max(1, (width - 20) / (THUMB + 12));
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
            super.render(g, mouseX, mouseY, pt);
            g.drawString(font, "Generated attempts  §7" + generator.legend() + " · click one to load it", 8, 8,
                    0xFFFFFFFF, false);
            int cols = cols();
            int y0 = 28 - (int) scroll;
            for (int i = 0; i < ids.size(); i++) {
                int x = 10 + (i % cols) * (THUMB + 12), y = y0 + (i / cols) * (THUMB + 22);
                g.fill(x - 2, y - 2, x + THUMB + 2, y + THUMB + 2, mouseX >= x && mouseX < x + THUMB && mouseY >= y &&
                        mouseY < y + THUMB ? 0xFFE08A4F : 0xFF34363A);
                g.blit(ids.get(i), x, y, 0, 0, THUMB, THUMB, THUMB, THUMB);
                String err = failed.get(i);
                g.drawCenteredString(font, "#" + (i + 1) + (err != null ? " !" : ""), x + THUMB / 2, y + THUMB + 4,
                        err != null ? 0xFFE06060 : 0xFF9A978F);
                if (err != null && mouseX >= x && mouseX < x + THUMB && mouseY >= y && mouseY < y + THUMB) {
                    g.renderTooltip(font, Component.literal(err), mouseX, mouseY);
                }
            }
            int ty = y0 + ((ids.size() + cols - 1) / cols) * (THUMB + 22) + 6;
            for (String line : report.split("\n")) {
                g.drawString(font, line, 10, ty, 0xFF9A978F, false);
                ty += 9;
            }
        }

        @Override
        public boolean mouseScrolled(double mx, double my, double sx, double sy) {
            scroll = Math.max(0, scroll - sy * 24);
            return true;
        }

        @Override
        public boolean mouseClicked(double mx, double my, int button) {
            if (super.mouseClicked(mx, my, button)) {
                return true;
            }
            int cols = cols();
            int y0 = 28 - (int) scroll;
            for (int i = 0; i < ids.size(); i++) {
                int x = 10 + (i % cols) * (THUMB + 12), y = y0 + (i / cols) * (THUMB + 22);
                if (mx >= x && mx < x + THUMB && my >= y && my < y + THUMB) {
                    editor.loadResources(WfConfig.GSON.fromJson(candidates.get(i).resources(),
                            WfConfig.Resources.class));
                    onClose();
                    return true;
                }
            }
            return false;
        }

        @Override
        public void onClose() {
            minecraft.setScreen(editor);
        }

        @Override
        public void removed() {
            ids.forEach(id -> minecraft.getTextureManager().release(id));
        }
    }
}
