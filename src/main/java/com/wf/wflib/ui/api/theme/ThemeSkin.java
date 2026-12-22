package com.wf.wflib.ui.api.theme;

import net.minecraft.resources.ResourceLocation;

import java.util.Map;

/** Drawn chrome of a themed PDA: plates for buttons and panels, and the colours of the role-specific controls. */
public record ThemeSkin(Plate button, Plate panel, Map<Ctl, Integer> controls) {
    public enum Shape { RECT, ANGLED }

    /** OUTLINE: one {@code bevelLight} line. INSET: edge line + {@code bevelLight} line 1 unit inside. */
    public enum Border { FLAT, BEVEL, DOUBLE, OUTLINE, INSET }

    /** FILL: whole shape in the accent. */
    public enum Hover { NONE, OUTLINE, ACCENT, FILL }

    public enum Ctl {
        CARD_LINE("cardLine"),
        SCROLL_TRACK("scrollTrack"), SCROLL_ARROW("scrollArrow"), SCROLL_THUMB("scrollThumb"),
        SLIDER_TRACK("sliderTrack"), SLIDER_FILL("sliderFill"), SLIDER_THUMB("sliderThumb"),
        SLIDER_NOTCH("sliderNotch");

        public final String key;

        Ctl(String key) {
            this.key = key;
        }
    }

    /** Nine-slice region: {@code border} texture px per corner of a {@code width} x {@code height} texture. */
    public record Sprite(ResourceLocation texture, ResourceLocation hoverTexture, int border, int width, int height) {
    }

    /**
     * Fill = the widget's own colour (theme tokens via the layout); {@code edge} = its border colour.
     * {@code gradient}, {@code texture}: 0..1. {@code sprite} non-null => replaces fill, border, texture, rivets.
     * {@code selectedEdge} (0 = none): 2-unit left bar when the fill equals the theme's {@code press} colour.
     */
    public record Plate(Shape shape, float cut, Border border, int bevelLight, float gradient, float texture,
                        boolean rivets, Hover hover, int selectedEdge, Sprite sprite) {
    }

    public int ctl(Ctl control) {
        return controls.get(control);
    }
}
