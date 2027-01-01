package com.wf.wflib.orbital.spacemap.client;

import com.wf.wflib.platform.world.Levels;
import com.wf.gemrender.ui.Canvas;
import com.wf.wflib.core.api.Ground;
import com.wf.wflib.ui.api.Binder;
import com.wf.wflib.ui.api.UiEval;
import com.wf.wflib.ui.api.Widget;
import com.wf.wflib.ui.api.WidgetDef;
import com.wf.wflib.ui.api.input.Interactive;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;

record SpaceMapView(SpaceMapModel model, MapPane map, ListPane list, DetailPane detail, OrderPane orders,
                    ConsolePane console) implements WidgetDef {

    record Frame(UiEval ev, Canvas canvas, Ground ground, long tick, float partial) {
    }

    record Press(String id, Object arg) {
    }

    interface Pane extends Interactive {
    }

    static boolean button(Frame f, Pane pane, Press press, String label, float x, float y, float w, float h,
                          boolean enabled, int fill, int ink) {
        boolean hovered = enabled && f.ev.input.hovered(pane, press);
        boolean down = enabled && f.ev.input.captured(pane, press) && hovered;
        int face = fill != 0 && enabled ? fill : down ? Paint.FACE_DOWN : hovered ? Paint.FACE_HOVER : Paint.FACE;
        Paint.bevel(f.canvas, x, y, w, h, face, down);
        Paint.centred(f.canvas, label, x + w / 2, y + (h - f.canvas.lineHeight()) / 2 + 1, w - 4,
                enabled ? ink : Paint.INK_OFF);
        if (enabled) {
            f.ev.input.hit(x, y, x + w, y + h, pane, press);
        }
        return hovered;
    }

    @Override
    public Widget create(Binder binder) {
        return new Widget() {
            @Override
            public void measure(UiEval ev) {
                width = ev.width;
                height = ev.height;
            }

            @Override
            public void draw(UiEval ev, float x, float y, float w, float h) {
                render(new Frame(ev, ev.canvas, Ground.of(Minecraft.getInstance().level),
                        Levels.time(Minecraft.getInstance().level), ev.partialTick), w, h);
            }
        };
    }

    private void render(Frame f, float w, float h) {
        Canvas c = f.canvas;
        c.fill(0, 0, w, h, Paint.FACE);
        c.fill(0, 0, w, 13, Paint.TITLE);
        String title = I18n.get(model.station ? "wflib.spacemap.title.station" : "wflib.spacemap.title.pda");
        c.text(title, 5, 3, Paint.LIGHT, false);
        long day = Minecraft.getInstance().level.getLevelData().getDayTime();
        Paint.right(c, clockOfDay(day), w - 5, 3, SpaceMapModel.YELLOW);
        map.buttons(f, this, w);

        float alarms = 13;
        float side = (float) Math.floor(Math.clamp(w * 0.47f, 232, 340));
        float mapW = w - side - 9;
        float top = 16;
        float bottom = h - alarms - 5;
        map.draw(f, 3, top, mapW, bottom - top);
        float sx = mapW + 6;
        float spare = bottom - top;
        int rows = (int) Math.clamp((spare - 236) / 10 + 4, 4, 10);
        float y = top;
        float listH = 14 + rows * 10;
        list.draw(f, sx, y, side, listH);
        y += listH + 2;
        detail.draw(f, sx, y, side, 58);
        y += 60;
        y += orders.draw(f, sx, y, side) + 2;
        console.draw(f, sx, y, side, bottom - y);
        list.alarms(f, 3, h - alarms - 2, w - 6, alarms);
    }

    static String clockOfDay(long dayTime) {
        long t = Math.floorMod(dayTime + 6000, 24000L);
        return String.format(java.util.Locale.ROOT, "%02d:%02d", t / 1000, t % 1000 * 60 / 1000);
    }

    static void select(SpaceMapModel model, SpaceMapModel.Sat sat) {
        model.selected = sat.key;
    }
}
