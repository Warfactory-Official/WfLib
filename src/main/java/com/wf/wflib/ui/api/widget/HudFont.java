package com.wf.wflib.ui.api.widget;

import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.ui.api.Binder;
import com.wf.wflib.ui.api.UiEval;
import com.wf.wflib.ui.api.Widget;
import com.wf.wflib.ui.api.WidgetDef;
import net.minecraft.resources.ResourceLocation;

/** Unstyled text of {@code child} (tapes, dials, Java widgets) in the HUD typeface. */
public record HudFont(WidgetDef child) implements WidgetDef {
    static final ResourceLocation FONT = Ids.of("wflib", "wf2");

    @Override
    public Widget create(Binder binder) {
        Widget node = binder.child(child);
        return new Widget() {
            @Override
            public void measure(UiEval ev) {
                ev.canvas.font(FONT);
                node.measure(ev);
                ev.canvas.font(null);
                width = node.width();
                height = node.height();
            }

            @Override
            public void draw(UiEval ev, float x, float y, float w, float h) {
                ev.canvas.font(FONT);
                node.draw(ev, x, y, w, h);
                ev.canvas.font(null);
            }
        };
    }
}
