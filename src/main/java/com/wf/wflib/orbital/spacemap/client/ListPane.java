package com.wf.wflib.orbital.spacemap.client;

import com.wf.gemrender.ui.Canvas;
import com.wf.wflib.orbital.spacemap.MapEntry;
import net.minecraft.client.resources.language.I18n;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

final class ListPane implements SpaceMapView.Pane {
    private static final int LOW = 20;
    private static final int LAMP_OFF = 0xFF7E3A3A;
    private static final int LAMP_OFF_INK = 0xFFB89090;

    private final SpaceMapModel model;
    private int scroll;
    private int rows;

    ListPane(SpaceMapModel model) {
        this.model = model;
    }

    void draw(SpaceMapView.Frame f, float x, float y, float w, float h) {
        Canvas c = f.canvas();
        Paint.panel(c, x, y, w, h);
        c.text(I18n.get("wflib.spacemap.satellites"), x + 4, y + 3, SpaceMapModel.CYAN, false);
        rows = (int) ((h - 14) / 10);
        int count = model.sats.size();
        scroll = Math.clamp(scroll, 0, Math.max(0, count - rows));
        if (count > rows) {
            Paint.right(c, (scroll + 1) + "-" + (scroll + rows) + " / " + count, x + w - 4, y + 3,
                    SpaceMapModel.GREY);
        }
        f.ev().input.hit(x, y, x + w, y + h, this, new SpaceMapView.Press("list", 0));
        if (count == 0) {
            c.text(I18n.get("wflib.spacemap.none"), x + 4, y + 14, SpaceMapModel.GREY, false);
        }
        float nameW = w * 0.34f;
        float kindW = w * 0.2f;
        for (int i = 0; i < rows && scroll + i < count; i++) {
            SpaceMapModel.Sat sat = model.sats.get(scroll + i);
            float ry = y + 13 + i * 10;
            boolean selected = sat.key.equals(model.selected);
            SpaceMapView.Press press = new SpaceMapView.Press("row", sat.key);
            if (selected || f.ev().input.hovered(this, press)) {
                c.fill(x + 2, ry, x + w - 2, ry + 10, selected ? Paint.TITLE : 0xFF202038);
            }
            String state = model.state(sat, f.ground(), f.tick());
            int colour = selected ? SpaceMapModel.YELLOW : colour(sat);
            float stateW = w - nameW - kindW - 10;
            String fitted = Paint.fit(c, state, stateW);
            Paint.text(c, sat.name(), x + 5, ry + 1, nameW - 3, colour);
            Paint.text(c, sat.kind(), x + 5 + nameW, ry + 1, kindW - 3, colour);
            Paint.right(c, fitted, x + w - 5, ry + 1, colour);
            f.ev().input.hit(x + 2, ry, x + w - 2, ry + 10, this, press);
        }
    }

    private static int colour(SpaceMapModel.Sat sat) {
        if (!sat.own()) {
            return SpaceMapModel.RED;
        }
        MapEntry.State s = sat.entry.state();
        if (!s.alive() || !s.lost().isEmpty() || s.threatSecond() >= 0) {
            return SpaceMapModel.RED;
        }
        return s.contact() ? SpaceMapModel.GREEN : SpaceMapModel.CYAN;
    }

    void alarms(SpaceMapView.Frame f, float x, float y, float w, float h) {
        String[] names = {"fuel", "power", "part", "hunter", "jammed", "unknown"};
        float cell = (w - (names.length - 1) * 2) / names.length;
        for (int i = 0; i < names.length; i++) {
            SpaceMapModel.Sat hit = first(alarm(names[i]));
            SpaceMapView.button(f, this, new SpaceMapView.Press("alarm", names[i]),
                    I18n.get("wflib.spacemap.alarm." + names[i]), x + i * (cell + 2), y, cell, h, true,
                    hit == null ? LAMP_OFF : i == names.length - 1 ? SpaceMapModel.YELLOW : 0xFFC80000,
                    hit == null ? LAMP_OFF_INK : i == names.length - 1 ? Paint.INK : Paint.LIGHT);
        }
    }

    private static Predicate<SpaceMapModel.Sat> alarm(String name) {
        return switch (name) {
            case "fuel" -> s -> s.alive() && s.entry.state().fuel() <= LOW;
            case "power" -> s -> s.alive() && s.entry.state().power() <= LOW;
            case "part" -> s -> s.own() && (!s.entry.state().alive() || !s.entry.state().lost().isEmpty());
            case "hunter" -> s -> s.alive() && s.entry.state().threatSecond() >= 0;
            case "jammed" -> s -> s.alive() && s.entry.state().jammed();
            default -> s -> !s.own();
        };
    }

    @Nullable
    private SpaceMapModel.Sat first(Predicate<SpaceMapModel.Sat> test) {
        for (SpaceMapModel.Sat sat : model.sats) {
            if (test.test(sat)) {
                return sat;
            }
        }
        return null;
    }

    private void reveal(SpaceMapModel.Sat sat) {
        SpaceMapView.select(model, sat);
        int at = model.sats.indexOf(sat);
        scroll = Math.clamp(scroll, at - rows + 1, at);
    }

    @Override
    public void release(Object item, float x, float y, boolean inside) {
        SpaceMapView.Press press = (SpaceMapView.Press) item;
        if (!inside) {
            return;
        }
        if (press.id().equals("row")) {
            for (SpaceMapModel.Sat sat : model.sats) {
                if (sat.key.equals(press.arg())) {
                    SpaceMapView.select(model, sat);
                }
            }
        } else if (press.id().equals("alarm")) {
            SpaceMapModel.Sat sat = first(alarm((String) press.arg()));
            if (sat != null) {
                reveal(sat);
            }
        }
    }

    @Override
    public boolean wheel(Object item, float amount) {
        scroll -= (int) Math.signum(amount);
        return true;
    }
}
