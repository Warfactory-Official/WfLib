package com.wf.wflib.ui.api.widget;

import com.wf.gemrender.ui.Canvas;
import com.wf.wflib.ui.api.Binder;
import com.wf.wflib.ui.api.UiEval;
import com.wf.wflib.ui.api.Widget;
import com.wf.wflib.ui.api.WidgetDef;

/** Light key symbol around {@code text}; pixel font => stepped corners and a shaded foot, one font pixel each. */
public record KeyCap(String text) implements WidgetDef {
    private static final int FACE = 0xE8F4F4F2, FOOT = 0xE8A8A8A4;
    private static final float SIZE = 10, SCALE = 0.8F;
    private static final int CAPITAL_HEIGHT = 7, SIDE = 2;

    @Override
    public Widget create(Binder binder) {
        WidgetDef label = new HudText(text, "#FF181A18", false, Float.toString(SCALE));
        Widget round = binder.child(new Box("#E8F4F4F2", "0", 0, 1.5F, 2, 1, SIZE, SIZE, Point.CENTER, label));
        Widget line = binder.child(label);
        return new Widget() {
            private boolean pixel;
            private float p;

            @Override
            public void measure(UiEval ev) {
                pixel = PixelFont.active(ev.canvas);
                if (!pixel) {
                    round.measure(ev);
                    width = round.width();
                    height = round.height();
                    return;
                }
                line.measure(ev);
                p = PixelFont.snap(ev.canvas, SCALE);
                // the last glyph's advance carries one empty column
                width = line.width() - p + 2 * SIDE * p;
                height = (CAPITAL_HEIGHT + 2 * SIDE) * p;
                width = Math.max(width, height - p);
            }

            @Override
            public void draw(UiEval ev, float x, float y, float w, float h) {
                if (!pixel) {
                    round.draw(ev, x, y, w, h);
                    return;
                }
                Canvas c = ev.canvas;
                x = PixelFont.align(x, ev.pixel);
                y = PixelFont.align(y, ev.pixel);
                float x1 = x + width, y1 = y + height;
                c.fill(x, y + p, x + p, y1 - p, FACE);
                c.fill(x + p, y, x1 - p, y1 - p, FACE);
                c.fill(x1 - p, y + p, x1, y1 - p, FACE);
                c.fill(x + p, y1 - p, x1 - p, y1, FOOT);
                line.draw(ev, x + (width - line.width() + p) / 2, y + p + p / 2, line.width(), line.height());
            }
        };
    }
}
