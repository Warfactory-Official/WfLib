package com.wf.wflib.tutorial.client;

import com.wf.gemrender.ui.Canvas;
import com.wf.wflib.pda.api.client.PdaThemeState.Token;
import com.wf.wflib.tutorial.Playback;
import com.wf.wflib.tutorial.Script;
import com.wf.wflib.tutorial.api.Tutorials;
import com.wf.wflib.ui.api.UiEval;
import com.wf.wflib.ui.api.input.Interactive;
import com.wf.wflib.ui.api.input.UiInput;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** Video player over a {@link TutorialSession}: picture, captions, seek bar with step marks, buttons. */
final class PlayerView {
    private static final float SEEK = 4;
    private static final float BUTTON = 14;
    private static final float ORBIT = 0.6f;
    private static final float DRAG_START = 3;
    private static final float FADE = 5;
    private static final float ROW = 13;
    private static final float LIST = 120;
    private static final float[] POINT = new float[2];
    private static final float[] OTHER = new float[2];

    private record StepRow(TutorialSession session, int index) {
    }

    private record Click(java.util.function.Consumer<TutorialSession> action) implements Interactive {
        @Override
        public void release(Object item, float x, float y, boolean inside) {
            if (inside) {
                action.accept((TutorialSession) item);
            }
        }
    }

    /** Click = play / pause, drag = orbit, wheel = zoom in full screen only (an article scrolls). */
    private static final class Picture implements Interactive {
        private final boolean zooms;
        private float x;
        private float y;
        private boolean dragging;

        Picture(boolean zooms) {
            this.zooms = zooms;
        }

        @Override
        public boolean feedback() {
            return false;
        }

        @Override
        public void press(Object item, float px, float py) {
            x = px;
            y = py;
            dragging = false;
        }

        @Override
        public void drag(Object item, float px, float py) {
            dragging |= Math.hypot(px - x, py - y) > DRAG_START;
            if (dragging) {
                ((TutorialSession) item).playback.orbit((x - px) * ORBIT, (py - y) * ORBIT);
                x = px;
                y = py;
            }
        }

        @Override
        public void release(Object item, float px, float py, boolean inside) {
            if (inside && !dragging) {
                ((TutorialSession) item).toggle();
            }
        }

        @Override
        public boolean wheel(Object item, float amount) {
            if (zooms) {
                ((TutorialSession) item).playback.zoomBy((float) Math.pow(1.15, amount));
            }
            return zooms;
        }
    }

    private static final class Seek implements Interactive {
        private float width = 1;

        @Override
        public void press(Object item, float x, float y) {
            Playback p = ((TutorialSession) item).playback;
            p.scrub(true);
            p.seek(x / width * p.script().length());
        }

        @Override
        public void drag(Object item, float x, float y) {
            Playback p = ((TutorialSession) item).playback;
            p.seek(x / width * p.script().length());
        }

        @Override
        public void release(Object item, float x, float y, boolean inside) {
            ((TutorialSession) item).playback.scrub(false);
        }
    }

    private static final Interactive PICTURE = new Picture(false);
    private static final Interactive PICTURE_FULL = new Picture(true);
    private static final Seek SEEK_BAR = new Seek();
    private static final Interactive PLAY = new Click(TutorialSession::toggle);
    private static final Interactive PREVIOUS = new Click(s -> s.playback.step(-1));
    private static final Interactive NEXT = new Click(s -> s.playback.step(1));
    private static final Interactive SPEED = new Click(s -> s.playback.nextSpeed());
    private static final Interactive RECENTRE = new Click(s -> s.playback.recentre());
    private static final Interactive PIP = new Click(TutorialPip::toggle);
    private static final Interactive FULL = new Click(TutorialScreen::toggle);
    private static final Interactive STEP = new Interactive() {
        @Override
        public void release(Object item, float x, float y, boolean inside) {
            if (inside) {
                StepRow row = (StepRow) item;
                Playback p = row.session.playback;
                p.seek(p.script().steps().get(row.index).start());
            }
        }
    };

    private PlayerView() {
    }

    /** {@code w x (w / ASPECT + CONTROLS)} at {@code (x, y)}. {@code list}: step list over the picture. */
    static void draw(UiEval ev, TutorialSession session, float x, float y, float w, boolean full, boolean list) {
        Canvas canvas = ev.canvas;
        UiInput input = ev.input;
        float h = w / Tutorials.ASPECT;
        int texture = session.request(Math.round(w * canvas.pixelsPerUnit()));
        canvas.fill(x, y, x + w, y + h, Token.FIELD.argb() | 0xFF000000);
        if (texture != 0) {
            canvas.sprite(texture, x, y, x + w, y + h, 0, 1, 1, 0, 0xFFFFFFFF);
        }
        if (input != null) {
            input.hit(x, y, x + w, y + h, full ? PICTURE_FULL : PICTURE, session);
        }
        Playback p = session.playback;
        if (texture == 0) {
            canvas.textCentred("NO WORLD LOADED", x + w / 2, y + h / 2 - 4, Token.DIM.argb(), false);
        } else if (p.started()) {
            canvas.pushClip(x, y, x + w, y + h);
            overlay(canvas, session, x, y, w, h, true);
            canvas.popClip();
        } else {
            poster(canvas, p.script(), x, y, w, h);
        }
        if (list) {
            steps(ev, session, x + w - LIST - 4, y + 4, h - 8);
        }
        controls(ev, session, x, y + h, w, full);
        canvas.frame(x, y, x + w, y + h + Tutorials.CONTROLS, 1, Token.EDGE.argb());
    }

    private static void poster(Canvas canvas, Script script, float x, float y, float w, float h) {
        canvas.fill(x, y, x + w, y + h, 0x70000000);
        float cx = x + w / 2, cy = y + h / 2;
        canvas.disc(cx, cy, 15, 0xC0000000);
        canvas.ring(cx, cy, 15, 1.5f, Token.ACCENT.argb());
        canvas.triangle(cx - 4, cy - 7, cx - 4, cy + 7, cx + 8, cy, Token.ACCENT.argb());
        canvas.gradient(x, y + h - 30, x + w, y + h, 0, 0xC0000000);
        canvas.text(text(script.title()), x + 6, y + h - 12, Token.TEXT.argb(), false);
        canvas.textRight(script.steps().size() + " steps", x + w - 6, y + h - 12, Token.DIM.argb(), false);
    }

    /** Picture, captions and progress only. */
    static void mini(Canvas canvas, TutorialSession session, float x, float y, float w) {
        float h = w / Tutorials.ASPECT;
        int texture = session.request(Math.round(w * canvas.pixelsPerUnit()));
        canvas.fill(x - 1, y - 1, x + w + 1, y + h + 3, Token.EDGE.argb());
        canvas.fill(x, y, x + w, y + h + 2, Token.FIELD.argb() | 0xFF000000);
        if (texture != 0) {
            canvas.sprite(texture, x, y, x + w, y + h, 0, 1, 1, 0, 0xFFFFFFFF);
        }
        canvas.pushClip(x, y, x + w, y + h);
        overlay(canvas, session, x, y, w, h, false);
        canvas.popClip();
        Playback p = session.playback;
        canvas.fill(x, y + h, x + w * (float) (p.time() / p.script().length()), y + h + 2, Token.ACCENT.argb());
    }

    /** {@code callouts}: captions beside their point, else all as subtitles. */
    private static void overlay(Canvas canvas, TutorialSession session, float x, float y, float w, float h,
                                boolean callouts) {
        Script script = session.playback.script();
        double time = session.playback.time();
        for (Script.Outline o : script.outlines()) {
            float alpha = alpha(time, o.start(), o.end());
            if (alpha > 0) {
                box(canvas, session, o, x, y, w, h, fade(0xFF000000 | o.rgb(), alpha));
            }
        }
        for (Script.Line l : script.lines()) {
            float alpha = alpha(time, l.start(), l.end());
            if (alpha > 0) {
                line(canvas, session, l, (float) Math.min(1, (time - l.start()) / Script.SHOT), x, y, w, h,
                        fade(0xFF000000 | l.rgb(), alpha));
            }
        }
        float subtitle = y + h - 6;
        for (Script.Caption c : script.captions()) {
            float alpha = alpha(time, c.start(), c.end());
            if (alpha > 0) {
                subtitle = caption(canvas, session, c, callouts ? c.at() : null, x, y, w, h, subtitle, alpha);
            }
        }
    }

    /** @return bottom for the next subtitle */
    private static float caption(Canvas canvas, TutorialSession session, Script.Caption c, @Nullable Vector3f at,
                                 float x, float y, float w, float h, float bottom, float alpha) {
        String key = c.key() == null ? "" : (c.sneak() ? key("key.sneak") + " + " : "") + key(c.key());
        List<String> lines = wrap(canvas, text(c.text()), w * (at == null ? 0.8f : 0.38f));
        int line = canvas.lineHeight() + 1;
        float keyW = key.isEmpty() ? 0 : canvas.width(key) + 8;
        float textW = keyW;
        for (String s : lines) {
            textW = Math.max(textW, canvas.width(s));
        }
        float bw = textW + 10;
        float bh = lines.size() * line + (key.isEmpty() ? 0 : line + 5) + 7;
        float bx, by;
        if (at == null) {
            bx = x + (w - bw) / 2;
            by = bottom - bh;
            bottom = by - 3;
        } else {
            if (!session.camera.project(at.x, at.y, at.z, POINT)) {
                return bottom;
            }
            float px = x + POINT[0] * w, py = y + POINT[1] * h;
            boolean right = POINT[0] < 0.55f;
            bx = Math.clamp(right ? px + w * 0.07f : px - w * 0.07f - bw, x + 3, x + w - bw - 3);
            by = Math.clamp(py - bh - h * 0.05f, y + 3, y + h - bh - 3);
            float ex = Math.clamp(px, bx, bx + bw), ey = Math.clamp(py, by, by + bh);
            canvas.line(px, py, ex, ey, 1, fade(Token.ACCENT.argb(), alpha));
            canvas.disc(px, py, 2, fade(Token.ACCENT.argb(), alpha));
        }
        canvas.fill(bx, by, bx + bw, by + bh, fade(0xE0000000 | Token.PANEL.argb() & 0xFFFFFF, alpha));
        canvas.fill(bx, by, bx + 2, by + bh, fade(Token.ACCENT.argb(), alpha));
        float ty = by + 4;
        if (!key.isEmpty()) {
            canvas.fill(bx + 6, ty, bx + 6 + keyW, ty + line + 2, fade(Token.PRESS.argb(), alpha));
            canvas.frame(bx + 6, ty, bx + 6 + keyW, ty + line + 2, 1, fade(Token.HI.argb(), alpha));
            canvas.text(key, bx + 10, ty + 2, fade(Token.TEXT.argb(), alpha), false);
            ty += line + 5;
        }
        for (String s : lines) {
            canvas.text(s, bx + 6, ty, fade(Token.TEXT.argb(), alpha), false);
            ty += line;
        }
        return bottom;
    }

    private static void box(Canvas canvas, TutorialSession session, Script.Outline o, float x, float y, float w, float h,
                            int argb) {
        for (int corner = 0; corner < 8; corner++) {
            for (int axis = 1; axis < 8; axis <<= 1) {
                if ((corner & axis) == 0 && corner(session, o, corner, POINT) && corner(session, o, corner | axis, OTHER)) {
                    canvas.line(x + POINT[0] * w, y + POINT[1] * h, x + OTHER[0] * w, y + OTHER[1] * h, 1, argb);
                }
            }
        }
    }

    private static void line(Canvas canvas, TutorialSession session, Script.Line l, float reach, float x, float y, float w,
                             float h, int argb) {
        Vector3f tip = l.from().lerp(l.to(), reach, new Vector3f());
        if (session.camera.project(l.from().x, l.from().y, l.from().z, POINT)
                && session.camera.project(tip.x, tip.y, tip.z, OTHER)) {
            float tx = x + OTHER[0] * w, ty = y + OTHER[1] * h;
            canvas.line(x + POINT[0] * w, y + POINT[1] * h, tx, ty, 2, argb);
            canvas.disc(tx, ty, 2.5f, argb);
        }
    }

    private static boolean corner(TutorialSession session, Script.Outline o, int bits, float[] out) {
        return session.camera.project((bits & 1) == 0 ? o.from().x : o.to().x, (bits & 2) == 0 ? o.from().y : o.to().y,
                (bits & 4) == 0 ? o.from().z : o.to().z, out);
    }

    private static void controls(UiEval ev, TutorialSession session, float x, float y, float w, boolean full) {
        Canvas canvas = ev.canvas;
        Playback p = session.playback;
        Script script = p.script();
        canvas.fill(x, y, x + w, y + Tutorials.CONTROLS, Token.BAR.argb());
        canvas.fill(x, y, x + w, y + SEEK, Token.FIELD.argb());
        float done = (float) (p.time() / script.length()) * w;
        canvas.fill(x, y, x + done, y + SEEK, Token.ACCENT.argb());
        for (Script.Step s : script.steps()) {
            if (s.start() > 0) {
                float sx = x + w * s.start() / script.length();
                canvas.fill(sx - 0.5f, y, sx + 0.5f, y + SEEK, Token.TEXT.argb());
            }
        }
        if (p.started()) {
            canvas.disc(x + Math.clamp(done, 3, w - 3), y + SEEK / 2, 3, Token.TEXT.argb());
        }
        if (ev.input != null) {
            SEEK_BAR.width = w;
            ev.input.hit(x, y - 2, x + w, y + SEEK + 1, SEEK_BAR, session);
        }

        float by = y + SEEK + 1;
        int ink = Token.TEXT.argb();
        float bx = x + 2;
        button(ev, session, PREVIOUS, bx, by, BUTTON);
        canvas.fill(bx + 3, by + 4, bx + 4.5f, by + 10, ink);
        canvas.triangle(bx + 10, by + 4, bx + 10, by + 10, bx + 5, by + 7, ink);
        bx += BUTTON + 1;
        button(ev, session, PLAY, bx, by, BUTTON);
        if (p.playing()) {
            canvas.fill(bx + 4, by + 3.5f, bx + 6, by + 10.5f, ink);
            canvas.fill(bx + 8, by + 3.5f, bx + 10, by + 10.5f, ink);
        } else {
            canvas.triangle(bx + 4.5f, by + 3, bx + 4.5f, by + 11, bx + 11, by + 7, ink);
        }
        bx += BUTTON + 1;
        button(ev, session, NEXT, bx, by, BUTTON);
        canvas.triangle(bx + 4, by + 4, bx + 4, by + 10, bx + 9, by + 7, ink);
        canvas.fill(bx + 9.5f, by + 4, bx + 11, by + 10, ink);
        bx += BUTTON + 5;
        String clock = clock(p.time()) + " / " + clock(script.length());
        canvas.text(clock, bx, by + 3, Token.DIM.argb(), false);
        bx += canvas.width(clock) + 8;

        float right = x + w - 2 - BUTTON;
        button(ev, session, FULL, right, by, BUTTON);
        float in = full ? 5 : 3;
        canvas.frame(right + in, by + in, right + BUTTON - in, by + BUTTON - in, 1, ink);
        right -= BUTTON + 1;
        button(ev, session, PIP, right, by, BUTTON);
        canvas.frame(right + 2, by + 3, right + 12, by + 11, 1, ink);
        canvas.fill(right + 7, by + 7, right + 12, by + 11, TutorialPip.shows(session) ? Token.ACCENT.argb() : ink);
        right -= 25;
        button(ev, session, SPEED, right, by, 24);
        String speed = (p.speed() == (int) p.speed() ? String.valueOf((int) p.speed()) : String.valueOf(p.speed())) + "x";
        canvas.textCentred(speed, right + 12, by + 3, ink, false);
        if (p.moved()) {
            right -= BUTTON + 1;
            button(ev, session, RECENTRE, right, by, BUTTON);
            canvas.ring(right + 7, by + 7, 3.5f, 1, ink);
            canvas.disc(right + 7, by + 7, 1, ink);
        }
        int step = script.step(p.time());
        canvas.pushClip(bx, by, Math.max(bx, right - 4), by + BUTTON);
        canvas.text(step + 1 + "/" + script.steps().size() + "  " + text(script.steps().get(step).title()), bx, by + 3, ink, false);
        canvas.popClip();
    }

    private static void button(UiEval ev, TutorialSession session, Interactive owner, float x, float y, float w) {
        if (ev.input == null) {
            return;
        }
        ev.input.hit(x, y, x + w, y + BUTTON, owner, session);
        if (ev.input.hovered(owner, session)) {
            ev.canvas.fill(x, y, x + w, y + BUTTON, (ev.input.captured(owner, session) ? Token.PRESS : Token.HOVER).argb());
        }
    }

    private static void steps(UiEval ev, TutorialSession session, float x, float y, float h) {
        Canvas canvas = ev.canvas;
        List<Script.Step> steps = session.playback.script().steps();
        int playing = session.playback.started() ? session.playback.script().step(session.playback.time()) : -1;
        int rows = Math.min(steps.size(), (int) (h / ROW));
        int first = Math.clamp(playing - rows / 2, 0, steps.size() - rows);
        canvas.fill(x, y, x + LIST, y + rows * ROW, 0xC0000000 | Token.PANEL.argb() & 0xFFFFFF);
        canvas.pushClip(x, y, x + LIST, y + rows * ROW);
        for (int i = 0; i < rows; i++) {
            int index = first + i;
            StepRow row = new StepRow(session, index);
            float ry = y + i * ROW;
            if (ev.input != null) {
                ev.input.hit(x, ry, x + LIST, ry + ROW, STEP, row);
                if (ev.input.hovered(STEP, row)) {
                    canvas.fill(x, ry, x + LIST, ry + ROW, Token.HOVER.argb());
                }
            }
            if (index == playing) {
                canvas.fill(x, ry, x + 2, ry + ROW, Token.ACCENT.argb());
            }
            canvas.text(index + 1 + "  " + text(steps.get(index).title()), x + 6, ry + 3,
                    (index == playing ? Token.ACCENT : Token.TEXT).argb(), false);
        }
        canvas.popClip();
    }

    private static List<String> wrap(Canvas canvas, String text, float width) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            if (!line.isEmpty() && canvas.width(line + " " + word) > width) {
                out.add(line.toString());
                line.setLength(0);
            }
            line.append(line.isEmpty() ? "" : " ").append(word);
        }
        if (!line.isEmpty()) {
            out.add(line.toString());
        }
        return out;
    }

    private static float alpha(double time, int start, int end) {
        return (float) Math.clamp(Math.min(time - start, end - time) / FADE, 0, 1);
    }

    private static int fade(int argb, float alpha) {
        return Math.round((argb >>> 24) * alpha) << 24 | argb & 0xFFFFFF;
    }

    /** Translation of {@code s} if it is a key, else itself. */
    private static String text(String s) {
        return Language.getInstance().getOrDefault(s);
    }

    private static String key(String mapping) {
        return Component.keybind(mapping).getString();
    }

    private static String clock(double ticks) {
        int s = (int) (ticks / 20);
        return s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60;
    }
}
