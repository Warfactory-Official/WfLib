package com.wf.wflib.ui.api.widget;

import com.wf.gemrender.ui.Canvas;
import com.wf.wflib.ui.api.Binder;
import com.wf.wflib.ui.api.ColorProp;
import com.wf.wflib.ui.api.ItemsRef;
import com.wf.wflib.ui.api.RepeatScope;
import com.wf.wflib.ui.api.UiEval;
import com.wf.wflib.ui.api.Widget;
import com.wf.wflib.ui.api.WidgetDef;
import com.wf.wflib.ui.api.input.RadialPick;

import java.util.List;

/**
 * Radial menu: one ring segment per element of list signal {@code items}, first at the top, clockwise. Pointer angle
 * about the centre picks the segment (any distance beyond {@code inner / 2}) into {@code pick}. {@code child}: per
 * element at segment mid-radius, element subject bound; {@code centre}: the hovered element, else {@code idle}
 * (nullable). Hovered segment grows by {@code grow} and takes {@code hoverColor}. Grows in over {@link #OPEN_S}.
 * Size {@code 2 (outer + grow)} square.
 */
public record Radial(String items, float inner, float outer, float gap, float grow, String color, String hoverColor,
                     RadialPick pick, WidgetDef child, WidgetDef centre, WidgetDef idle) implements WidgetDef {
    public static final float OPEN_S = 0.12F;

    @Override
    public Widget create(Binder binder) {
        ColorProp base = binder.color(color);
        ColorProp lit = binder.color(hoverColor);
        ItemsRef<?> ref = binder.items(items);
        RepeatScope scope = binder.enterScope(ref);
        Widget content = binder.child(child);
        Widget middle = centre == null ? null : binder.child(centre);
        binder.exitScope();
        Widget rest = idle == null ? null : binder.child(idle);
        return new Widget() {
            private final float[] at = new float[2];
            private long opened;

            @Override
            public void measure(UiEval ev) {
                width = height = 2 * (outer + grow);
            }

            @Override
            public void draw(UiEval ev, float x, float y, float w, float h) {
                List<?> list = ref.get(ev);
                int n = list.size();
                float cx = x + width / 2;
                float cy = y + height / 2;
                long now = System.nanoTime();
                if (opened == 0) {
                    opened = now;
                }
                float t = Math.min((now - opened) * 1e-9F / OPEN_S, 1);
                float e = t * t * (3 - 2 * t);
                float step = n == 0 ? 360 : 360F / n;
                int hover = -1;
                if (n > 0 && ev.input != null && ev.input.pointerLocal(at)) {
                    float dx = at[0] - cx;
                    float dy = at[1] - cy;
                    if (dx * dx + dy * dy >= inner * inner * 0.25F) {
                        float deg = (float) Math.toDegrees(Math.atan2(dy, dx)) + 90 + step / 2;
                        deg -= 360 * (float) Math.floor(deg / 360);
                        hover = Math.min((int) (deg / step), n - 1);
                    }
                }
                pick.hovered = hover;
                pick.count = n;
                Canvas canvas = ev.canvas;
                Object saved = ev.saveItem(ref);
                for (int i = 0; i < n; i++) {
                    boolean on = i == hover;
                    float in = inner * e - (on ? grow * 0.5F : 0);
                    float out = outer * e + (on ? grow : 0);
                    float mid = (in + out) / 2;
                    float centreDeg = -90 + i * step;
                    float from = (float) Math.toRadians(centreDeg - step / 2) + gap / mid / 2;
                    float sweep = (float) Math.toRadians(step) - gap / mid;
                    ev.enterItem(ref, scope, list.get(i), i, n);
                    canvas.arc(cx, cy, mid, out - in, from, sweep, on ? lit.get(ev) : base.get(ev));
                    content.measure(ev);
                    double a = Math.toRadians(centreDeg);
                    content.draw(ev, cx + (float) Math.cos(a) * mid - content.width() / 2,
                            cy + (float) Math.sin(a) * mid - content.height() / 2, content.width(), content.height());
                }
                if (hover >= 0 && middle != null) {
                    ev.enterItem(ref, scope, list.get(hover), hover, n);
                    middle.measure(ev);
                    middle.draw(ev, cx - middle.width() / 2, cy - middle.height() / 2, middle.width(), middle.height());
                } else if (hover < 0 && rest != null) {
                    rest.measure(ev);
                    rest.draw(ev, cx - rest.width() / 2, cy - rest.height() / 2, rest.width(), rest.height());
                }
                ev.restoreItem(ref, saved);
            }
        };
    }
}
