package com.wf.wflib.orbital.spacemap.client;

import com.wf.gemrender.ui.Canvas;
import com.wf.wflib.orbital.OrbitalConfig;
import com.wf.wflib.orbital.spacemap.MapEntry;
import com.wf.wflib.orbital.spacemap.MapGeometry;
import net.minecraft.client.resources.language.I18n;

final class DetailPane implements SpaceMapView.Pane {
    private final SpaceMapModel model;

    DetailPane(SpaceMapModel model) {
        this.model = model;
    }

    void draw(SpaceMapView.Frame f, float x, float y, float w, float h) {
        Canvas c = f.canvas();
        Paint.panel(c, x, y, w, h);
        SpaceMapModel.Sat sat = model.selected();
        if (sat == null) {
            c.text(I18n.get("wflib.spacemap.select"), x + 4, y + 4, SpaceMapModel.GREY, false);
            return;
        }
        float inner = w - 8;
        String head = sat.name() + "   " + sat.kind() + "   " + orbit(sat);
        Paint.text(c, head, x + 4, y + 3, inner, SpaceMapModel.CYAN);
        if (!sat.own()) {
            boolean catalogued = sat.key.kind() == MapEntry.Kind.CATALOGUED;
            Paint.text(c, I18n.get("wflib.spacemap.foreign"), x + 4, y + 16, inner, Paint.LIGHT);
            Paint.text(c, catalogued ? I18n.get("wflib.spacemap.forecast",
                    SpaceMapModel.clock(f.tick() - sat.entry.orbit().seen()))
                    : I18n.get("wflib.spacemap.live"), x + 4, y + 26, inner, SpaceMapModel.GREY);
            return;
        }
        MapEntry.State s = sat.entry.state();
        float partsW = Math.max(86, w * 0.36f);
        float barsW = w - partsW - 8;
        bar(c, "wflib.spacemap.fuel", s.fuel(), SpaceMapModel.YELLOW, x + 4, y + 14, barsW);
        bar(c, "wflib.spacemap.power", s.power(), 0xFF00AADD, x + 4, y + 23, barsW);
        bar(c, "wflib.spacemap.body", s.body(), SpaceMapModel.GREEN, x + 4, y + 32, barsW);
        float px = x + w - partsW;
        part(c, I18n.get("wflib.spacemap.solar"), s.solar() >= 100 ? ok() : s.solar() + "%", s.solar() >= 100,
                px, y + 14, partsW - 4);
        part(c, I18n.get("wflib.spacemap.dish"), s.dish() ? ok() : I18n.get("wflib.spacemap.gone"), s.dish(), px,
                y + 23, partsW - 4);
        part(c, I18n.get("wflib.spacemap.instrument"), s.instrument() ? ok() : I18n.get("wflib.spacemap.gone"),
                s.instrument(), px, y + 32, partsW - 4);

        String contact;
        int colour;
        MapGeometry.Window window = model.forecast(sat, f.ground(), f.tick());
        if (!s.alive()) {
            contact = I18n.get("wflib.spacemap.wreck");
            colour = SpaceMapModel.RED;
        } else if (s.contact()) {
            contact = window != null && window.start() == 0 && window.length() >= 0
                    ? I18n.get("wflib.spacemap.in_contact_for", SpaceMapModel.clock(window.length()))
                    : I18n.get(s.hops() > 0 ? "wflib.spacemap.via_relay" : "wflib.spacemap.in_contact");
            colour = SpaceMapModel.GREEN;
        } else {
            contact = s.jammed() ? I18n.get("wflib.spacemap.jammed")
                    : window == null || window.start() == 0 ? I18n.get("wflib.spacemap.no_contact")
                    : window.length() < 0 ? I18n.get("wflib.spacemap.contact_in", SpaceMapModel.clock(window.start()))
                    : I18n.get("wflib.spacemap.contact_window", SpaceMapModel.clock(window.start()),
                    SpaceMapModel.clock(window.length()));
            colour = SpaceMapModel.YELLOW;
        }
        Paint.text(c, contact, x + 4, y + 42, inner, colour);
        if (s.alive() && !s.contact()) {
            Paint.text(c, I18n.get("wflib.spacemap.held"), x + 4, y + 50, inner, SpaceMapModel.GREY);
        }
    }

    private static String ok() {
        return I18n.get("wflib.spacemap.ok");
    }

    private static String orbit(SpaceMapModel.Sat sat) {
        MapEntry.Orbit o = sat.entry.orbit();
        String band = o.altitude() <= OrbitalConfig.LEO_ALTITUDE ? "leo"
                : o.altitude() <= OrbitalConfig.MEO_ALTITUDE ? "meo" : "heo";
        return I18n.get("wflib.spacemap.orbit." + band)
                + (o.parked() ? ", " + I18n.get("wflib.spacemap.parked") : "");
    }

    private static void bar(Canvas c, String key, int percent, int colour, float x, float y, float w) {
        c.text(I18n.get(key), x, y, Paint.LIGHT, false);
        float left = x + 34;
        float right = x + w - 28;
        c.fill(left, y, right, y + 7, SpaceMapModel.GREY);
        c.fill(left + 1, y + 1, right - 1, y + 6, Paint.PANEL);
        c.fill(left + 1, y + 1, left + 1 + (right - left - 2) * percent / 100f, y + 6, colour);
        Paint.right(c, percent + "%", x + w - 2, y, Paint.LIGHT);
    }

    private static void part(Canvas c, String name, String state, boolean fine, float x, float y, float w) {
        float stateW = c.width(state);
        Paint.text(c, name, x, y, w - stateW - 4, SpaceMapModel.GREY);
        Paint.right(c, state, x + w, y, fine ? SpaceMapModel.GREEN : SpaceMapModel.RED);
    }
}
