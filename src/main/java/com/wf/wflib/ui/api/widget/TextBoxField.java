package com.wf.wflib.ui.api.widget;

import com.wf.wflib.ui.api.UiSkin;
import com.wf.gemrender.ui.Canvas;
import com.wf.wflib.ui.api.theme.PdaFont;
import com.wf.wflib.ui.api.theme.PdaTheme;
import com.wf.wflib.ui.api.Binder;
import com.wf.wflib.ui.api.NumProp;
import com.wf.wflib.ui.api.UiEval;
import com.wf.wflib.ui.api.Widget;
import com.wf.wflib.ui.api.WidgetDef;
import com.wf.wflib.ui.api.input.Interactive;
import com.wf.wflib.ui.api.input.TextBox;
import com.wf.wflib.ui.api.input.UiInput;
import net.minecraft.Util;

/**
 * Click-to-focus input box over a {@link TextBox}: caret, selection (drag, shift + arrows), placeholder while empty,
 * error edge while {@link TextBox#error()}. Long input scrolls to keep the caret visible and is cut at the box edge by
 * measured width. Code-only (the model is a Java object), no JSON name.
 */
public record TextBoxField(TextBox box, String placeholder, String w, float h, Colours colours) implements WidgetDef {
    public TextBoxField(TextBox box, String placeholder, float w, float h, Colours colours) {
        this(box, placeholder, Float.toString(w), h, colours);
    }

    /** ARGB. */
    public record Colours(int back, int edge, int focusEdge, int errorEdge, int text, int placeholder, int selection) {
    }

    private static final float PAD = 4;
    private static final long BLINK_MS = 500;

    @Override
    public Widget create(Binder binder) {
        return new Node(binder.num(w));
    }

    private final class Node extends Widget implements Interactive {
        private final NumProp pw;
        /** First visible character, and where the text starts on screen (for pointer to caret). */
        private int start;
        private float textX;
        private Canvas canvas;
        private boolean gamma;

        Node(NumProp pw) {
            this.pw = pw;
        }

        @Override
        public void measure(UiEval ev) {
            width = Math.max(0, pw.getFloat(ev));
            height = h;
        }

        @Override
        public void draw(UiEval ev, float x, float y, float bw, float bh) {
            this.canvas = ev.canvas;
            Canvas canvas = ev.canvas;
            boolean focused = box.focused();
            gamma = UiSkin.current().active();
            PdaTheme t = UiSkin.current().theme();
            Colours colours = gamma ? new Colours(t.field(), t.edge(), t.text(), t.alert(), t.text(), t.dim(), t.select()) : TextBoxField.this.colours;
            int edge = box.error() ? colours.errorEdge() : focused ? colours.focusEdge() : colours.edge();
            canvas.fill(x, y, x + width, y + h, edge);
            canvas.fill(x + 1, y + 1, x + width - 1, y + h - 1, colours.back());
            float ty = y + (h - canvas.lineHeight()) / 2 + 1;
            CharSequence text = box.text();
            textX = x + PAD;
            float room = width - 2 * PAD;
            if (text.length() == 0 && !focused) {
                if (UiSkin.current().active()) UiSkin.current().textLine(ev, placeholder, textX, ty, room, colours.placeholder());
                else canvas.text(placeholder, textX, ty, colours.placeholder(), false);
            }
            int cursor = box.cursor();
            start = Math.min(start, text.length());
            if (cursor < start) {
                start = cursor;
            }
            while (start < cursor && canvas.width(text, start, cursor) > room) {
                start++;
            }
            int end = text.length();
            while (end > cursor && canvas.width(text, start, end) > room) {
                end--;
            }
            if (focused && box.hasSelection()) {
                int from = Math.max(start, box.selectionStart());
                int to = Math.min(end, box.selectionEnd());
                if (from < to) {
                    float sx = textX + canvas.width(text, start, from);
                    canvas.fill(sx, ty - 1, textX + canvas.width(text, start, to), ty + canvas.lineHeight() - 1, colours.selection());
                }
            }
            canvas.text(text, start, end, textX, ty, colours.text(), false);
            if (focused && Util.getMillis() / BLINK_MS % 2 == 0) {
                float cx = textX + canvas.width(text, start, cursor);
                canvas.fill(cx, ty - 1, cx + 1, ty + canvas.lineHeight() - 1, colours.text());
            }
            UiInput input = ev.input;
            if (input != null) {
                input.hit(x, y, x + width, y + h, this, null);
            }
        }

        /** Character boundary nearest the pointer, measured with the canvas of the last draw. */
        private int indexAt(float localX) {
            CharSequence text = box.text();
            if (canvas == null) {
                return text.length();
            }
            float target = localX - PAD;
            int best = start;
            float bestGap = Float.MAX_VALUE;
            for (int i = start; i <= text.length(); i++) {
                float gap = Math.abs(PdaFont.width(canvas, text, start, i, gamma) - target);
                if (gap < bestGap) {
                    bestGap = gap;
                    best = i;
                } else {
                    break;
                }
            }
            return best;
        }

        @Override
        public void press(Object item, float x, float y) {
            box.focus();
            box.place(indexAt(x), false);
        }

        @Override
        public void drag(Object item, float x, float y) {
            if (!Float.isNaN(x)) {
                box.place(indexAt(x), true);
            }
        }
    }
}
