package com.wf.wflib.ui.api.widget;

import com.wf.gemrender.ui.Canvas;

/** Bitmap default font (whole-pixel advances): text scale snaps to whole framebuffer pixels per font pixel. */
final class PixelFont {
    private static final String[] SAMPLES = {"R", "a", "m", "g", "4", "7", "P", "w"};
    /** Rounds up only from here, or snapped text outgrows its box. */
    private static final float ROUND_UP = 0.65F;
    private static int version = -1;
    private static boolean pixel;

    private PixelFont() {
    }

    static boolean active(Canvas canvas) {
        if (canvas.fontVersion() != version) {
            version = canvas.fontVersion();
            pixel = true;
            for (String s : SAMPLES) {
                float w = canvas.width(s);
                pixel &= w == Math.round(w);
            }
        }
        return pixel;
    }

    static float snap(Canvas canvas, float scale) {
        return active(canvas) ? snap(scale, canvas.pixelsPerUnit()) : scale;
    }

    static float snap(float scale, float pixelsPerUnit) {
        return Math.max(1, (float) Math.floor(scale * pixelsPerUnit + 1 - ROUND_UP)) / pixelsPerUnit;
    }

    static float align(float v, float pixel) {
        return Math.round(v / pixel) * pixel;
    }
}
