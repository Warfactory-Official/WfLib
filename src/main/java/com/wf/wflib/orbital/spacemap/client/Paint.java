package com.wf.wflib.orbital.spacemap.client;

import com.wf.gemrender.ui.Canvas;

final class Paint {
    static final int FACE = 0xFFC0C0C0;
    static final int FACE_HOVER = 0xFFD4D4D4;
    static final int FACE_DOWN = 0xFFA8A8A8;
    static final int LIGHT = 0xFFFFFFFF;
    static final int SHADE = 0xFF606060;
    static final int INK = 0xFF000000;
    static final int INK_OFF = 0xFF808080;
    static final int TITLE = 0xFF000080;
    static final int PANEL = 0xFF000000;

    private Paint() {
    }

    static void bevel(Canvas canvas, float x, float y, float w, float h, int fill, boolean sunken) {
        canvas.fill(x, y, x + w, y + h, sunken ? SHADE : LIGHT);
        canvas.fill(x + 1, y + 1, x + w, y + h, sunken ? LIGHT : SHADE);
        canvas.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
    }

    static void panel(Canvas canvas, float x, float y, float w, float h) {
        bevel(canvas, x, y, w, h, PANEL, true);
    }

    static String fit(Canvas canvas, String text, float width) {
        if (canvas.width(text) <= width) {
            return text;
        }
        int end = text.length();
        while (end > 0 && canvas.width(text, 0, end) + canvas.width("..") > width) {
            end--;
        }
        return text.substring(0, end) + "..";
    }

    static void text(Canvas canvas, String text, float x, float y, float width, int colour) {
        canvas.text(fit(canvas, text, width), x, y, colour, false);
    }

    static void right(Canvas canvas, String text, float right, float y, int colour) {
        canvas.text(text, right - canvas.width(text), y, colour, false);
    }

    static void centred(Canvas canvas, String text, float cx, float y, float width, int colour) {
        String fitted = fit(canvas, text, width);
        canvas.text(fitted, (float) Math.floor(cx - canvas.width(fitted) / 2), y, colour, false);
    }
}
