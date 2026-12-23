package com.wf.wflib.ui;

import com.wf.wflib.ui.api.Binder;
import com.wf.wflib.ui.api.UiEval;
import com.wf.wflib.ui.api.Widget;
import com.wf.wflib.ui.api.WidgetDef;

import java.util.Arrays;

/** Zero size while every named key mapping is unbound. */
public record BoundOnly(String[] mappings, WidgetDef child) implements WidgetDef {

    @Override
    public Widget create(Binder binder) {
        KeyName[] keys = Arrays.stream(mappings).map(KeyName::of).toArray(KeyName[]::new);
        Widget inner = binder.child(child);
        return new Widget() {
            private boolean shown;

            @Override
            public void measure(UiEval ev) {
                shown = false;
                for (KeyName key : keys) {
                    shown |= !key.unbound();
                }
                if (shown) {
                    inner.measure(ev);
                }
                width = shown ? inner.width() : 0;
                height = shown ? inner.height() : 0;
            }

            @Override
            public void draw(UiEval ev, float x, float y, float w, float h) {
                if (shown) {
                    inner.draw(ev, x, y, w, h);
                }
            }
        };
    }
}
