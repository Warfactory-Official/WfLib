package com.wf.wflib.orbital.spacemap.client;

import com.wf.wflib.platform.world.Levels;
import com.wf.gemrender.ui.Canvas;
import com.wf.wflib.core.api.WFSystems;
import com.wf.wflib.orbital.OrbitalConfig;
import com.wf.wflib.orbital.api.SurveyTile;
import com.wf.wflib.orbital.api.client.SpaceMapGlobes;
import com.wf.wflib.orbital.api.client.SurveyCache;
import com.wf.wflib.orbital.spacemap.MapGeometry;
import com.wf.wflib.world.api.PlanetShape;
import com.wf.wflib.world.api.client.PlanetGlobe;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

final class MapPane implements SpaceMapView.Pane {
    private static final int UNIMAGED = 0xFF14241C;
    private static final int GRID = 0x30809AB0;
    private static final int SEA_TEXT = 0xFF9AA8A0;
    private static final double MIN_BPP = 1;
    private static final double MAX_BPP = 160;
    /** Blocks a unit past which survey tiles are under 6 units: not worth asking for. */
    private static final double TILE_BPP = 170;
    private static final float CLICK_SLOP = 3;
    private static final int MAX_OTHER_TRACKS = 12;

    private record Dot(SpaceMapModel.Sat sat, float x, float y) {
    }

    private record Box(float x0, float y0, float x1, float y1) {
        boolean overlaps(Box o) {
            return x0 < o.x1 && o.x0 < x1 && y0 < o.y1 && o.y0 < y1;
        }

        boolean inside(Box o) {
            return x0 >= o.x0 && x1 <= o.x1 && y0 >= o.y0 && y1 <= o.y1;
        }
    }

    private final SpaceMapModel model;
    private final List<Dot> dots = new ArrayList<>();
    private final List<Box> labels = new ArrayList<>();

    private double centreX;
    private double centreZ;
    private double bpp;
    private MapGeometry.Projection projection;
    private float pressX;
    private float pressY;
    private float lastX;
    private float lastY;
    private boolean panned;

    private boolean round;
    @Nullable
    private PlanetGlobe globe;
    @Nullable
    private PlanetGlobe.Land land;
    private Box area = new Box(0, 0, 0, 0);
    private float unit = 1;

    MapPane(SpaceMapModel model) {
        this.model = model;
    }

    void unit(float unit) {
        this.unit = unit;
    }

    void buttons(SpaceMapView.Frame f, SpaceMapView view, float width) {
        land = WFSystems.enabled("world") ? SpaceMapGlobes.land(Minecraft.getInstance().level) : null;
        if (land == null) {
            round = false;
            return;
        }
        SpaceMapView.button(f, this, new SpaceMapView.Press("flat", 0), I18n.get("wflib.spacemap.level.map"),
                width - 128, 1, 40, 11, true, round ? 0 : Paint.LIGHT, Paint.INK);
        SpaceMapView.button(f, this, new SpaceMapView.Press("globe", 0), I18n.get("wflib.spacemap.level.globe"),
                width - 86, 1, 46, 11, true, round ? Paint.LIGHT : 0, Paint.INK);
    }

    void draw(SpaceMapView.Frame f, float x, float y, float w, float h) {
        Canvas c = f.canvas();
        Paint.bevel(c, x, y, w, h, UNIMAGED, true);
        area = new Box(x + 1, y + 1, x + w - 1, y + h - 1);
        if (bpp == 0) {
            recentre();
            bpp = Math.clamp(2.3 * OrbitalConfig.contactRangeFor(OrbitalConfig.LEO_ALTITUDE) / Math.min(w, h),
                    MIN_BPP, MAX_BPP);
        }
        projection = new MapGeometry.Projection(centreX, centreZ, bpp, x, y, w, h);
        dots.clear();
        labels.clear();
        f.ev().input.hit(area.x0, area.y0, area.x1, area.y1, this, new SpaceMapView.Press("map", 0));
        c.pushClip(area.x0, area.y0, area.x1, area.y1);
        if (round) {
            globe(f);
        } else {
            flat(f);
        }
        c.popClip();

        String hint = I18n.get("wflib.spacemap.hint");
        c.fill(area.x0, area.y1 - 11, area.x1, area.y1, 0xB0000000);
        Paint.text(c, hint, area.x0 + 3, area.y1 - 9, w - 8, Paint.LIGHT);
        SpaceMapView.button(f, this, new SpaceMapView.Press("zoom", 0), "+", area.x1 - 17, area.y0 + 3, 14, 13,
                true, 0, Paint.INK);
        SpaceMapView.button(f, this, new SpaceMapView.Press("zoom", 1), "-", area.x1 - 17, area.y0 + 18, 14, 13,
                true, 0, Paint.INK);
        if (!round) {
            SpaceMapView.button(f, this, new SpaceMapView.Press("base", 0), I18n.get("wflib.spacemap.base"),
                    area.x1 - 31, area.y0 + 33, 28, 13, true, 0, Paint.INK);
        }
        if (!model.linked) {
            Paint.centred(c, I18n.get("wflib.spacemap.no_uplink"), x + w / 2, y + h / 2, w - 8, SpaceMapModel.RED);
        }
    }

    private void recentre() {
        LocalPlayer player = Minecraft.getInstance().player;
        centreX = model.root != null ? model.root.orbit().parkX() : player.getX();
        centreZ = model.root != null ? model.root.orbit().parkZ() : player.getZ();
    }

    private void flat(SpaceMapView.Frame f) {
        Canvas c = f.canvas();
        tiles(c);
        grid(c);
        circles(c);
        Vec3 from = Levels.vec(centreX, 0, centreZ);
        SpaceMapModel.Sat selected = model.selected();
        for (SpaceMapModel.Sat sat : model.sats.size() > MAX_OTHER_TRACKS ? List.<SpaceMapModel.Sat>of() : model.sats) {
            if (sat != selected && (sat.alive() || !sat.own())) {
                track(f, from, sat, 0, colour(sat) & 0x00FFFFFF | 0x30000000, 0);
            }
        }
        if (selected != null) {
            track(f, from, selected, 2, 0x70FFE000, 3);
            track(f, from, selected, 1, 0xB0FFE000, 6);
            track(f, from, selected, 0, SpaceMapModel.YELLOW, 0);
        }
        stations(f, from);
        for (SpaceMapModel.Sat sat : model.sats) {
            Vec3 at = f.ground().seen(from, sat.position(f.ground(), f.tick(), f.partial()));
            marker(c, sat, projection.screenX(at.x), projection.screenY(at.z), sat == selected);
        }
        if (model.target != null) {
            float sx = projection.screenX(model.target[0]);
            float sy = projection.screenY(model.target[1]);
            cross(c, sx, sy);
            labels.add(new Box(sx - 5, sy - 5, sx + 5, sy + 5));
        }
        labels(c, f, selected);
        targetName(c);
        if (selected != null) {
            nextPass(f, from, selected);
        }
    }

    private void tiles(Canvas c) {
        if (bpp > TILE_BPP || SurveyCache.net() != model.netId) {
            return;
        }
        int x1 = SurveyTile.tileOf(projection.worldX(area.x1));
        int z1 = SurveyTile.tileOf(projection.worldZ(area.y1));
        for (int tz = SurveyTile.tileOf(projection.worldZ(area.y0)); tz <= z1; tz++) {
            for (int tx = SurveyTile.tileOf(projection.worldX(area.x0)); tx <= x1; tx++) {
                SurveyCache.Held held = SurveyCache.tile(tx, tz, SurveyCache.Mode.TERRAIN);
                if (held == null || held.id() == null) {
                    continue;
                }
                double bx = (double) tx * SurveyTile.BLOCKS;
                double bz = (double) tz * SurveyTile.BLOCKS;
                c.sprite(held.id(), projection.screenX(bx), projection.screenY(bz),
                        projection.screenX(bx + SurveyTile.BLOCKS), projection.screenY(bz + SurveyTile.BLOCKS),
                        0, 0, 1, 1, 0xFFB0B0B0);
            }
        }
    }

    /** Lines every power of two kilometres, at least 40 units apart. */
    private void grid(Canvas c) {
        double step = SurveyTile.BLOCKS;
        while (step / bpp < 40) {
            step *= 2;
        }
        for (double gx = Math.floor(projection.worldX(area.x0) / step) * step; gx <= projection.worldX(area.x1);
             gx += step) {
            float sx = projection.screenX(gx);
            c.fill(sx, area.y0, sx + 0.5f, area.y1, GRID);
        }
        for (double gz = Math.floor(projection.worldZ(area.y0) / step) * step; gz <= projection.worldZ(area.y1);
             gz += step) {
            float sy = projection.screenY(gz);
            c.fill(area.x0, sy, area.x1, sy + 0.5f, GRID);
        }
    }

    private void circles(Canvas c) {
        double[] heights = {OrbitalConfig.LEO_ALTITUDE, OrbitalConfig.MEO_ALTITUDE, OrbitalConfig.HEO_ALTITUDE};
        String[] names = {"leo", "meo", "heo"};
        SpaceMapModel.Sat selected = model.selected();
        for (int i = 0; i < heights.length; i++) {
            if (i > 0 && (selected == null || !selected.own() || selected.entry.orbit().altitude() != heights[i])) {
                continue;
            }
            float r = (float) (OrbitalConfig.contactRangeFor(heights[i]) / bpp);
            for (int s = 0; s < model.stations.length; s += 2) {
                float sx = projection.screenX(model.stations[s]);
                float sy = projection.screenY(model.stations[s + 1]);
                c.ring(sx, sy, r, 1, 0xC000B050);
                if (s == 0) {
                    String label = I18n.get("wflib.spacemap.contact." + names[i]);
                    float lw = c.width(label);
                    place(c, label, sx - lw / 2, sy - r + 3, 0xFF30D070);
                }
            }
        }
    }

    private void track(SpaceMapView.Frame f, Vec3 from, SpaceMapModel.Sat sat, int ahead, int colour, float dash) {
        List<List<double[]>> tracks = sat.tracks(f.ground(), f.tick());
        if (tracks.isEmpty()) {
            return;
        }
        Canvas c = f.canvas();
        for (double[] run : tracks.get(ahead)) {
            float px = 0;
            float py = 0;
            for (int i = 0; i < run.length; i += 2) {
                Vec3 at = f.ground().flat() ? null : f.ground().seen(from, Levels.vec(run[i], 0, run[i + 1]));
                float sx = projection.screenX(at == null ? run[i] : at.x);
                float sy = projection.screenY(at == null ? run[i + 1] : at.z);
                if (i > 0 && Math.max(px, sx) >= area.x0 && Math.min(px, sx) <= area.x1
                        && Math.max(py, sy) >= area.y0 && Math.min(py, sy) <= area.y1) {
                    if (dash > 0) {
                        dashed(c, px, py, sx, sy, dash, colour);
                    } else {
                        c.line(px, py, sx, sy, 1, colour);
                    }
                }
                px = sx;
                py = sy;
            }
        }
    }

    /** Clipped to the box first: a long segment would dash mostly off screen. */
    private void dashed(Canvas c, float ax, float ay, float bx, float by, float dash, int colour) {
        float dx = bx - ax;
        float dy = by - ay;
        float t0 = 0;
        float t1 = 1;
        float[] p = {-dx, dx, -dy, dy};
        float[] q = {ax - area.x0, area.x1 - ax, ay - area.y0, area.y1 - ay};
        for (int i = 0; i < 4; i++) {
            if (p[i] < 0) {
                t0 = Math.max(t0, q[i] / p[i]);
            } else if (p[i] > 0) {
                t1 = Math.min(t1, q[i] / p[i]);
            }
        }
        if (t0 < t1) {
            c.dashed(ax + dx * t0, ay + dy * t0, ax + dx * t1, ay + dy * t1, 1, dash, dash, colour);
        }
    }

    private void stations(SpaceMapView.Frame f, Vec3 from) {
        Canvas c = f.canvas();
        for (int s = 0; s < model.stations.length; s += 2) {
            Vec3 at = f.ground().seen(from, Levels.vec(model.stations[s], 0, model.stations[s + 1]));
            float sx = projection.screenX(at.x);
            float sy = projection.screenY(at.z);
            c.triangle(sx, sy - 5, sx + 4, sy + 3, sx - 4, sy + 3, SpaceMapModel.GREEN);
            String label = I18n.get("wflib.spacemap.station");
            place(c, label, sx - c.width(label) / 2, sy + 5, SpaceMapModel.GREEN);
        }
    }

    private int colour(SpaceMapModel.Sat sat) {
        if (!sat.own()) {
            return SpaceMapModel.RED;
        }
        if (!sat.alive()) {
            return SpaceMapModel.GREY;
        }
        if (!sat.entry.state().lost().isEmpty() || sat.entry.state().threatSecond() >= 0) {
            return SpaceMapModel.RED;
        }
        return sat.entry.state().contact() ? SpaceMapModel.GREEN : SpaceMapModel.CYAN;
    }

    private void marker(Canvas c, SpaceMapModel.Sat sat, float sx, float sy, boolean selected) {
        int colour = selected ? SpaceMapModel.YELLOW : colour(sat);
        c.fill(sx - 3, sy - 3, sx + 3, sy + 3, 0xC0000000);
        c.fill(sx - 6, sy - 1, sx + 6, sy + 1, colour);
        c.fill(sx - 2, sy - 2, sx + 2, sy + 2, colour);
        if (selected) {
            c.ring(sx, sy, 10, 1, colour);
        }
        labels.add(new Box(sx - 6, sy - 3, sx + 6, sy + 3));
        dots.add(new Dot(sat, sx, sy));
    }

    private void targetName(Canvas c) {
        if (model.target == null) {
            return;
        }
        String label = I18n.get("wflib.spacemap.target", (int) Math.floor(model.target[0]),
                (int) Math.floor(model.target[1]));
        place(c, label, projection.screenX(model.target[0]) - c.width(label) / 2,
                projection.screenY(model.target[1]) - 16, Paint.LIGHT);
    }

    private static void cross(Canvas c, float sx, float sy) {
        c.ring(sx, sy, 4.5f, 1, Paint.LIGHT);
        c.fill(sx - 8, sy - 0.5f, sx + 8, sy + 0.5f, Paint.LIGHT);
        c.fill(sx - 0.5f, sy - 8, sx + 0.5f, sy + 8, Paint.LIGHT);
    }

    private void labels(Canvas c, SpaceMapView.Frame f, @Nullable SpaceMapModel.Sat selected) {
        for (Dot dot : dots) {
            if (dot.sat == selected) {
                name(c, f, dot, SpaceMapModel.YELLOW);
            }
        }
        for (Dot dot : dots) {
            if (dot.sat != selected) {
                name(c, f, dot, colour(dot.sat));
            }
        }
    }

    private void name(Canvas c, SpaceMapView.Frame f, Dot dot, int colour) {
        if (dot.x < area.x0 || dot.x > area.x1 || dot.y < area.y0 || dot.y > area.y1) {
            return;
        }
        String name = dot.sat.name();
        float w = c.width(name);
        float gap = dot.sat.key.equals(model.selected) ? 12 : 8;
        float x;
        float y = dot.y - 4;
        if (place(c, name, x = dot.x + gap, y, colour) || place(c, name, x = dot.x - gap - w, y, colour)
                || place(c, name, x = dot.x - w / 2, y = dot.y - gap - 8, colour)
                || place(c, name, x, y = dot.y + gap, colour)) {
            place(c, model.state(dot.sat, f.ground(), f.tick()), x, y + 10, colour);
        }
    }

    private void nextPass(SpaceMapView.Frame f, Vec3 from, SpaceMapModel.Sat sat) {
        List<List<double[]>> tracks = sat.tracks(f.ground(), f.tick());
        if (tracks.isEmpty()) {
            return;
        }
        long pass = sat.elements.passAt(f.tick());
        double due = (pass + 1 - sat.elements.phase()) * sat.elements.periodTicks() + sat.elements.epoch();
        String label = I18n.get("wflib.spacemap.next_pass", SpaceMapModel.clock((long) due - f.tick()));
        float w = f.canvas().width(label);
        for (double[] run : tracks.get(1)) {
            for (int i = run.length - 2; i >= 0; i -= 2) {
                Vec3 at = f.ground().seen(from, Levels.vec(run[i], 0, run[i + 1]));
                if (place(f.canvas(), label, projection.screenX(at.x) - w / 2, projection.screenY(at.z) - 4,
                        SpaceMapModel.YELLOW)) {
                    return;
                }
            }
        }
    }

    private boolean place(Canvas c, String text, float x, float y, int colour) {
        x = (float) Math.floor(x);
        y = (float) Math.floor(y);
        Box box = new Box(x - 1, y - 1, x + c.width(text) + 1, y + 9);
        if (!box.inside(new Box(area.x0, area.y0, area.x1, area.y1 - 11))
                || box.overlaps(new Box(area.x1 - 33, area.y0, area.x1, area.y0 + 48))) {
            return false;
        }
        for (Box other : labels) {
            if (box.overlaps(other)) {
                return false;
            }
        }
        labels.add(box);
        c.fill(box.x0, box.y0, box.x1, box.y1, 0x90000000);
        c.text(text, x, y, colour, false);
        return true;
    }

    private void globe(SpaceMapView.Frame f) {
        Canvas c = f.canvas();
        if (globe == null) {
            globe = PlanetGlobe.Provider.create();
        }
        globe.show(land, "", null);
        globe.frame();
        c.suspend();
        var graphics = f.ev().graphics;
        graphics.pose().pushPose();
        graphics.pose().scale(1 / unit, 1 / unit, 1);
        globe.painter((int) (area.x0 * unit), (int) (area.y0 * unit), (int) (area.x1 * unit),
                (int) (area.y1 * unit)).paint(graphics);
        graphics.pose().popPose();
        c.resume();
        PlanetShape shape = land.planet();
        SpaceMapModel.Sat selected = model.selected();
        for (int s = 0; s < model.stations.length; s += 2) {
            float[] at = globe.place(shape.direction(model.stations[s], model.stations[s + 1]));
            if (at != null) {
                float sx = at[0] / unit;
                float sy = at[1] / unit;
                c.triangle(sx, sy - 5, sx + 4, sy + 3, sx - 4, sy + 3, SpaceMapModel.GREEN);
            }
        }
        for (SpaceMapModel.Sat sat : model.sats) {
            Vec3 pos = sat.position(f.ground(), f.tick(), f.partial());
            float[] at = globe.place(shape.direction(pos.x, pos.z));
            if (at != null) {
                marker(c, sat, at[0] / unit, at[1] / unit, sat == selected);
            }
        }
        if (model.target != null) {
            float[] at = globe.place(shape.direction(model.target[0], model.target[1]));
            if (at != null) {
                cross(c, at[0] / unit, at[1] / unit);
            }
        }
        labels(c, f, selected);
        if (globe.working()) {
            Paint.text(c, I18n.get("wflib.spacemap.drawing"), area.x0 + 4, area.y0 + 4, 120, SEA_TEXT);
        }
    }

    void close() {
        if (globe != null) {
            globe.close();
            globe = null;
        }
    }

    private void zoom(double factor, float sx, float sy) {
        if (round) {
            globe.zoom(factor < 1 ? 1 : -1);
            return;
        }
        double next = Math.clamp(bpp * factor, MIN_BPP, MAX_BPP);
        double[] centre = MapGeometry.zoomAt(projection, sx, sy, next);
        centreX = centre[0];
        centreZ = centre[1];
        bpp = next;
    }

    @Override
    public boolean feedback() {
        return false;
    }

    @Override
    public void press(Object item, float x, float y) {
        pressX = lastX = x;
        pressY = lastY = y;
        panned = false;
    }

    @Override
    public void drag(Object item, float x, float y) {
        if (!((SpaceMapView.Press) item).id().equals("map") || Float.isNaN(x)) {
            return;
        }
        panned |= Math.abs(x - pressX) + Math.abs(y - pressY) > CLICK_SLOP;
        if (panned) {
            if (round && globe != null) {
                globe.drag((x - lastX) * unit, (y - lastY) * unit);
            } else {
                centreX -= (x - lastX) * bpp;
                centreZ -= (y - lastY) * bpp;
            }
        }
        lastX = x;
        lastY = y;
    }

    @Override
    public void release(Object item, float x, float y, boolean inside) {
        SpaceMapView.Press press = (SpaceMapView.Press) item;
        if (!inside) {
            return;
        }
        switch (press.id()) {
            case "map" -> {
                if (!panned) {
                    click(area.x0 + x, area.y0 + y);
                }
            }
            case "zoom" -> zoom(press.arg().equals(0) ? 1 / 1.5 : 1.5, (area.x0 + area.x1) / 2,
                    (area.y0 + area.y1) / 2);
            case "base" -> recentre();
            case "flat" -> round = false;
            case "globe" -> round = true;
            default -> {
            }
        }
    }

    private void click(float sx, float sy) {
        Dot best = null;
        float bestSq = 100;
        for (Dot dot : dots) {
            float sq = (dot.x - sx) * (dot.x - sx) + (dot.y - sy) * (dot.y - sy);
            if (sq < bestSq) {
                bestSq = sq;
                best = dot;
            }
        }
        if (best != null) {
            SpaceMapView.select(model, best.sat);
        }
    }

    @Override
    public void secondary(Object item, float x, float y) {
        if (!((SpaceMapView.Press) item).id().equals("map")) {
            return;
        }
        float sx = area.x0 + x;
        float sy = area.y0 + y;
        if (!round) {
            model.target = new double[]{Math.floor(projection.worldX(sx)), Math.floor(projection.worldZ(sy))};
        } else if (globe != null) {
            double[] direction = globe.direction(sx * unit, sy * unit);
            if (direction != null) {
                double[] column = land.planet().column(direction);
                model.target = new double[]{Math.floor(column[0]), Math.floor(column[1])};
            }
        }
    }

    @Override
    public boolean wheel(Object item, float amount) {
        if (!((SpaceMapView.Press) item).id().equals("map")) {
            return false;
        }
        zoom(amount > 0 ? 1 / 1.25 : 1.25, wheelX, wheelY);
        return true;
    }

    private float wheelX;
    private float wheelY;

    void pointer(float x, float y) {
        wheelX = x;
        wheelY = y;
    }
}
