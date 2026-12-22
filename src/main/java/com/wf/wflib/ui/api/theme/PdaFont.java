package com.wf.wflib.ui.api.theme;

import com.wf.gemrender.ui.Canvas;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import com.wf.wflib.ui.api.UiSkin;

/** The theme's font replaces the default font inside PDA scopes only. */
public final class PdaFont {
    private static boolean measuring;
    private PdaFont() { }
    private static ResourceLocation themeFont() {
        UiSkin skin = UiSkin.current();
        return skin.inPda() || measuring ? skin.theme().font() : null;
    }
    public static boolean active() { return themeFont() != null; }
    /** Changes whenever the font does; 0 = none. */
    public static int variant() { ResourceLocation font = themeFont(); return font == null ? 0 : font.hashCode(); }
    /** Pointer-to-caret runs between frames, outside ThemeScope. Retain the last draw's font metrics. */
    public static float width(Canvas canvas, CharSequence text, int start, int end, boolean scoped) {
        boolean before = measuring;
        measuring = scoped;
        try { return canvas.width(text, start, end); }
        finally { measuring = before; }
    }
    public static ResourceLocation font(ResourceLocation original) {
        ResourceLocation font = themeFont();
        return font != null && Style.DEFAULT_FONT.equals(original) ? font : original;
    }
}
