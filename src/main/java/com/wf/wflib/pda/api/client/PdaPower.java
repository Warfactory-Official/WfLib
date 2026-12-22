package com.wf.wflib.pda.api.client;

import com.wf.gemrender.ui.Canvas;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.ui.api.Binder;
import com.wf.wflib.ui.api.UiEval;
import com.wf.wflib.ui.api.Widget;
import com.wf.wflib.ui.api.WidgetDef;
import com.wf.wflib.pda.api.client.PdaThemeState.Token;
import net.minecraft.resources.ResourceLocation;

/**
 * Screen power-on over seconds since the draw began: {@link #overlay} as a {@link PdaShell}-sized layout's last
 * layer, {@link #seconds(float)} once per frame.
 */
public final class PdaPower {
    /** Button press of the full version, s. */
    public static final float PRESS = 0.50f;
    /** Content fully shown, s. */
    public static final float FULL_END = 1.6f;
    public static final float FAST_END = 0.30f;
    private static final float FAST_START = 0.12f;
    private static final float MARK_IN = PRESS + 0.13f;
    private static final float CONTENT_IN = FULL_END - 0.13f;
    /** {@code textures/pda/screen_off.png}. */
    private static final int OFF = 0x0B0E0D;
    /** White share. */
    private static final float GLOW = 0.3f;
    /** Backlight after {@link #PRESS}: s, level. One dip: <= 2 rises, photosensitivity. */
    private static final float[][] BACKLIGHT = {{0.02f, 0}, {0.04f, 0.55f}, {0.07f, 0.15f}, {0.13f, 1}};

    private boolean full;
    private float seconds;

    /** Dark, at 0 s. */
    public void arm(boolean full) {
        this.full = full;
        seconds = 0;
    }

    /** Clicks on passing {@link #PRESS}. */
    public void seconds(float now) {
        if (full && seconds < PRESS && now >= PRESS && now < FULL_END) {
            PdaSounds.request(PdaSounds.Event.POWER);
        }
        seconds = now;
    }

    public void finish() {
        seconds = end();
    }

    public boolean running() {
        return seconds < end();
    }

    public float end() {
        return full ? FULL_END : FAST_END;
    }

    /** Backlight, 0..1. */
    public float level() {
        if (!full) {
            return ramp(seconds, FAST_START, FAST_END);
        }
        float t = seconds - PRESS;
        float[] from = BACKLIGHT[0];
        if (t <= from[0]) {
            return 0;
        }
        for (int i = 1; i < BACKLIGHT.length; i++) {
            float[] to = BACKLIGHT[i];
            if (t < to[0]) {
                return from[1] + (to[1] - from[1]) * (t - from[0]) / (to[0] - from[0]);
            }
            from = to;
        }
        return 1;
    }

    /** Boot mark opacity. */
    public float mark() {
        return full ? ramp(seconds, MARK_IN - 0.05f, MARK_IN) : 0;
    }

    /** Bare backlight over the theme's near-black background until the mark is up. */
    float glow() {
        return full ? level() * (1 - ramp(seconds, MARK_IN - 0.03f, MARK_IN + 0.12f)) * GLOW : 0;
    }

    /** UI opacity over the lit blank screen. */
    public float content() {
        return full ? ramp(seconds, CONTENT_IN, FULL_END) : level();
    }

    /** Give of the device under the thumb, 0..1. */
    public float push() {
        float t = (seconds - PRESS + 0.07f) / 0.2f;
        return !full || t <= 0 || t >= 1 ? 0 : (float) Math.sin(Math.PI * Math.sqrt(t));
    }

    private static float ramp(float t, float from, float to) {
        float s = Math.clamp((t - from) / (to - from), 0, 1);
        return s * s * (3 - 2 * s);
    }

    public static WidgetDef overlay(PdaPower power) {
        return new Overlay(power);
    }

    private record Overlay(PdaPower power) implements WidgetDef {
        private static final float CX = PdaShell.WIDTH / 2;
        private static final ResourceLocation GEMERALD = Ids.of(WFLib.MODID, "textures/pda/gemerald.png");
        private static final float WIDE = 142;
        private static final float TALL = WIDE * 395 / 512;
        private static final float TOP = 46;
        private static final float BAR = 84;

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
                    if (!power.running()) {
                        return;
                    }
                    float cover = 1 - power.content();
                    float level = power.level();
                    Canvas c = ev.canvas;
                    c.fill(0, 0, PdaShell.WIDTH, PdaShell.HEIGHT, argb(mix(mix(OFF, PdaShell.clear(), level), 0xE8F0FF, power.glow()), cover));
                    float a = power.mark() * level * cover;
                    if (a > 0) {
                        mark(c, a);
                    }
                }
            };
        }

        private void mark(Canvas c, float a) {
            int text = argb(Token.TEXT.argb(), a);
            int accent = argb(Token.ACCENT.argb(), a);
            c.textCentred("Powered by", CX, TOP - 14, argb(Token.DIM.argb(), a), false);
            c.sprite(GEMERALD, CX - WIDE / 2, TOP, CX + WIDE / 2, TOP + TALL, argb(0xFFFFFF, a));
            float name = TOP + TALL + 8;
            float x = CX - c.width("GEMerald OS") / 2;
            x = c.text("GEM", x, name, accent, false);
            c.text("erald OS", x, name, text, false);
            float done = Math.clamp((power.seconds - MARK_IN) / (CONTENT_IN - MARK_IN), 0, 1);
            float top = name + 18;
            c.fill(CX - BAR / 2, top, CX + BAR / 2, top + 3, argb(Token.DIM.argb(), a * 0.35f));
            c.fill(CX - BAR / 2, top, CX - BAR / 2 + BAR * done, top + 3, accent);
        }

        private static int mix(int from, int to, float t) {
            int out = 0;
            for (int shift = 0; shift < 24; shift += 8) {
                int a = from >> shift & 0xFF;
                out |= Math.round(a + ((to >> shift & 0xFF) - a) * t) << shift;
            }
            return out;
        }

        private static int argb(int rgb, float a) {
            return Math.clamp(Math.round(a * 255), 0, 255) << 24 | rgb & 0xFFFFFF;
        }
    }
}
