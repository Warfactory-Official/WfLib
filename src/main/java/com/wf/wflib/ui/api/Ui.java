package com.wf.wflib.ui.api;

import com.wf.wflib.ui.BoundOnly;
import com.wf.wflib.ui.api.widget.Align;
import com.wf.wflib.ui.api.widget.Anchor;
import com.wf.wflib.ui.api.widget.Arc;
import com.wf.wflib.ui.api.widget.Bar;
import com.wf.wflib.ui.api.input.UiAction;
import com.wf.wflib.ui.api.input.UiDrag;
import com.wf.wflib.ui.api.input.UiSetter;
import com.wf.wflib.ui.api.widget.Box;
import com.wf.wflib.ui.api.widget.Button;
import com.wf.wflib.ui.api.widget.DragArea;
import com.wf.wflib.ui.api.widget.Flow;
import com.wf.wflib.ui.api.widget.HudText;
import com.wf.wflib.ui.api.widget.Icon;
import com.wf.wflib.ui.api.widget.Line;
import com.wf.wflib.ui.api.widget.ListView;
import com.wf.wflib.ui.api.widget.Place;
import com.wf.wflib.ui.api.widget.Point;
import com.wf.wflib.ui.api.widget.Poly;
import com.wf.wflib.ui.api.widget.Rect;
import com.wf.wflib.ui.api.widget.ScrollBox;
import com.wf.wflib.ui.api.widget.Repeat;
import com.wf.wflib.ui.api.widget.Sized;
import com.wf.wflib.ui.api.widget.Slider;
import com.wf.wflib.ui.api.widget.Stack;
import com.wf.wflib.ui.api.widget.Text;
import com.wf.wflib.ui.api.widget.Transform;
import com.wf.wflib.ui.api.widget.When;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Shorthand constructors for layouts built in Java; every argument string is an expression or template. */
public final class Ui {
    private Ui() {
    }

    public static UiLayout layout(ResourceLocation id, WidgetDef root) {
        return new UiLayout(id, root);
    }

    public static WidgetDef stack(WidgetDef... children) {
        return new Stack(List.of(children));
    }

    public static WidgetDef row(float gap, WidgetDef... children) {
        return new Flow(false, gap, Align.START, List.of(children));
    }

    public static WidgetDef row(float gap, Align align, WidgetDef... children) {
        return new Flow(false, gap, align, List.of(children));
    }

    public static WidgetDef column(float gap, WidgetDef... children) {
        return new Flow(true, gap, Align.START, List.of(children));
    }

    public static WidgetDef column(float gap, Align align, WidgetDef... children) {
        return new Flow(true, gap, align, List.of(children));
    }

    public static WidgetDef anchor(Point at, float margin, WidgetDef child) {
        return new Anchor(at, margin, "0", "0", child);
    }

    public static WidgetDef anchor(Point at, float margin, String dx, String dy, WidgetDef child) {
        return new Anchor(at, margin, dx, dy, child);
    }

    /** Child's {@code pivot} at ({@code x}, {@code y}) of the parent box; {@code ui.width} etc. available. */
    public static WidgetDef place(String x, String y, Point pivot, WidgetDef child) {
        return new Place(x, y, pivot, child);
    }

    /** Child's top-left at ({@code x}, {@code y}). */
    public static WidgetDef at(String x, String y, WidgetDef child) {
        return new Place(x, y, Point.TOP_LEFT, child);
    }

    public static WidgetDef text(String template, String color) {
        return new Text(template, color, false, "1");
    }

    public static WidgetDef shadowed(String template, String color) {
        return new Text(template, color, true, "1");
    }

    public static WidgetDef text(String template, String color, boolean shadow, String scale) {
        return new Text(template, color, shadow, scale);
    }

    /**
     * HUD hint: key cap(s) + {@code label} template; size 0 while {@code condition} is false or hints are off
     * ({@code ui.key_hints}) or no key is bound. {@code right}: label first, for a column on the right edge. JSON type {@code key_hint}.
     */
    public static WidgetDef keyHint(String condition, String label, boolean right, String... keys) {
        return keyHint(condition, null, label, right, keys);
    }

    public static WidgetDef keyCap(String text) {
        return new Box("#E8F4F4F2", "0", 0, 1.5F, 2, 1, 10, 10, Point.CENTER,
                new HudText(text, "#FF181A18", false, "0.8"));
    }

    /** + {@code icon} (SVG, null = none) between cap and label. */
    public static WidgetDef keyHint(String condition, ResourceLocation icon, String label, boolean right,
                                    String... keys) {
        WidgetDef[] caps = new WidgetDef[keys.length];
        for (int i = 0; i < keys.length; i++) {
            caps[i] = keyCap("{key:" + keys[i] + "}");
        }
        List<WidgetDef> parts = new ArrayList<>(3);
        parts.add(row(1.5F, Align.CENTER, caps));
        if (icon != null) {
            parts.add(new Icon(icon, 10, 10, "#FFF4F4F2", true));
        }
        parts.add(new HudText(label, "#FFD8D8D4", true, "0.85"));
        if (right) {
            Collections.reverse(parts);
        }
        return new BoundOnly(keys, when("ui.key_hints && (" + condition + ")",
                row(3.5F, Align.CENTER, parts.toArray(WidgetDef[]::new))));
    }

    public static WidgetDef when(String condition, WidgetDef then) {
        return new When(condition, then, null);
    }

    public static WidgetDef when(String condition, WidgetDef then, WidgetDef otherwise) {
        return new When(condition, then, otherwise);
    }

    public static WidgetDef rect(String w, String h, String color) {
        return new Rect(w, h, color, 0, 0);
    }

    public static WidgetDef rect(float w, float h, String color) {
        return new Rect(Float.toString(w), Float.toString(h), color, 0, 0);
    }

    public static WidgetDef spacer(float w, float h) {
        return new Sized(Float.toString(w), Float.toString(h), Point.TOP_LEFT, false, null);
    }

    public static WidgetDef sized(float w, float h, WidgetDef child) {
        return new Sized(Float.toString(w), Float.toString(h), Point.TOP_LEFT, false, child);
    }

    public static WidgetDef clip(float w, float h, WidgetDef child) {
        return new Sized(Float.toString(w), Float.toString(h), Point.TOP_LEFT, true, child);
    }

    public static WidgetDef panel(String background, float pad, WidgetDef child) {
        return new Box(background, "0", 0, 0, pad, pad, 0, 0, Point.TOP_LEFT, child);
    }

    public static WidgetDef bar(float w, float h, String value, String fill, String back) {
        return new Bar(w, h, value, fill, back, "0", Bar.Direction.RIGHT, false, "0/0", "0");
    }

    public static WidgetDef line(String x0, String y0, String x1, String y1, String width, String color) {
        return new Line(x0, y0, x1, y1, width, color);
    }

    public static WidgetDef arc(String cx, String cy, String radius, String thickness, String start, String sweep,
                                String color) {
        return new Arc(cx, cy, radius, thickness, start, sweep, color);
    }

    public static WidgetDef poly(String color, float... points) {
        return new Poly(points, color);
    }

    public static WidgetDef rotate(String degrees, Point pivot, WidgetDef child) {
        return new Transform("0", "0", degrees, "1", pivot, child);
    }

    public static WidgetDef scale(String scale, WidgetDef child) {
        return new Transform("0", "0", "0", scale, Point.TOP_LEFT, child);
    }

    /** Child in host units (GUI pixels for the HUD) inside a relative layout; its own expressions still read layout units. */
    public static WidgetDef absolute(WidgetDef child) {
        return new Transform("0", "0", "0", "1gu", Point.TOP_LEFT, child);
    }

    public static WidgetDef offset(String dx, String dy, WidgetDef child) {
        return new Transform(dx, dy, "0", "1", Point.TOP_LEFT, child);
    }

    public static WidgetDef grid(String items, int columns, float gap, WidgetDef child) {
        return new Repeat(items, false, gap, Align.START, 0, columns, 0, child);
    }

    public static WidgetDef repeat(String items, boolean vertical, float gap, WidgetDef child) {
        return new Repeat(items, vertical, gap, Align.START, 0, 0, 0, child);
    }

    /** Padded button; {@code hover} doubles as the pressed colour. */
    public static WidgetDef button(String background, String hover, float pad, UiAction action, WidgetDef child) {
        return new Button(action, "true", background, hover, hover, "0", 0, 0, pad, pad, 0, 0, Point.TOP_LEFT, child);
    }

    /** Fixed-size button, child centred. */
    public static WidgetDef button(float w, float h, String background, String hover, String border, UiAction action,
                                   WidgetDef child) {
        return new Button(action, "true", background, hover, hover, border, 1, 0, 0, 0, w, h, Point.CENTER, child);
    }

    public static WidgetDef list(String items, float rowHeight, float gap, String w, String h, String bar,
                                 WidgetDef row) {
        return new ListView(items, rowHeight, gap, w, h, bar, row);
    }

    public static WidgetDef scroll(String w, String h, String bar, WidgetDef child) {
        return new ScrollBox(w, h, 8, bar, child);
    }

    public static WidgetDef slider(String w, String h, String value, UiSetter set, String track, String fill,
                                   String knob) {
        return new Slider(w, h, value, set, 0.05f, track, fill, knob);
    }

    public static WidgetDef drag(String w, String h, UiDrag handler, WidgetDef child) {
        return new DragArea(w, h, handler, child);
    }
}
