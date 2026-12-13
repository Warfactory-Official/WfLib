package com.wf.wflib.world.client.editor;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;

/**
 * Scrolling column of rows. Widgets are screen children (events) but drawn here under a scissor; rows outside the
 * viewport are hidden so they take no clicks.
 */
final class Panel {

    static final int ROW = 20;
    static final int GAP = 2;

    private record Placed(AbstractWidget w, int y) {}

    private record Text(String s, int x, int y, int color) {}

    final int x;
    final int w;
    int top;
    int bottom;
    double scroll;
    private int cursor;
    private final List<Placed> widgets = new ArrayList<>();
    private final List<Text> texts = new ArrayList<>();
    private final Font font = Minecraft.getInstance().font;

    Panel(int x, int w) {
        this.x = x;
        this.w = w;
    }

    List<AbstractWidget> widgets() {
        return widgets.stream().map(Placed::w).toList();
    }

    void clear() {
        widgets.clear();
        texts.clear();
        cursor = 0;
    }

    int inner() {
        return w - 8;
    }

    void heading(String s) {
        cursor += 4;
        texts.add(new Text("§6" + s.toUpperCase(Locale.ROOT), x + 4, cursor, 0xFFFFFFFF));
        cursor += 11;
    }

    /** Wrapped grey text. */
    void hint(String s) {
        text(s, 0xFF9A978F);
    }

    void text(String s, int color) {
        for (String line : s.split("\n")) {
            for (var part : font.split(Component.literal(line), inner())) {
                StringBuilder b = new StringBuilder();
                part.accept((i, style, cp) -> {
                    b.appendCodePoint(cp);
                    return true;
                });
                texts.add(new Text(b.toString(), x + 4, cursor, color));
                cursor += 10;
            }
        }
        cursor += 1;
    }

    /** Widgets laid left to right in fractions of the row; null => gap. */
    void row(AbstractWidget... ws) {
        int n = ws.length;
        int each = (inner() - GAP * (n - 1)) / n;
        int cx = x + 4;
        for (AbstractWidget wd : ws) {
            if (wd != null) {
                place(wd, cx, each);
            }
            cx += each + GAP;
        }
        cursor += ROW + GAP;
    }

    /** Label (fraction f of width) + widget. */
    void field(String label, AbstractWidget wd) {
        int lw = Math.min(96, inner() * 2 / 5);
        texts.add(new Text("§7" + label, x + 4, cursor + 6, 0xFFFFFFFF));
        place(wd, x + 4 + lw, inner() - lw);
        cursor += ROW + GAP;
    }

    /** Widgets at explicit widths (sum <= inner). */
    void cols(int[] widths, AbstractWidget... ws) {
        int cx = x + 4;
        for (int i = 0; i < ws.length; i++) {
            if (ws[i] != null) {
                place(ws[i], cx, widths[i]);
            }
            cx += widths[i] + GAP;
        }
        cursor += ROW + GAP;
    }

    /** Full-width widget of height h. */
    void tall(AbstractWidget wd, int h) {
        wd.setX(x + 4);
        wd.setWidth(inner());
        wd.setHeight(h);
        widgets.add(new Placed(wd, cursor));
        cursor += h + GAP;
    }

    void space(int h) {
        cursor += h;
    }

    private void place(AbstractWidget wd, int px, int width) {
        wd.setX(px);
        wd.setWidth(width);
        wd.setHeight(ROW - 2);
        if (wd instanceof EditBox e) {
            e.setWidth(width);
        }
        widgets.add(new Placed(wd, cursor));
    }

    int content() {
        return cursor;
    }

    void clampScroll() {
        scroll = Mth.clamp(scroll, 0, Math.max(0, cursor - (bottom - top) + 8));
    }

    boolean contains(double mx, double my) {
        return mx >= x && mx < x + w && my >= top && my < bottom;
    }

    /** Positions + visibility; call before input dispatch and render. */
    void layout() {
        clampScroll();
        for (Placed p : widgets) {
            int y = top + p.y - (int) scroll;
            p.w.setY(y);
            p.w.visible = y >= top && y + p.w.getHeight() <= bottom;
        }
    }

    void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
        layout();
        g.fill(x, top, x + w, bottom, 0xE0141618);
        g.fill(x + w - 1, top, x + w, bottom, 0xFF34363A);
        g.enableScissor(x, top, x + w, bottom);
        for (Text t : texts) {
            int y = top + t.y - (int) scroll;
            if (y > top - 10 && y < bottom) {
                g.drawString(font, t.s, t.x, y, t.color, false);
            }
        }
        for (Placed p : widgets) {
            if (p.w.visible) {
                p.w.render(g, mouseX, mouseY, pt);
            }
        }
        g.disableScissor();
        int view = bottom - top;
        if (cursor > view) {
            int bar = Math.max(12, view * view / cursor);
            int y = top + (int) ((view - bar) * scroll / Math.max(1, cursor - view + 8));
            g.fill(x + w - 3, y, x + w - 1, y + bar, 0xFF6B6860);
        }
    }

    // ---- widget factories ----

    static Button button(String label, Button.OnPress press) {
        return Button.builder(Component.literal(label), press).build();
    }

    /** On/off button whose label reads "label: on|off". */
    static Button toggle(String label, boolean on, Consumer<Boolean> set) {
        boolean[] v = { on };
        return Button.builder(onOff(label, on), x -> {
            v[0] = !v[0];
            x.setMessage(onOff(label, v[0]));
            set.accept(v[0]);
        }).build();
    }

    private static Component onOff(String label, boolean on) {
        return Component.literal((on ? "§e" : "") + (label.isEmpty() ? "" : label + ": ") + (on ? "on" : "off"));
    }

    /** Cycles options; shift-click backwards. */
    static Button cycle(String label, List<String> options, String current, Consumer<String> set) {
        int[] at = { Math.max(0, options.indexOf(current)) };
        String shown = options.isEmpty() ? "" : options.get(at[0]);
        return Button.builder(Component.literal(label.isEmpty() ? shown : label + ": " + shown), b -> {
            if (options.isEmpty()) {
                return;
            }
            at[0] = Math.floorMod(at[0] + (net.minecraft.client.gui.screens.Screen.hasShiftDown() ? -1 : 1),
                    options.size());
            String v = options.get(at[0]);
            b.setMessage(Component.literal(label.isEmpty() ? v : label + ": " + v));
            set.accept(v);
        }).build();
    }

    static EditBox edit(String value, String hint, Consumer<String> changed) {
        EditBox e = new EditBox(Minecraft.getInstance().font, 0, 0, 10, ROW - 2, Component.literal(hint));
        e.setMaxLength(4096);
        e.setValue(value);
        e.moveCursorToStart(false);
        if (!hint.isEmpty()) {
            e.setHint(Component.literal("§8" + hint));
        }
        e.setResponder(changed);
        return e;
    }

    /** Number box: invalid text ignored, "" => unset. */
    static EditBox number(double value, boolean unset, String hint, Consumer<Double> changed) {
        return edit(unset ? "" : fmt(value), hint, s -> {
            if (s.isBlank()) {
                changed.accept(null);
                return;
            }
            try {
                changed.accept(Double.parseDouble(s.trim()));
            } catch (NumberFormatException ignored) {
            }
        });
    }

    static EditBox integer(long value, Consumer<Long> changed) {
        return edit(Long.toString(value), "", s -> {
            try {
                changed.accept(Long.parseLong(s.trim()));
            } catch (NumberFormatException ignored) {
            }
        });
    }

    static String fmt(double v) {
        return v == Math.rint(v) && Math.abs(v) < 1e15 ? Long.toString((long) v) : Double.toString(v);
    }

    /** Linear slider over [lo, hi] snapped to step; label "name value". */
    static AbstractSliderButton slider(String name, double lo, double hi, double step, double value, boolean integer,
            DoubleConsumer set) {
        return new AbstractSliderButton(0, 0, 10, ROW - 2, Component.empty(),
                Mth.clamp((value - lo) / (hi - lo), 0, 1)) {
            {
                updateMessage();
            }

            double v() {
                double raw = lo + this.value * (hi - lo);
                double s = Math.round(raw / step) * step;
                return integer ? Math.round(s) : Math.round(s * 1e6) / 1e6;
            }

            @Override
            protected void updateMessage() {
                double v = v();
                setMessage(Component.literal(name + "  " + (integer ? String.format(Locale.ROOT, "%,d", (long) v)
                        : String.format(Locale.ROOT, "%.3g", v))));
            }

            @Override
            protected void applyValue() {
                set.accept(v());
            }
        };
    }
}
