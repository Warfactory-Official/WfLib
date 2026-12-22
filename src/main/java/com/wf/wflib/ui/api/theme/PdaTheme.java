package com.wf.wflib.ui.api.theme;

import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;

/**
 * The PDA look, from {@code pda_themes/<id>.json}: colour tokens (ARGB), drawn chrome and effect strengths (0..1 of
 * the layer's cap). Themes never change geometry, only what is drawn inside the same rectangles.
 * {@code font} (nullable): replaces the default font in PDA scopes. {@code gleam}: diagonal top-left sheen.
 * {@code backTop}/{@code backBottom} (0 = none): vertical backdrop gradient over {@code back}.
 * {@code ore}: the file's raw {@code ore} object (empty if absent); read-only.
 */
public record PdaTheme(String id, String name, int back, int bar, int panel, int hover, int press, int edge, int hi,
                       int text, int dim, int accent, int alert, int field, int caret, int select,
                       float scanlines, float vignette, float noise, float flicker, float gleam, int backTop,
                       int backBottom, ResourceLocation font, ThemeSkin skin, JsonObject ore) {
    /** The effect caps, so a theme file cannot make the screen unreadable. */
    public static final float MAX_SCANLINES = 0.30f;
    public static final float MAX_VIGNETTE = 0.50f;
    public static final float MAX_NOISE = 0.08f;
    public static final float MAX_FLICKER = 0.03f;
    public static final float MAX_GLEAM = 0.12f;

    public static double unsigned(int argb) {
        return argb & 0xFFFFFFFFL;
    }
}
