package com.wf.wflib.ui.api.widget;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PixelFontTest {
    @Test
    void scaleLandsOnWholePixels() {
        assertEquals(3 / 4F, PixelFont.snap(0.85F, 4));
        assertEquals(1F, PixelFont.snap(1, 4));
        assertEquals(1F, PixelFont.snap(0.1F, 1));
        for (float ppu = 1; ppu < 9; ppu += 0.13F) {
            for (float s = 0.6F; s < 3; s += 0.07F) {
                float px = PixelFont.snap(s, ppu) * ppu;
                assertEquals(Math.round(px), px, 1e-4F);
            }
        }
    }
}
