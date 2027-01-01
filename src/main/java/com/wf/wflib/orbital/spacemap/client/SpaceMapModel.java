package com.wf.wflib.orbital.spacemap.client;

import com.wf.wflib.core.api.Ground;
import com.wf.wflib.orbital.OrbitalConfig;
import com.wf.wflib.orbital.api.OrbitElements;
import com.wf.wflib.orbital.spacemap.MapEntry;
import com.wf.wflib.orbital.spacemap.MapGeometry;
import com.wf.wflib.orbital.spacemap.SpaceMapUpdatePacket;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class SpaceMapModel {
    private static final int LOG_LINES = 60;
    private static final int TRACK_SAMPLES = 64;
    private static final int HORIZON = 24000;
    static final int TRACKS = 3;

    static final int TEXT = 0xFFFFFFFF;
    static final int CYAN = 0xFF00E5E5;
    static final int GREEN = 0xFF00E040;
    static final int YELLOW = 0xFFFFE000;
    static final int RED = 0xFFFF4A40;
    static final int GREY = 0xFF8A929A;

    record Line(String text, int colour) {
    }

    static final class Sat {
        final MapEntry.Key key;
        MapEntry entry;
        OrbitElements elements;
        private long trackPass = Long.MIN_VALUE;
        private List<List<double[]>> tracks;
        private long forecastAt = Long.MIN_VALUE;
        private String name;
        private String kind;
        private String state;
        private long stateAt = Long.MIN_VALUE;
        @Nullable
        private MapGeometry.Window forecast;

        private Sat(MapEntry.Key key) {
            this.key = key;
        }

        private void set(MapEntry next) {
            if (entry == null || !next.orbit().equals(entry.orbit())) {
                elements = MapGeometry.elements(next.orbit());
                trackPass = Long.MIN_VALUE;
                forecastAt = Long.MIN_VALUE;
            }
            entry = next;
            name = own() ? entry.info().name()
                    : I18n.get("wflib.spacemap.unknown", String.format(Locale.ROOT, "%06X", key.id()));
            String payload = entry.info().payload();
            String id = "wflib.spacemap.payload." + payload;
            kind = payload.isEmpty() ? "" : I18n.exists(id) ? I18n.get(id) : payload.toUpperCase(Locale.ROOT);
            stateAt = Long.MIN_VALUE;
        }

        boolean own() {
            return key.kind() == MapEntry.Kind.OWN;
        }

        boolean alive() {
            return own() && entry.state().alive();
        }

        String name() {
            return name;
        }

        String kind() {
            return kind;
        }

        Vec3 position(Ground ground, long tick, float partial) {
            return MapGeometry.position(ground, entry.orbit(), elements, tick, partial);
        }

        List<List<double[]>> tracks(Ground ground, long tick) {
            if (entry.orbit().parked()) {
                return List.of();
            }
            long pass = elements.passAt(tick);
            if (pass != trackPass) {
                trackPass = pass;
                tracks = new ArrayList<>(TRACKS);
                for (int i = 0; i < TRACKS; i++) {
                    tracks.add(MapGeometry.track(ground, elements, pass + i, TRACK_SAMPLES));
                }
            }
            return tracks;
        }
    }

    boolean linked = true;
    boolean station;
    long netId;
    final List<Sat> sats = new ArrayList<>();
    double[] stations = new double[0];
    @Nullable
    MapEntry root;
    @Nullable
    MapEntry.Key selected;
    @Nullable
    double[] target;
    final List<Line> log = new ArrayList<>();

    private final Map<MapEntry.Key, MapEntry> entries = new HashMap<>();
    private final Map<MapEntry.Key, Sat> byKey = new HashMap<>();

    void apply(SpaceMapUpdatePacket update, String stamp) {
        linked = update.linked();
        station = update.station();
        netId = update.netId();
        if (!update.delta().isEmpty()) {
            update.delta().applyTo(entries);
            rebuild();
        }
        for (SpaceMapUpdatePacket.Line line : update.lines()) {
            Sat sat = own(line.satId());
            String text = (sat == null ? "" : sat.name() + ": ") + line.text();
            log(stamp + "  " + text, line.text().startsWith("err") ? RED
                    : line.text().startsWith("queued") ? YELLOW : GREEN);
        }
    }

    private void rebuild() {
        sats.clear();
        byKey.keySet().retainAll(entries.keySet());
        List<double[]> roots = new ArrayList<>();
        root = null;
        entries.forEach((key, entry) -> {
            if (key.kind() == MapEntry.Kind.STATION) {
                roots.add(new double[]{entry.orbit().parkX(), entry.orbit().parkZ()});
                if (entry.info().root()) {
                    root = entry;
                }
                return;
            }
            Sat sat = byKey.computeIfAbsent(key, Sat::new);
            sat.set(entry);
            sats.add(sat);
        });
        sats.sort(Comparator.<Sat>comparingInt(s -> s.key.kind().ordinal()).thenComparingLong(s -> s.key.id()));
        stations = new double[roots.size() * 2];
        for (int i = 0; i < roots.size(); i++) {
            stations[i * 2] = roots.get(i)[0];
            stations[i * 2 + 1] = roots.get(i)[1];
        }
        if (selected() == null) {
            selected = sats.isEmpty() ? null : sats.getFirst().key;
        }
    }

    @Nullable
    Sat selected() {
        return selected == null ? null : byKey.get(selected);
    }

    @Nullable
    Sat own(long id) {
        return byKey.get(new MapEntry.Key(MapEntry.Kind.OWN, id));
    }

    List<Sat> ownSats() {
        int n = 0;
        while (n < sats.size() && sats.get(n).own()) {
            n++;
        }
        return sats.subList(0, n);
    }

    void log(String text, int colour) {
        log.add(new Line(text, colour));
        if (log.size() > LOG_LINES) {
            log.removeFirst();
        }
    }

    static double range(Sat sat) {
        double range = OrbitalConfig.contactRangeFor(sat.entry.orbit().altitude());
        return sat.own() && !sat.entry.state().dish() ? range * 0.1 : range;
    }

    @Nullable
    MapGeometry.Window forecast(Sat sat, Ground ground, long tick) {
        long second = tick / 20;
        if (second != sat.forecastAt) {
            sat.forecastAt = second;
            sat.forecast = MapGeometry.contact(ground, sat.entry.orbit(), sat.elements, stations, range(sat),
                    second * 20, HORIZON, 10);
        }
        return sat.forecast;
    }

    String state(Sat sat, Ground ground, long tick) {
        if (tick / 20 != sat.stateAt) {
            sat.stateAt = tick / 20;
            sat.state = describe(sat, ground, tick);
        }
        return sat.state;
    }

    private String describe(Sat sat, Ground ground, long tick) {
        if (sat.key.kind() == MapEntry.Kind.CATALOGUED) {
            return I18n.get("wflib.spacemap.seen", clock(tick - sat.entry.orbit().seen()));
        }
        if (!sat.own()) {
            return I18n.get("wflib.spacemap.in_view");
        }
        MapEntry.State s = sat.entry.state();
        if (!s.alive()) {
            return I18n.get("wflib.spacemap.lost");
        }
        if (s.threatSecond() >= 0) {
            return I18n.get("wflib.spacemap.hunter", clock(s.threatSecond() * 20 - tick));
        }
        if (!s.lost().isEmpty()) {
            return I18n.get("wflib.spacemap.part_lost", s.lost().getFirst().toUpperCase(java.util.Locale.ROOT));
        }
        if (s.jammed()) {
            return I18n.get("wflib.spacemap.jammed");
        }
        if (s.contact()) {
            return I18n.get(s.hops() > 0 ? "wflib.spacemap.via_relay" : "wflib.spacemap.in_contact");
        }
        MapGeometry.Window window = forecast(sat, ground, tick);
        return window == null || window.start() == 0 ? I18n.get("wflib.spacemap.no_contact")
                : I18n.get("wflib.spacemap.contact_in", clock(window.start()));
    }

    static String clock(long ticks) {
        long seconds = Math.max(0, ticks) / 20;
        return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }
}
