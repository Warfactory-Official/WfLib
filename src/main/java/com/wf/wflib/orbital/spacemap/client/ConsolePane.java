package com.wf.wflib.orbital.spacemap.client;

import com.wf.gemrender.ui.Canvas;
import com.wf.wflib.orbital.spacemap.ConsoleLine;
import com.wf.wflib.orbital.spacemap.MapEntry;
import com.wf.wflib.ui.api.Widget;
import com.wf.wflib.ui.api.input.TextLine;
import com.wf.wflib.ui.api.widget.TextField;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class ConsolePane implements SpaceMapView.Pane {
    private final SpaceMapModel model;
    final TextLine input = new TextLine(96, this::submit);
    private Widget field;
    private float fieldWidth;
    private final List<SpaceMapModel.Line> wrapped = new ArrayList<>();
    private SpaceMapModel.Line wrappedLast;
    private float wrappedWidth;
    private int wrappedRows;

    ConsolePane(SpaceMapModel model) {
        this.model = model;
    }

    static String stamp() {
        return SpaceMapView.clockOfDay(Minecraft.getInstance().level.getLevelData().getDayTime());
    }

    void prefill(String start) {
        input.set(start);
        input.focus();
    }

    void draw(SpaceMapView.Frame f, float x, float y, float w, float h) {
        Canvas c = f.canvas();
        Paint.panel(c, x, y, w, h);
        c.text(I18n.get("wflib.spacemap.console"), x + 4, y + 3, SpaceMapModel.CYAN, false);
        float fieldY = y + h - 15;
        int rows = (int) ((fieldY - y - 13) / 9);
        if (rows > 0) {
            wrap(c, w - 8, rows);
            for (int i = 0; i < wrapped.size(); i++) {
                SpaceMapModel.Line line = wrapped.get(i);
                Paint.text(c, line.text(), x + 4, y + 13 + i * 9, w - 8, line.colour());
            }
        }
        if (w - 4 != fieldWidth) {
            fieldWidth = w - 4;
            field = new TextField(input, "> ", fieldWidth, 13, Paint.PANEL, Paint.SHADE, SpaceMapModel.GREY,
                    SpaceMapModel.TEXT, SpaceMapModel.TEXT).create(null);
        }
        field.measure(f.ev());
        field.draw(f.ev(), x + 2, fieldY, fieldWidth, 13);
    }

    private void wrap(Canvas c, float width, int rows) {
        SpaceMapModel.Line last = model.log.isEmpty() ? null : model.log.getLast();
        if (last == wrappedLast && width == wrappedWidth && rows == wrappedRows) {
            return;
        }
        wrappedLast = last;
        wrappedWidth = width;
        wrappedRows = rows;
        wrapped.clear();
        for (int i = model.log.size() - 1; i >= 0 && wrapped.size() < rows; i--) {
            SpaceMapModel.Line line = model.log.get(i);
            List<SpaceMapModel.Line> parts = new ArrayList<>();
            String rest = line.text();
            while (c.width(rest) > width) {
                int end = 1;
                while (end < rest.length() && c.width(rest, 0, end + 1) <= width) {
                    end++;
                }
                int space = rest.lastIndexOf(' ', end);
                int cut = space > end / 2 ? space : end;
                parts.add(new SpaceMapModel.Line(rest.substring(0, cut), line.colour()));
                rest = "  " + rest.substring(cut).strip();
            }
            parts.add(new SpaceMapModel.Line(rest, line.colour()));
            wrapped.addAll(0, parts);
        }
        while (wrapped.size() > rows) {
            wrapped.removeFirst();
        }
    }

    private void submit(String line) {
        List<SpaceMapModel.Sat> own = model.ownSats();
        List<String> names = own.stream().map(SpaceMapModel.Sat::name).toList();
        ConsoleLine.Order order = ConsoleLine.parse(line, names);
        if (order == null) {
            return;
        }
        switch (order.verb()) {
            case "help" -> help();
            case "clear" -> model.log.clear();
            case "select" -> {
                int i = order.args().length == 1 ? ConsoleLine.index(order.args()[0], names) : -1;
                if (i < 0) {
                    say("wflib.spacemap.err.no_sat", SpaceMapModel.RED);
                } else {
                    model.selected = own.get(i).key;
                }
            }
            default -> {
                SpaceMapModel.Sat sat = order.index() < 0 ? model.selected() : own.get(order.index());
                if (sat == null || !sat.own()) {
                    say("wflib.spacemap.err.no_sat", SpaceMapModel.RED);
                } else {
                    OrderPane.send(model, sat, order.verb(), Arrays.asList(order.args()));
                }
            }
        }
    }

    private void say(String key, int colour) {
        model.log(I18n.get(key), colour);
    }

    private void help() {
        say("wflib.spacemap.help", SpaceMapModel.GREY);
        SpaceMapModel.Sat sat = model.selected();
        if (sat == null || !sat.own()) {
            return;
        }
        for (MapEntry.Verb v : sat.entry.verbs()) {
            model.log((v.pure() ? "? " : "! ") + v.name() + " /" + v.arity() + "  " + v.describe(),
                    SpaceMapModel.GREY);
        }
    }
}
