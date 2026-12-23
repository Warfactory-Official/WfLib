package com.wf.wflib.ui.api.widget;

import com.wf.gemrender.asset.ModelCache;
import com.wf.gemrender.ui.Canvas;
import com.wf.gemrender.vector.SvgImage;
import com.wf.gemrender.vector.SvgImages;
import com.wf.wflib.ui.api.Binder;
import com.wf.wflib.ui.api.ColorProp;
import com.wf.wflib.ui.api.UiEval;
import com.wf.wflib.ui.api.Widget;
import com.wf.wflib.ui.api.WidgetDef;
import net.minecraft.resources.ResourceLocation;

/** SVG fitted into {@code w x h}, tinted; {@code shadow}: dark copy behind it. */
public record Icon(ResourceLocation svg, float w, float h, String color, boolean shadow) implements WidgetDef {
    public static final float SHADOW_OFFSET = 0.5F;
    private static final int SHADOW_RGB = 0x101410;

    /** {@code argb}'s alpha scales the shadow. */
    public static int shadow(int argb) {
        return Math.round((argb >>> 24) * 0.6F) << 24 | SHADOW_RGB;
    }

    public static void draw(Canvas c, ModelCache.Handle<SvgImage> image, float x, float y, float w, float h, int argb,
                            boolean shadow) {
        SvgImage svg = image.get();
        if (svg == null || argb >>> 24 == 0) {
            return;
        }
        if (shadow) {
            c.svg(svg, x + SHADOW_OFFSET, y + SHADOW_OFFSET, x + w + SHADOW_OFFSET, y + h + SHADOW_OFFSET, shadow(argb));
        }
        c.svg(svg, x, y, x + w, y + h, argb);
    }

    @Override
    public Widget create(Binder binder) {
        ColorProp colour = binder.color(color);
        ModelCache.Handle<SvgImage> image = SvgImages.handle(svg);
        return new Widget() {
            @Override
            public void measure(UiEval ev) {
                width = w;
                height = h;
            }

            @Override
            public void draw(UiEval ev, float x, float y, float bw, float bh) {
                Icon.draw(ev.canvas, image, x, y, w, h, colour.get(ev), shadow);
            }
        };
    }
}
