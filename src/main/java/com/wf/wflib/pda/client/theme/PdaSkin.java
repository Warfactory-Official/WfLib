package com.wf.wflib.pda.client.theme;

import com.wf.gemrender.ui.Canvas;
import com.wf.wflib.ui.api.Binder;
import com.wf.wflib.ui.api.BoolProp;
import com.wf.wflib.ui.api.UiEval;
import com.wf.wflib.ui.api.Widget;
import com.wf.wflib.ui.api.WidgetDef;
import com.wf.wflib.pda.api.client.PdaThemeState;
import com.wf.wflib.ui.api.theme.PdaTheme;
import com.wf.wflib.ui.api.theme.ThemeSkin;
import com.wf.wflib.ui.api.theme.ThemeSkin.Ctl;

/** Shared semantic chrome, drawn from the active theme's {@link ThemeSkin}. Wrapping changes drawing only: child measurement and input rectangles are retained. */
public final class PdaSkin {
    public enum Role { AUTO, CHECKBOX, TOGGLE, ACTION, CARD }
    private static Role role = Role.AUTO;
    private static boolean selected;
    private PdaSkin() { }
    public static boolean active() { return PdaThemeState.inPda(); }
    public static WidgetDef role(Role role, String selected, WidgetDef child) { return new Styled(role, selected, child); }
    private record Styled(Role skinRole, String selection, WidgetDef child) implements WidgetDef {
        public Widget create(Binder binder) {
            Widget node = binder.child(child);
            BoolProp on = binder.bool(selection);
            return new Widget() {
                public void measure(UiEval ev) { node.measure(ev); width = node.width(); height = node.height(); }
                public void draw(UiEval ev, float x, float y, float w, float h) {
                    Role before = role; boolean wasSelected = selected;
                    role = skinRole; selected = on.get(ev);
                    try { node.draw(ev, x, y, w, h); }
                    finally { role = before; selected = wasSelected; }
                }
            };
        }
    }
    public static void panel(Canvas c, float x, float y, float w, float h, int back, int edge, float line) {
        ThemeSkin skin = PdaThemeState.theme().skin();
        if (skin.panel() != null) {
            plate(c, x, y, w, h, back, edge, line, false, skin.panel());
        } else {
            if ((back >>> 24) != 0) c.fill(x, y, x + w, y + h, back);
            if ((edge >>> 24) != 0 && line > 0) c.frame(x, y, x + w, y + h, Math.min(1, line), edge);
        }
        if (role == Role.CARD) c.fill(x + 1, y + 1, x + w - 1, y + 2, skin.ctl(Ctl.CARD_LINE));
    }
    public static void button(Canvas c, float x, float y, float w, float h, int back, int edge, float line,
                              boolean hover, boolean enabled, float inset) {
        // Transparent catchers and icon-only controls keep their original appearance and input behaviour.
        if ((back >>> 24) == 0 && (edge >>> 24) == 0) return;
        Role use = role;
        PdaTheme theme = PdaThemeState.theme();
        ThemeSkin skin = theme.skin();
        int ink = enabled ? theme.text() : theme.dim();
        if (skin.button() != null) {
            plate(c, x, y, w, h, back, edge, line, hover, skin.button());
        } else {
            panel(c, x, y, w, h, back, edge, line);
        }
        if (use == Role.TOGGLE || use == Role.CHECKBOX) {
            float cy = y + h / 2;
            if (inset < 10) {
                c.roundFrame(x + .5f, cy - 1.25f, x + 3, cy + 1.25f, 1.25f, .5f, ink);
                if (selected) c.fill(x + 1, cy - .5f, x + 2.5f, cy + .5f, ink);
            } else if (use == Role.CHECKBOX) {
                c.frame(x + 3, cy - 3, x + 9, cy + 3, .7f, ink);
                if (selected) {
                    c.line(x + 4, cy, x + 6, cy + 2, .8f, ink);
                    c.line(x + 6, cy + 2, x + 8, cy - 2, .8f, ink);
                }
            } else {
                c.roundFrame(x + 3, cy - 3, x + 9, cy + 3, 3, .7f, ink);
                if (selected) c.roundRect(x + 4.5f, cy - 1.5f, x + 7.5f, cy + 1.5f, 1.5f, ink);
            }
        }
        if (skin.button() == null && hover && line > 0) c.frame(x, y, x + w, y + h, 1, ink);
    }
    /** Same two-unit gutter as classic. Arrow end targets are registered by the shared scrollbar. */
    public static void scroll(Canvas c, float x, float y, float h, float thumbY, float thumbH) {
        ThemeSkin skin = PdaThemeState.theme().skin();
        int arrow = skin.ctl(Ctl.SCROLL_ARROW);
        c.fill(x, y, x + 2, y + h, skin.ctl(Ctl.SCROLL_TRACK));
        c.line(x, y + 3, x + 1, y + 1, .5f, arrow);
        c.line(x + 1, y + 1, x + 2, y + 3, .5f, arrow);
        c.line(x, y + h - 3, x + 1, y + h - 1, .5f, arrow);
        c.line(x + 1, y + h - 1, x + 2, y + h - 3, .5f, arrow);
        c.fill(x + .25f, thumbY, x + 1.75f, thumbY + thumbH, skin.ctl(Ctl.SCROLL_THUMB));
    }

    private static void plate(Canvas c, float x, float y, float w, float h, int back, int edge, float line, boolean hover,
                              ThemeSkin.Plate p) {
        PdaTheme theme = PdaThemeState.theme();
        float x1 = x + w;
        float y1 = y + h;
        float k = p.shape() == ThemeSkin.Shape.ANGLED ? Math.min(p.cut(), Math.min(w, h) / 4) : 0;
        if (hover && p.hover() == ThemeSkin.Hover.FILL) back = theme.accent();
        if (p.sprite() != null) {
            ThemeSkin.Sprite s = p.sprite();
            var texture = hover && s.hoverTexture() != null ? s.hoverTexture() : s.texture();
            float inset = Math.min(s.border(), Math.min(w, h) / 2);
            c.nineSlice(Canvas.textureId(texture), x, y, x1, y1, inset, 0, 0, 1, 1, (float) s.border() / s.width(),
                    (float) s.border() / s.height(), 0xFFFFFFFF);
        } else {
            if ((back >>> 24) != 0) {
                fill(c, x, y, x1, y1, k, shade(back, p.gradient()), shade(back, -p.gradient()));
                if (p.texture() > 0) brushed(c, x, y, x1, y1, k, p.texture());
                if (p.selectedEdge() != 0 && back == theme.press()) c.fill(x, y + k, x + 2, y1, p.selectedEdge());
            }
            if ((edge >>> 24) != 0 && line > 0) border(c, x, y, x1, y1, k, edge, back, p);
            if (p.rivets() && w >= 24 && h >= 10) rivets(c, x, y, x1, y1, k, p.bevelLight(), edge);
        }
        if (hover && p.hover() != ThemeSkin.Hover.NONE) {
            outline(c, x, y, x1, y1, k, 1, p.hover() == ThemeSkin.Hover.ACCENT ? theme.accent() : theme.text());
        }
    }

    /** Angled shape cuts the top-left and bottom-right corners. */
    private static void outline(Canvas c, float x, float y, float x1, float y1, float k, float width, int argb) {
        float a = width / 2;
        if (k <= 0) {
            c.frame(x + a, y + a, x1 - a, y1 - a, width, argb);
            return;
        }
        float[] p = {x + k, y + a, x1 - a, y + a, x1 - a, y1 - k, x1 - k, y1 - a, x + a, y1 - a, x + a, y + k};
        c.polyline(p, 6, width, true, argb);
    }

    private static void fill(Canvas c, float x, float y, float x1, float y1, float k, int top, int bottom) {
        if (k <= 0) {
            c.gradient(x, y, x1, y1, top, bottom);
            return;
        }
        float t = k / (y1 - y);
        int upper = mix(top, bottom, t);
        int lower = mix(top, bottom, 1 - t);
        c.gradient(x + k, y, x1, y + k, top, upper);
        c.gradient(x, y + k, x1, y1 - k, upper, lower);
        c.gradient(x, y1 - k, x1 - k, y1, lower, bottom);
        c.triangle(x + k, y, x + k, y + k, x, y + k, upper);
        c.triangle(x1 - k, y1, x1 - k, y1 - k, x1, y1 - k, lower);
    }

    private static void brushed(Canvas c, float x, float y, float x1, float y1, float k, float strength) {
        int rows = (int) (y1 - y) - 2;
        for (int row = 0; row < rows; row++) {
            int h = (row * 0x9E3779B1 ^ (int) (x1 - x) * 0x85EBCA6B) >>> 16;
            int level = h & 3;
            if (level == 0) continue;
            float top = y + 1 + row;
            float left = x + 1 + Math.max(0, k - (top - y));
            float right = x1 - 1 - Math.max(0, k - (y1 - top - 1));
            int alpha = Math.round(strength * 0.5f * level / 3 * 255);
            c.fill(left, top, right, top + 1, (h & 4) == 0 ? alpha << 24 | 0xFFFFFF : alpha << 24);
        }
    }

    private static void border(Canvas c, float x, float y, float x1, float y1, float k, int edge, int back,
                               ThemeSkin.Plate p) {
        outline(c, x, y, x1, y1, k, 1, p.border() == ThemeSkin.Border.OUTLINE ? p.bevelLight() : edge);
        if (p.border() == ThemeSkin.Border.INSET) {
            outline(c, x + 1, y + 1, x1 - 1, y1 - 1, Math.max(0, k - 1), 1, p.bevelLight());
        } else if (p.border() == ThemeSkin.Border.BEVEL) {
            int dark = shade(back, -0.35f) | 0xFF000000;
            c.line(x + k + 1, y + 1.5f, x1 - 1, y + 1.5f, 1, p.bevelLight());
            c.line(x + 1.5f, y + k + 1, x + 1.5f, y1 - 1, 1, p.bevelLight());
            c.line(x + 1, y1 - 1.5f, x1 - k - 1, y1 - 1.5f, 1, dark);
            c.line(x1 - 1.5f, y + 1, x1 - 1.5f, y1 - k - 1, 1, dark);
        } else if (p.border() == ThemeSkin.Border.DOUBLE) {
            outline(c, x + 2, y + 2, x1 - 2, y1 - 2, Math.max(0, k - 2), 1, p.bevelLight());
        }
    }

    private static void rivets(Canvas c, float x, float y, float x1, float y1, float k, int light, int dark) {
        float in = 3;
        float[][] at = k > 0 ? new float[][]{{x1 - in, y + in}, {x + in, y1 - in}}
                : new float[][]{{x + in, y + in}, {x1 - in, y + in}, {x + in, y1 - in}, {x1 - in, y1 - in}};
        for (float[] p : at) {
            c.fill(p[0] - .4f, p[1] - .4f, p[0] + 1.1f, p[1] + 1.1f, dark);
            c.fill(p[0] - .75f, p[1] - .75f, p[0] + .75f, p[1] + .75f, light);
        }
    }

    private static int mix(int a, int b, float t) {
        int out = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            float v = (a >>> shift & 0xFF) + ((b >>> shift & 0xFF) - (a >>> shift & 0xFF)) * t;
            out |= Math.round(v) << shift;
        }
        return out;
    }

    /** {@code amount} > 0 toward white, < 0 toward black; alpha kept. */
    private static int shade(int argb, float amount) {
        int target = amount >= 0 ? 0xFFFFFF : 0;
        return mix(argb & 0xFFFFFF, target, Math.abs(amount)) | argb & 0xFF000000;
    }
}
