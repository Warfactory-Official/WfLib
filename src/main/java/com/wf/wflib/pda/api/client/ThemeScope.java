package com.wf.wflib.pda.api.client;

import com.wf.wflib.ui.api.Binder;
import com.wf.wflib.ui.api.UiEval;
import com.wf.wflib.ui.api.Widget;
import com.wf.wflib.ui.api.WidgetDef;
import com.wf.wflib.pda.client.theme.PdaThemes;
import com.wf.wflib.ui.api.input.UiInput;
import com.wf.wflib.ui.api.theme.PdaTheme;

import java.util.function.Supplier;

/**
 * Marks everything drawn inside as PDA content, so shared widgets (Box, Button) apply the theme's chrome only there.
 * {@code themeId} (nullable): theme id forced inside, whatever the player selected.
 */
public record ThemeScope(WidgetDef child, Supplier<String> themeId) implements WidgetDef {
    /** Draws with the player's selected theme. */
    public ThemeScope(WidgetDef child) {
        this(child, null);
    }

    private static final UiInput.Feedback AUDIO = new UiInput.Feedback() {
        public void hover() { PdaSounds.request(PdaSounds.Event.HOVER); }
        public void click() { PdaSounds.request(PdaSounds.Event.CLICK); }
    };

    private PdaTheme forced() {
        return themeId == null ? PdaThemeState.overridden() : PdaThemes.get(themeId.get());
    }

    @Override
    public Widget create(Binder binder) {
        Widget node = binder.child(child);
        return new Widget() {
            @Override
            public void measure(UiEval ev) {
                boolean before = PdaThemeState.inPda;
                PdaThemeState.inPda = true;
                PdaTheme previous = PdaThemeState.override(forced());
                try {
                    node.measure(ev);
                    width = node.width();
                    height = node.height();
                } finally {
                    PdaThemeState.override(previous);
                    PdaThemeState.inPda = before;
                }
            }

            @Override
            public void draw(UiEval ev, float x, float y, float w, float h) {
                boolean before = PdaThemeState.inPda;
                PdaThemeState.inPda = true;
                var feedback = ev.input == null ? null : ev.input.feedback(AUDIO);
                PdaTheme previous = PdaThemeState.override(forced());
                try {
                    node.draw(ev, x, y, w, h);
                } finally {
                    PdaThemeState.override(previous);
                    if (ev.input != null) ev.input.feedback(feedback);
                    PdaThemeState.inPda = before;
                }
            }
        };
    }
}
