package com.wf.wflib.platform.gfx;

import com.mojang.blaze3d.platform.NativeImage;

/** Whole images as ABGR rows. */
public final class Pixels {

    private Pixels() {}

    public static int[] read(NativeImage image) {
        int w = image.getWidth();
        int[] abgr = new int[w * image.getHeight()];
        for (int k = 0; k < abgr.length; k++) {
            abgr[k] = image.getPixelRGBA(k % w, k / w);
        }
        return abgr;
    }

    public static void write(NativeImage image, int[] abgr) {
        int w = image.getWidth();
        for (int k = 0; k < abgr.length; k++) {
            image.setPixelRGBA(k % w, k / w, abgr[k]);
        }
    }

    public static NativeImage image(int size, int[] abgr) {
        NativeImage image = new NativeImage(size, size, false);
        write(image, abgr);
        return image;
    }
}
