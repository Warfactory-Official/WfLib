package com.wf.wflib.flag.client;

import com.wf.gemrender.ui.Canvas;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.flag.FlagItem;
import com.wf.wflib.flag.api.FlagChoice;
import com.wf.wflib.flag.api.FlagContent;
import com.wf.wflib.flag.api.FlagDefaults;
import com.wf.wflib.flag.api.FlagImage;
import com.wf.wflib.flag.api.FlagSize;
import com.wf.wflib.flag.api.client.FlagImages;
import com.wf.wflib.flag.message.ServerFlagPicker;
import com.wf.wflib.pda.api.client.PdaThemeState;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.ui.api.Binder;
import com.wf.wflib.ui.api.Signals;
import com.wf.wflib.ui.api.Subject;
import com.wf.wflib.ui.api.Ui;
import com.wf.wflib.ui.api.UiContext;
import com.wf.wflib.ui.api.UiEval;
import com.wf.wflib.ui.api.UiLayout;
import com.wf.wflib.ui.api.UiScreen;
import com.wf.wflib.ui.api.Widget;
import com.wf.wflib.ui.api.WidgetDef;
import com.wf.wflib.ui.api.input.Interactive;
import com.wf.wflib.ui.api.input.TextBox;
import com.wf.wflib.ui.api.input.UiInput;
import com.wf.wflib.ui.api.theme.PdaTheme;
import com.wf.wflib.ui.api.widget.Box;
import com.wf.wflib.ui.api.widget.Point;
import com.wf.wflib.ui.api.widget.Text;
import com.wf.wflib.ui.api.widget.TextBoxField;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import static com.wf.wflib.ui.api.Ui.*;

/** Picture, size and hang for the held flag item; the own faction's flag comes first. */
public final class FlagScreen extends UiScreen {
    private static final float W = 372;
    private static final float H = 226;
    private static final float PAD = 8;
    private static final float LIST_W = 226;
    private static final float SIDE_X = PAD + LIST_W + 8;
    private static final float SIDE_W = W - SIDE_X - PAD;
    private static final float TOP = 22;

    private static FlagScreen current;
    private static final Subject<FlagScreen> SCREEN = Subject.register("flag_picker", FlagScreen.class, () -> current);
    private static final TextBox SEARCH = TextBox.text(48);

    static {
        Signals.bool(SCREEN, "none", s -> s.visible.isEmpty());
        Signals.bool(SCREEN, "ready", s -> s.selected != null);
        Signals.bool(SCREEN, "banner", s -> s.banner);
        Signals.num(SCREEN, "size", s -> s.size.ordinal());
        Signals.text(SCREEN, "name", 80, s -> s.selected == null ? "" : s.selected.name);
        SEARCH.onChange(text -> {
            if (current != null) {
                current.filter(text);
            }
        });
    }

    private final InteractionHand hand;
    private final List<Entry> all = new ArrayList<>();
    private final List<Entry> visible = new ArrayList<>();
    private Entry selected;
    private FlagSize size;
    private boolean banner;

    FlagScreen(InteractionHand hand, boolean painted, boolean locked, @Nullable ServerFlagPicker.Own own, ItemStack stack) {
        super(build(painted), UiContext.EMPTY, Component.translatable("screen.wflib.flag.title"), Options.DEFAULT);
        this.hand = hand;
        FlagChoice held = stack.get(FlagContent.FLAG_CHOICE.get());
        size = held == null ? FlagSize.MEDIUM : held.size();
        banner = !painted && held != null && held.banner();
        if (own != null) {
            String key = own.flag().isEmpty() ? "screen.wflib.flag.no_flag" : "screen.wflib.flag.faction";
            all.add(new Entry(new FlagImage.Faction(own.id()), own.flag(), Component.translatable(key, own.name()).getString(), ""));
        }
        (locked ? Stream.<ResourceLocation>empty() : ServedFlags.offered().stream())
                .map(id -> new Entry(new FlagImage.Resource(id), "", FlagItem.name(new FlagImage.Resource(id)).getString(),
                        id + " " + id.getPath().replace('_', ' ')))
                .sorted(Comparator.comparing((Entry e) -> !e.search.contains(FlagDefaults.CUSTOM))
                        .thenComparing(e -> e.search.contains("/")).thenComparing(e -> e.name, Collator.getInstance()))
                .forEach(all::add);
        if (held != null && (!locked || stack.has(FlagContent.TAKEN_FLAG.get())) && all.stream().noneMatch(e -> e.image.equals(held.image()))) {
            all.addFirst(new Entry(held.image(), stack.getOrDefault(FlagContent.FACTION_FLAG.get(), ""),
                    FlagItem.name(held.image()).getString(), ""));
        }
        FlagImage fallback = own != null && !own.flag().isEmpty() ? new FlagImage.Faction(own.id()) : FlagDefaults.PLAIN.image();
        selected = all.stream().filter(e -> held != null && e.image.equals(held.image())).findFirst()
                .or(() -> all.stream().filter(e -> e.image.equals(fallback)).findFirst())
                .orElse(null);
        current = this;
        SEARCH.set("");
        filter("");
    }

    @Override
    protected void init() {
        current = this;
        super.init();
    }

    @Override
    public void removed() {
        super.removed();
        if (current == this) {
            current = null;
        }
    }

    private void filter(String text) {
        String query = text.strip().toLowerCase(Locale.ROOT);
        visible.clear();
        for (Entry entry : all) {
            if (entry.search.contains(query)) {
                visible.add(entry);
            }
        }
    }

    private void confirm() {
        if (selected == null) {
            return;
        }
        FlagChoice choice = new FlagChoice(selected.image, size, banner);
        onClose();
        FlagHand.confirm(hand, choice);
    }

    private static String hex(int argb) {
        return String.format(Locale.ROOT, "#%08X", argb);
    }

    private static String tr(String key) {
        return Component.translatable(key).getString();
    }

    private static UiLayout build(boolean painted) {
        PdaTheme t = PdaThemeState.theme();
        String ink = hex(t.text());
        String dim = hex(t.dim());
        float third = (SIDE_W - 8) / 3;
        float half = (SIDE_W - 4) / 2;
        List<WidgetDef> parts = new ArrayList<>(List.of(
                at(f(PAD), "8", text(tr("screen.wflib.flag.title"), ink)),
                at(f(PAD), f(TOP), new TextBoxField(SEARCH, tr("screen.wflib.flag.search"), LIST_W, 16,
                        new TextBoxField.Colours(t.field(), t.edge(), t.text(), t.alert(), t.text(), t.dim(), t.select()))),
                at(f(PAD), f(TOP + 20), new Grid(LIST_W, H - TOP - 20 - PAD)),
                when("flag_picker.none", place(f(PAD + LIST_W / 2), f(TOP + 40), Point.TOP, text(tr("screen.wflib.flag.none"), dim))),
                at(f(SIDE_X), f(TOP), new Preview(SIDE_W, 70)),
                at(f(SIDE_X), f(TOP + 75), new Text("{flag_picker.name}", ink, false, "1", f(SIDE_W))),
                at(f(SIDE_X), f(TOP + 90), text(tr("screen.wflib.flag.size"), dim))));
        for (FlagSize size : FlagSize.values()) {
            parts.add(at(f(SIDE_X + size.ordinal() * (third + 4)), f(TOP + 101), pick(third, "flag_picker.size == " + size.ordinal(),
                    tr("flag_size.wflib." + size.getSerializedName()), () -> current.size = size)));
        }
        if (!painted) {
            parts.add(at(f(SIDE_X), f(TOP + 123), text(tr("screen.wflib.flag.hang"), dim)));
            parts.add(at(f(SIDE_X), f(TOP + 134), pick(half, "!flag_picker.banner", tr("screen.wflib.flag.pole"),
                    () -> current.banner = false)));
            parts.add(at(f(SIDE_X + half + 4), f(TOP + 134), pick(half, "flag_picker.banner", tr("screen.wflib.flag.banner"),
                    () -> current.banner = true)));
        }
        parts.add(at(f(SIDE_X), f(H - PAD - 20), button(SIDE_W, 20, hex(t.select()), hex(t.hover()), hex(t.accent()),
                i -> current.confirm(), text(tr("screen.wflib.flag.use"), ink))));
        WidgetDef panel = new Box(hex(t.panel()), hex(t.edge()), 1, 0, 0, 0, W, H, Point.TOP_LEFT,
                stack(parts.toArray(WidgetDef[]::new)));
        return Ui.layout(Ids.of(WFLib.MODID, "flag"), panel).absolute().withDesignSize(W, H);
    }

    private static String f(float v) {
        return Float.toString(v);
    }

    private static WidgetDef pick(float w, String on, String label, Runnable set) {
        PdaTheme t = PdaThemeState.theme();
        return button(w, 16, on + " ? " + hex(t.select()) + " : " + hex(t.back()), hex(t.hover()),
                on + " ? " + hex(t.accent()) + " : " + hex(t.edge()), i -> set.run(), text(label, hex(t.text())));
    }

    private static void picture(Canvas c, Entry entry, float x, float y, float w, float h) {
        float aspect = FlagImages.aspect(entry.image, entry.factionFlag);
        float width = Math.min(w, h * aspect);
        float height = width / aspect;
        float left = x + (w - width) / 2;
        float top = y + (h - height) / 2;
        c.sprite(FlagImages.texture(entry.image, entry.factionFlag), left, top, left + width, top + height, 0xFFFFFFFF);
    }

    private record Preview(float w, float h) implements WidgetDef {
        @Override
        public Widget create(Binder binder) {
            return new Widget() {
                @Override
                public void measure(UiEval ev) {
                    width = w;
                    height = h;
                }

                @Override
                public void draw(UiEval ev, float x, float y, float bw, float bh) {
                    PdaTheme t = PdaThemeState.theme();
                    ev.canvas.fill(x, y, x + width, y + height, t.back());
                    ev.canvas.frame(x, y, x + width, y + height, 1, t.edge());
                    if (current.selected != null) {
                        picture(ev.canvas, current.selected, x + 5, y + 5, width - 10, height - 10);
                    }
                }
            };
        }
    }

    /** 3:2 tiles, wheel-scrolled. */
    private record Grid(float w, float h) implements WidgetDef {
        private static final int COLUMNS = 5;
        private static final float GAP = 3;

        @Override
        public Widget create(Binder binder) {
            return new Node(w, h);
        }

        private static final class Node extends Widget implements Interactive {
            private final float w;
            private final float h;
            private float scroll;
            private float content;

            Node(float w, float h) {
                this.w = w;
                this.h = h;
            }

            @Override
            public void measure(UiEval ev) {
                width = w;
                height = h;
            }

            @Override
            public void draw(UiEval ev, float x, float y, float bw, float bh) {
                Canvas c = ev.canvas;
                PdaTheme t = PdaThemeState.theme();
                List<Entry> list = current.visible;
                float tileW = (width - 12 - GAP * (COLUMNS - 1)) / COLUMNS;
                float tileH = tileW * 2 / 3;
                int rows = (list.size() + COLUMNS - 1) / COLUMNS;
                content = rows * (tileH + GAP) - GAP + 8;
                scroll = Math.max(0, Math.min(scroll, content - height));
                c.fill(x, y, x + width, y + height, t.back());
                c.frame(x, y, x + width, y + height, 1, t.edge());
                UiInput input = ev.input;
                if (input != null) {
                    input.hit(x, y, x + width, y + height, this, null);
                    input.pushClip(x + 1, y + 1, x + width - 1, y + height - 1);
                }
                c.pushClip(x + 1, y + 1, x + width - 1, y + height - 1);
                for (int i = 0; i < list.size(); i++) {
                    float tx = x + 4 + (i % COLUMNS) * (tileW + GAP);
                    float ty = y + 4 + (i / COLUMNS) * (tileH + GAP) - scroll;
                    if (ty + tileH < y || ty > y + height) {
                        continue;
                    }
                    Entry entry = list.get(i);
                    boolean hover = false;
                    if (input != null) {
                        input.hit(tx, ty, tx + tileW, ty + tileH, entry, entry);
                        hover = input.hovered(entry, entry);
                    }
                    boolean on = entry == current.selected;
                    c.fill(tx, ty, tx + tileW, ty + tileH, on ? t.select() : hover ? t.hover() : t.panel());
                    picture(c, entry, tx + 3, ty + 3, tileW - 6, tileH - 6);
                    if (on || hover) {
                        c.frame(tx, ty, tx + tileW, ty + tileH, 1, on ? t.accent() : t.hi());
                    }
                }
                if (content > height) {
                    float thumb = Math.max(14, height * height / content);
                    float at = y + (height - thumb) * scroll / (content - height);
                    c.fill(x + width - 4, at, x + width - 1, at + thumb, t.edge());
                }
                c.popClip();
                if (input != null) {
                    input.popClip();
                }
            }

            @Override
            public boolean feedback() {
                return false;
            }

            @Override
            public boolean wheel(Object item, float amount) {
                float before = scroll;
                scroll = Math.max(0, Math.min(scroll - amount * 24, content - height));
                return scroll != before;
            }
        }
    }

    /** Hit owner per tile. */
    private static final class Entry implements Interactive {
        final FlagImage image;
        final String factionFlag;
        final String name;
        final String search;

        Entry(FlagImage image, String factionFlag, String name, String id) {
            this.image = image;
            this.factionFlag = factionFlag;
            this.name = name;
            this.search = (name + " " + id).toLowerCase(Locale.ROOT);
        }

        @Override
        public void release(Object item, float x, float y, boolean inside) {
            if (inside && current != null) {
                current.selected = this;
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1));
            }
        }
    }
}
