package com.wf.wflib.orbital.spacemap.client;

import com.wf.gemrender.ui.Canvas;
import com.wf.wflib.orbital.OrbitalConfig;
import com.wf.wflib.orbital.spacemap.MapEntry;
import com.wf.wflib.orbital.spacemap.SpaceMapOrderPacket;
import net.minecraft.client.resources.language.I18n;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

final class OrderPane implements SpaceMapView.Pane {
    private static final int COLUMNS = 3;
    private static final float ROW = 13;
    private static final long CONFIRM_MILLIS = 3000;
    private static final int GO = 0xFF009000;
    private static final int STOP = 0xFFC80000;

    private final SpaceMapModel model;
    private final Consumer<String> prefill;
    private SpaceMapView.Press armed;
    private long armedAt;

    OrderPane(SpaceMapModel model, Consumer<String> prefill) {
        this.model = model;
        this.prefill = prefill;
    }

    float draw(SpaceMapView.Frame f, float x, float y, float w) {
        Canvas c = f.canvas();
        SpaceMapModel.Sat sat = model.selected();
        String target = model.target == null ? I18n.get("wflib.spacemap.no_target")
                : I18n.get("wflib.spacemap.target", (int) model.target[0], (int) model.target[1]);
        float targetW = c.width(target);
        Paint.right(c, target, x + w, y + 2, Paint.INK);
        Paint.text(c, sat != null && sat.alive() ? I18n.get("wflib.spacemap.orders_for", sat.name())
                : I18n.get("wflib.spacemap.orders"), x, y + 2, w - targetW - 6, Paint.INK);

        List<MapEntry.Verb> actions = new ArrayList<>();
        if (sat != null && sat.alive()) {
            for (MapEntry.Verb verb : sat.entry.verbs()) {
                if (!verb.pure()) {
                    actions.add(verb);
                }
            }
        }
        actions.sort(Comparator.comparingInt(verb -> rank(verb.name())));
        float cell = (w - (COLUMNS - 1) * 2) / COLUMNS;
        MapEntry.Verb hovered = null;
        for (int i = 0; i < actions.size(); i++) {
            MapEntry.Verb verb = actions.get(i);
            SpaceMapView.Press press = new SpaceMapView.Press(verb.name(), sat.key);
            boolean confirm = press.equals(armed) && System.currentTimeMillis() - armedAt < CONFIRM_MILLIS;
            boolean enabled = model.linked && (!verb.aimed() || model.target != null)
                    && (!verb.name().equals("unpark") || sat.entry.orbit().parked());
            int fill = confirm || verb.name().equals("deorbit") ? STOP
                    : verb.name().equals("park") || verb.name().equals("fire") ? GO : 0;
            String label = confirm ? I18n.get("wflib.spacemap.confirm") : label(verb.name());
            if (SpaceMapView.button(f, this, press, label, x + (i % COLUMNS) * (cell + 2),
                    y + 11 + (i / COLUMNS) * (ROW + 2), cell, ROW, enabled, fill,
                    fill != 0 ? Paint.LIGHT : Paint.INK)) {
                hovered = verb;
            }
        }
        int buttonRows = (actions.size() + COLUMNS - 1) / COLUMNS;
        float hintY = y + 11 + buttonRows * (ROW + 2);
        if (sat == null || !sat.alive()) {
            Paint.text(c, I18n.get("wflib.spacemap.no_orders"), x, y + 12, w, Paint.SHADE);
            return 21;
        }
        Paint.text(c, hint(sat, hovered, actions), x, hintY, w, Paint.INK);
        return hintY + 9 - y;
    }

    private static int rank(String verb) {
        return switch (verb) {
            case "park" -> 0;
            case "move" -> 1;
            case "unpark" -> 2;
            case "callsign" -> 4;
            case "deorbit" -> 5;
            default -> 3;
        };
    }

    static String label(String verb) {
        String key = "wflib.spacemap.verb." + verb;
        return I18n.exists(key) ? I18n.get(key) : verb.toUpperCase(Locale.ROOT);
    }

    private String hint(SpaceMapModel.Sat sat, MapEntry.Verb hovered, List<MapEntry.Verb> actions) {
        MapEntry.State s = sat.entry.state();
        if (hovered != null && !hovered.name().equals("park") && !hovered.name().equals("move")) {
            return hovered.describe();
        }
        if (hovered == null && model.target == null && actions.stream().anyMatch(MapEntry.Verb::aimed)) {
            return I18n.get("wflib.spacemap.need_target");
        }
        int cost = (int) Math.ceil(OrbitalConfig.MANOEUVRE_FUEL * 100 / s.fuelCapacity());
        if (hovered != null && hovered.name().equals("move")) {
            return I18n.get("wflib.spacemap.cost.move", cost);
        }
        if (s.fuel() < cost) {
            return I18n.get("wflib.spacemap.cost.short", cost);
        }
        double perMinute = OrbitalConfig.PARK_FUEL_PER_TICK * 1200 * 100 / s.fuelCapacity();
        return I18n.get("wflib.spacemap.cost.park", cost, (int) Math.round(perMinute),
                (int) ((s.fuel() - cost) / perMinute));
    }

    @Override
    public void release(Object item, float x, float y, boolean inside) {
        SpaceMapView.Press press = (SpaceMapView.Press) item;
        SpaceMapModel.Sat sat = model.selected();
        if (!inside || sat == null || !sat.alive() || !press.arg().equals(sat.key)) {
            return;
        }
        for (MapEntry.Verb verb : sat.entry.verbs()) {
            if (verb.name().equals(press.id())) {
                give(sat, verb, press);
            }
        }
    }

    private void give(SpaceMapModel.Sat sat, MapEntry.Verb verb, SpaceMapView.Press press) {
        if (verb.name().equals("deorbit") && !(press.equals(armed) && System.currentTimeMillis() - armedAt < CONFIRM_MILLIS)) {
            armed = press;
            armedAt = System.currentTimeMillis();
            return;
        }
        armed = null;
        List<String> args = new ArrayList<>();
        if (verb.aimed()) {
            args.add(Integer.toString((int) model.target[0]));
            args.add(Integer.toString((int) model.target[1]));
            if (verb.name().equals("move")) {
                args.add(Long.toString(Math.round(Math.toDegrees(sat.entry.orbit().heading()))));
            }
        }
        if (args.size() != verb.arity()) {
            StringBuilder line = new StringBuilder(sat.name()).append(' ').append(verb.name()).append(' ');
            args.forEach(arg -> line.append(arg).append(' '));
            prefill.accept(line.toString());
            return;
        }
        send(model, sat, verb.name(), args);
    }

    /** The one way an order leaves the screen, button or typed. */
    static void send(SpaceMapModel model, SpaceMapModel.Sat sat, String verb, List<String> args) {
        model.log(ConsolePane.stamp() + "  > " + sat.name() + " " + verb
                + (args.isEmpty() ? "" : " " + String.join(" ", args)), SpaceMapModel.TEXT);
        PacketDistributor.sendToServer(new SpaceMapOrderPacket(sat.key.id(), verb, args));
    }
}
