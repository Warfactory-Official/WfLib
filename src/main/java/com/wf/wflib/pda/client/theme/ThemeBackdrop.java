package com.wf.wflib.pda.client.theme;

import com.wf.wflib.pda.api.client.PdaShell;
import com.wf.wflib.pda.api.client.PdaThemeState;
import com.wf.wflib.ui.api.Binder;
import com.wf.wflib.ui.api.UiEval;
import com.wf.wflib.ui.api.Widget;
import com.wf.wflib.ui.api.WidgetDef;
import com.wf.wflib.ui.api.theme.PdaTheme;

/** Theme's vertical backdrop gradient over the clear colour; draws nothing when the theme has none. */
public record ThemeBackdrop() implements WidgetDef {
    @Override
    public Widget create(Binder binder) {
        return new Widget() {
            @Override
            public void measure(UiEval ev) {
                width = 0;
                height = 0;
            }

            @Override
            public void draw(UiEval ev, float x, float y, float w, float h) {
                PdaTheme t = PdaThemeState.theme();
                if (t.backTop() != 0 || t.backBottom() != 0) {
                    ev.canvas.gradient(0, 0, PdaShell.WIDTH, PdaShell.HEIGHT, t.backTop(), t.backBottom());
                }
            }
        };
    }
}
