package com.wf.wflib.pda.client.theme;

import com.wf.gemrender.ui.Canvas;
import com.wf.wflib.pda.api.client.PdaShell;
import com.wf.wflib.ui.api.Binder;
import com.wf.wflib.ui.api.UiEval;
import com.wf.wflib.ui.api.Widget;
import com.wf.wflib.ui.api.WidgetDef;
import com.wf.wflib.pda.api.client.PdaThemeState;
import com.wf.wflib.ui.api.theme.PdaTheme;

/**
 * Last layer of the PDA surface (under the cursor): gleam, scanlines, vignette and noise. Draws only decoration over fixed rectangles; strengths are capped by {@link PdaTheme}.
 */
public record ThemeLayer() implements WidgetDef {
    private static final float W = PdaShell.WIDTH;
    private static final float H = PdaShell.HEIGHT;

    @Override
    public Widget create(Binder binder) {
        return new Widget() {
            @Override
            public void measure(UiEval ev) {
                width = 0;
                height = 0;
            }

            @Override
            public void draw(UiEval ev, float x, float y, float w, float h) {
                Canvas c = ev.canvas;
                PdaTheme t = PdaThemeState.theme();
                double time = ev.time();
                PdaEffects.Frame frame = PdaEffects.frame(t, PdaThemeState.effects(), PdaThemeState.scanlines(),
                        PdaThemeState.vignette(), PdaThemeState.noise(), PdaThemeState.flicker(), time);
                if (frame.vignette() > 0) vignette(c, frame.vignette());
                if (frame.scanlines() > 0) scanlines(c, frame.scanlines());
                if (frame.noise() > 0) noise(c, frame.noise(), time);
                if (frame.flicker() > 0) c.fill(0, 0, W, H, alpha(0, frame.flicker()));
                if (PdaThemeState.effects() && t.gleam() > 0) gleam(c, t.gleam());
            }
        };
    }

    private static int alpha(int argb, float a) {
        int alpha = Math.clamp(Math.round(a * 255), 0, 255);
        return (alpha << 24) | (argb & 0xFFFFFF);
    }

    private static void scanlines(Canvas c, float a) {
        int color = alpha(0x000000, a);
        for (float y = 1; y < H; y += 2) {
            c.fill(0, y, W, y + 1, color);
        }
    }

    private static void vignette(Canvas c, float a) {
        int dark = alpha(0x000000, a);
        int clear = 0x00000000;
        float band = 38;
        c.gradient(0, 0, W, band, dark, clear);
        c.gradient(0, H - band, W, H, clear, dark);
        // Sides in steps: the canvas gradient is vertical only.
        for (int i = 0; i < 12; i++) {
            int step = alpha(0x000000, a * (1 - i / 12f) * 0.8f);
            c.fill(i * 3, 0, i * 3 + 3, H, step);
            c.fill(W - i * 3 - 3, 0, W - i * 3, H, step);
        }
    }

    private static void noise(Canvas c, float a, double time) {
        long seed = (long) (time * 24) * 0x9E3779B97F4A7C15L;
        for (int i = 0; i < 46; i++) {
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            float px = (seed >>> 33) % (int) W;
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            float py = (seed >>> 33) % (int) H;
            int v = (int) ((seed >>> 20) & 0x7F) + 0x60;
            c.fill(px, py, px + 1, py + 1, alpha((v << 16) | (v << 8) | v, a * 3));
        }
    }

    /** 115deg linear sheen, white at {@code a} fading to clear over the first 35% of the diagonal. */
    private static void gleam(Canvas c, float a) {
        final float dx = 0.9063f;
        final float dy = 0.4226f;
        float len = W * dx + H * dy;
        float ox = W / 2 - dx * len / 2;
        float oy = H / 2 - dy * len / 2;
        final float reach = 700;
        final int bands = 14;
        c.pushClip(0, 0, W, H);
        for (int i = 0; i < bands; i++) {
            float t0 = 0.35f * i / bands * len;
            float t1 = 0.35f * (i + 1) / bands * len;
            int argb = alpha(0xFFFFFF, a * (1 - (i + 0.5f) / bands));
            float ax = ox + dx * t0;
            float ay = oy + dy * t0;
            float bx = ox + dx * t1;
            float by = oy + dy * t1;
            c.quad(ax + dy * reach, ay - dx * reach, bx + dy * reach, by - dx * reach,
                    bx - dy * reach, by + dx * reach, ax - dy * reach, ay + dx * reach, argb);
        }
        c.popClip();
    }
}
