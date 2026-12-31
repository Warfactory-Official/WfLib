package com.wf.wflib.drone.client;

import com.wf.wflib.core.api.Ground;
import com.wf.gemrender.ui.Canvas;
import com.wf.wflib.drone.api.DroneTask;
import com.wf.wflib.map.api.Marker;
import com.wf.wflib.map.api.client.MapView;
import com.wf.wflib.map.api.client.WFMaps;
import com.wf.wflib.pda.api.client.PdaRenderer;
import com.wf.wflib.ui.api.Binder;
import com.wf.wflib.ui.api.EmbeddedScreen;
import com.wf.wflib.ui.api.UiEval;
import com.wf.wflib.ui.api.Widget;
import com.wf.wflib.ui.api.WidgetDef;
import com.wf.wflib.ui.api.input.Interactive;
import com.wf.wflib.ui.api.input.UiInput;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Drones app map: the installed map mod's fullscreen map, its toolbars cropped away. Click = place for the order,
 * drag / wheel = the map's own. Drones, routes and stops: map layers.
 */
final class DroneMapPane implements WidgetDef {
    /** Units hidden per side: the map mod's toolbars, top and bottom also its status lines. */
    private static final float CROP = 31;
    private static final float CROP_Y = 36;
    private static final int PLATE = 0xE0101214;
    private static final int ROUTE = 0xFFE9A94F;
    private static final int STATION = 0xFF6CC277;
    private static final float SNAP = 7;
    private static final float CLICK_SLOP = 3;
    private static final float INSET = 6;

    @Nullable
    private static EmbeddedScreen map;
    /** Of the picture on screen; null until its first frame. */
    @Nullable
    private static MapView view;

    private final float w;
    private final float h;

    DroneMapPane(float w, float h) {
        this.w = w;
        this.h = h;
    }

    /** Client tick. */
    void show(boolean wanted) {
        boolean open = map != null && map.open();
        if (wanted && !open && WFMaps.hasFullscreen()) {
            if (map == null) {
                map = new EmbeddedScreen();
            }
            size();
            WFMaps.plain(true);
            map.open(WFMaps::openFullscreen);
        } else if (!wanted && open) {
            WFMaps.plain(false);
            map.close();
            view = null;
        }
    }

    private void size() {
        int k = PdaRenderer.pixelsPerUnit();
        map.size(Math.round((w + 2 * CROP) * k), Math.round((h + 2 * CROP_Y) * k));
    }

    /** From the map's own draw. */
    static void shown(MapView current) {
        if (map != null && EmbeddedScreen.current() == map) {
            view = current;
        }
    }

    void zoom(int steps) {
        if (view != null) {
            map.pointer(map.guiWidth() / 2.0, map.guiHeight() / 2.0);
            map.scroll(steps);
        }
    }

    static void centre() {
        centre(Minecraft.getInstance().player.position());
    }

    static void centre(Vec3 at) {
        if (view != null) {
            WFMaps.centreOn(map.screen(), at.x, at.z);
        }
    }

    @Override
    public Widget create(Binder binder) {
        return new Node();
    }

    private final class Node extends Widget implements Interactive {
        private final float[] pointer = new float[2];
        private float pressX;
        private float pressY;
        private double lastX;
        private double lastY;
        private boolean moved;

        @Override
        public void measure(UiEval ev) {
            width = w;
            height = h;
        }

        /** Units per GUI px of the map. */
        private double unit() {
            return map.guiScale() * (w + 2.0 * CROP) / map.pixelWidth();
        }

        private double guiX(float local) {
            return (local + CROP) / unit();
        }

        private double guiY(float local) {
            return (local + CROP_Y) / unit();
        }

        private float sx(double worldX) {
            return (float) (view.toScreenX(worldX) * unit() - CROP);
        }

        private float sy(double worldZ) {
            return (float) (view.toScreenY(worldZ) * unit() - CROP_Y);
        }

        private double worldX(float local) {
            return (guiX(local) - view.toScreenX(0)) * view.blocksPerPixel();
        }

        private double worldZ(float local) {
            return (guiY(local) - view.toScreenY(0)) * view.blocksPerPixel();
        }

        @Override
        public void draw(UiEval ev, float x, float y, float bw, float bh) {
            if (map == null || !map.open()) {
                return;
            }
            size();
            Canvas canvas = ev.canvas;
            float u = CROP / (w + 2 * CROP);
            float v = CROP_Y / (h + 2 * CROP_Y);
            canvas.sprite(map.request(), x, y, x + w, y + h, u, 1 - v, 1 - u, v, 0xFFFFFFFF);
            UiInput input = ev.input;
            boolean over = false;
            if (input != null) {
                input.hit(x, y, x + w, y + h, this, null);
                over = input.hovered(this, null) && input.pointerLocal(pointer);
                if (over && !moved) {
                    map.pointer(guiX(pointer[0] - x), guiY(pointer[1] - y));
                }
            }
            if (view == null) {
                return;
            }
            canvas.pushClip(x, y, x + w, y + h);
            canvas.push().translate(x, y);
            marks(canvas);
            if (over) {
                String coords = Mth.floor(worldX(pointer[0] - x)) + "  " + Mth.floor(worldZ(pointer[1] - y));
                canvas.fill(3, h - 13, 9 + canvas.width(coords) * 0.8f, h - 3, PLATE);
                small(canvas, coords, 6, h - 11.5f, 0xFFFFFFFF);
            }
            canvas.pop();
            canvas.popClip();
        }

        private void marks(Canvas canvas) {
            Vec3 from = DronesApp.origin();
            Vec3 target = DronesApp.target();
            if (target != null) {
                Vec3 last = from;
                for (DroneTask task : DronesApp.queue()) {
                    last = task.at() != null ? task.at() : last;
                }
                leg(canvas, last, target, ROUTE);
                float tx = sx(target.x);
                float ty = sy(target.z);
                canvas.frame(tx - 7, ty - 7, tx + 7, ty + 7, 1.5f, 0xFFFFFFFF);
                tag(canvas, DronesApp.targetName() + ", " + DronesApp.distance((int) Math.sqrt(Ground.of(
                        Minecraft.getInstance().level).horizontalSq(from.x, from.z, target.x, target.z))), tx, ty + 9, 0xFFA4281D);
            }
            Vec3 station = DronesApp.stationAt();
            if (station != null) {
                float px = edge(sx(station.x), w);
                float py = edge(sy(station.z), h);
                canvas.fill(px - 4, py - 4, px + 4, py + 4, PLATE);
                canvas.frame(px - 4, py - 4, px + 4, py + 4, 1.5f, STATION);
                tag(canvas, "Station", px, py - 16, PLATE);
            }
        }

        private static float edge(float v, float size) {
            return Math.clamp(v, INSET, size - INSET);
        }

        private void leg(Canvas canvas, Vec3 a, Vec3 b, int colour) {
            Ground ground = Ground.of(Minecraft.getInstance().level);
            for (Ground.Leg leg : ground.legs(a, ground.seen(a, b))) {
                canvas.dashed(sx(leg.from().x), sy(leg.from().z), sx(leg.to().x), sy(leg.to().z), 1.5f, 4, 3, colour);
            }
        }

        private static void small(Canvas canvas, String text, float x, float y, int colour) {
            canvas.push().translate(x, y).scale(0.8f);
            canvas.text(text, 0, 0, colour, false);
            canvas.pop();
        }

        private static void centred(Canvas canvas, String text, float x, float y, int colour) {
            small(canvas, text, x - canvas.width(text) * 0.4f, y, colour);
        }

        /** Kept inside the picture. */
        private void tag(Canvas canvas, String text, float x, float y, int back) {
            float half = canvas.width(text) * 0.4f + 3;
            if (x < -half || x > w + half || y < -10 || y > h) {
                return;
            }
            float cx = Math.clamp(x, half + 1, Math.max(half + 1, w - half - 1));
            float ty = Math.min(y, h - 11);
            canvas.fill(cx - half, ty, cx + half, ty + 10, back);
            centred(canvas, text, cx, ty + 1.5f, 0xFFFFFFFF);
        }

        @Override
        public void press(Object item, float x, float y) {
            pressX = x;
            pressY = y;
            moved = false;
        }

        /** The map hears of a press only once it drags: a plain click is ours. */
        @Override
        public void drag(Object item, float x, float y) {
            if (map == null || Float.isNaN(x) || Float.isNaN(y)) {
                return;
            }
            if (!moved) {
                if (Math.hypot(x - pressX, y - pressY) <= CLICK_SLOP) {
                    return;
                }
                moved = true;
                lastX = guiX(pressX);
                lastY = guiY(pressY);
                map.pointer(lastX, lastY);
                map.press(0);
            }
            double gx = guiX(x);
            double gy = guiY(y);
            map.pointer(gx, gy);
            map.drag(0, gx - lastX, gy - lastY);
            lastX = gx;
            lastY = gy;
        }

        @Override
        public void release(Object item, float x, float y, boolean inside) {
            if (moved) {
                moved = false;
                map.release(0);
                return;
            }
            LocalPlayer player = Minecraft.getInstance().player;
            if (!inside || view == null || player == null) {
                return;
            }
            for (Marker marker : DronesApp.markers()) {
                Vec3 at = DronesApp.centre(marker);
                if (Math.hypot(sx(at.x) - x, sy(at.z) - y) < SNAP) {
                    DronesApp.pick(at, marker.label());
                    return;
                }
            }
            if (Math.hypot(sx(player.getX()) - x, sy(player.getZ()) - y) < SNAP) {
                DronesApp.pick(player.position(), "my position");
                return;
            }
            int bx = Mth.floor(worldX(x));
            int bz = Mth.floor(worldZ(y));
            Level level = player.level();
            double ground = level.hasChunk(bx >> 4, bz >> 4)
                    ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz) : player.getY();
            DronesApp.pick(Vec3.atBottomCenterOf(BlockPos.containing(bx, ground, bz)), null);
        }

        @Override
        public boolean wheel(Object item, float amount) {
            if (map != null) {
                map.scroll(amount);
            }
            return true;
        }
    }
}
