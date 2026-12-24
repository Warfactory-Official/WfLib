package com.wf.wflib.ui.api.widget;

import com.wf.gemrender.ui.Canvas;
import com.wf.gemrender.ui.TextBuffer;
import com.wf.wflib.ui.api.Binder;
import com.wf.wflib.ui.api.ColorProp;
import com.wf.wflib.ui.api.NumProp;
import com.wf.wflib.ui.api.TextProp;
import com.wf.wflib.ui.api.UiEval;
import com.wf.wflib.ui.api.Widget;
import com.wf.wflib.ui.api.WidgetDef;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

/**
 * One line of templated text ({@link TextProp}) in the default font; {@code shadow} as {@link Icon}'s, {@code maxWidth} as
 * {@link Text}'s.
 */
public record HudText(String text, String color, boolean shadow, String scale, String maxWidth) implements WidgetDef {
    public HudText(String text, String color, boolean shadow, String scale) {
        this(text, color, shadow, scale, "0");
    }

    public static FormattedCharSequence line(String text) {
        return FormattedCharSequence.forward(text, Style.EMPTY);
    }

    public static void draw(Canvas canvas, FormattedCharSequence line, float x, float y, float scale, int argb,
                            boolean shadow) {
        if (argb >>> 24 == 0) {
            return;
        }
        canvas.push().translate(x, y).scale(scale);
        if (shadow) {
            float offset = Icon.SHADOW_OFFSET / scale;
            canvas.text(line, offset, offset, Icon.shadow(argb), false);
        }
        canvas.text(line, 0, 0, argb, false);
        canvas.pop();
    }

    @Override
    public Widget create(Binder binder) {
        TextProp template = binder.text(text);
        ColorProp colour = binder.color(color);
        NumProp size = binder.num(scale);
        NumProp limit = binder.num(maxWidth);
        return new Widget() {
            private final TextBuffer raw = new TextBuffer(template.capacity());
            private final TextBuffer shown = new TextBuffer(template.capacity());
            private FormattedCharSequence line = FormattedCharSequence.EMPTY;
            private int font = -1;
            private float shownMax;
            private float extent;
            private float s;

            @Override
            public void measure(UiEval ev) {
                template.write(ev, raw);
                Canvas canvas = ev.canvas;
                s = PixelFont.snap(canvas, size.getFloat(ev));
                float max = limit.getFloat(ev) / s;
                if (canvas.fontVersion() != font || max != shownMax || !raw.contentEquals(shown)) {
                    font = canvas.fontVersion();
                    shownMax = max;
                    shown.clear().append(raw);
                    String text = shown.toString();
                    line = line(text);
                    extent = canvas.width(line);
                    for (int keep = text.length() - 1; max > 0 && extent > max && keep >= 0; keep--) {
                        line = line(text.substring(0, keep) + "..");
                        extent = canvas.width(line);
                    }
                }
                width = extent * s;
                height = shown.length() == 0 ? 0 : (canvas.lineHeight() - 1) * s;
            }

            @Override
            public void draw(UiEval ev, float x, float y, float w, float h) {
                if (PixelFont.active(ev.canvas)) {
                    x = PixelFont.align(x, ev.pixel);
                    y = PixelFont.align(y, ev.pixel);
                }
                HudText.draw(ev.canvas, line, x, y, s, colour.get(ev), shadow);
            }
        };
    }
}
