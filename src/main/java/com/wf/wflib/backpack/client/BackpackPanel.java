package com.wf.wflib.backpack.client;

import com.wf.gemrender.ui.SharpText;
import com.wf.wflib.backpack.api.BackpackItem;
import com.wf.wflib.backpack.BackpackPackets;
import com.wf.wflib.backpack.api.BackpackSpec;
import com.wf.wflib.backpack.api.Backpacks;
import com.wf.wflib.backpack.api.WornGear;
import com.wf.wflib.core.api.MenuSlots;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ContainerScreenEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Owner's worn gear left of the survival inventory (hidden under the recipe book) / creative inventory tab, top down
 * {@link #ORDER}; several shown => {@link #STACKED_ROWS} visible rows each (scroll for the rest).
 */
final class BackpackPanel {
    static final int PAD = 4;
    static final int HEAD = 14;
    static final int FOOT = 12;
    static final int WIDTH = PAD * 2 + BackpackGrid.WIDTH;
    static final int GAP = 2;
    private static final int ATTACHED = 8;
    static final int LOCK = 9;

    static final int SURFACE = 0xCC48494A;
    static final int HEADER = 0xD1313233;
    static final int FOOTER = 0xC73A3B3D;
    static final int OUTLINE = 0x33FFFFFF;
    static final int MUTED = 0xFF9DA0A4;
    static final int LOCKED = 0xFFE0B040;

    static final int STACKED_ROWS = 4;

    static final List<BackpackPanel> PANELS = Arrays.stream(WornGear.values()).map(BackpackPanel::new).toList();
    private static final List<WornGear> ORDER = List.of(WornGear.MASK, WornGear.CARRIER, WornGear.BACKPACK);

    private final WornGear gear;
    private final BackpackGrid grid = new BackpackGrid();

    private BackpackPanel(WornGear gear) {
        this.gear = gear;
    }

    static boolean shown(WornGear gear) {
        return PANELS.get(gear.ordinal()).shown();
    }

    private boolean shown() {
        Minecraft mc = Minecraft.getInstance();
        return host(mc.screen) != null && mc.player != null && gear.container(mc.player).slots() > 0;
    }

    @Nullable
    private static AbstractContainerScreen<?> host(@Nullable Screen screen) {
        if (screen instanceof InventoryScreen s && !s.getRecipeBookComponent().isVisible()
                || screen instanceof CreativeModeInventoryScreen c && c.isInventoryOpen()) {
            return (AbstractContainerScreen<?>) screen;
        }
        return null;
    }

    /** Panel host while shown, else null. */
    @Nullable
    private AbstractContainerScreen<?> shownOn(Screen screen) {
        return screen == Minecraft.getInstance().screen && shown() ? (AbstractContainerScreen<?>) screen : null;
    }

    /** Panel left, gui-relative: outside any button column attached to the gui's left edge. */
    private static int x0(AbstractContainerScreen<?> screen) {
        int left = screen.getGuiLeft();
        int edge = left;
        for (GuiEventListener child : screen.children()) {
            if (child instanceof AbstractWidget w && w.visible && w.getX() < left && w.getX() + w.getWidth() >= left - ATTACHED) {
                edge = Math.min(edge, w.getX());
            }
        }
        return edge - left - WIDTH - GAP;
    }

    private static boolean stacked() {
        return PANELS.stream().filter(BackpackPanel::shown).count() > 1;
    }

    private static int maxRows() {
        return stacked() ? STACKED_ROWS : BackpackGrid.MAX_ROWS;
    }

    /** Panel top, gui-relative: under the shown panels ahead in {@link #ORDER}. */
    private int y0() {
        int y = 0;
        for (WornGear g : ORDER.subList(0, ORDER.indexOf(gear))) {
            if (PANELS.get(g.ordinal()).shown()) {
                int slots = g.container(Minecraft.getInstance().player).slots();
                int rows = Math.min(maxRows(), (slots + BackpackGrid.COLS - 1) / BackpackGrid.COLS);
                y += HEAD + rows * BackpackGrid.SLOT + FOOT + GAP;
            }
        }
        return y;
    }

    static void background(ContainerScreenEvent.Render.Background e) {
        for (BackpackPanel p : PANELS) {
            AbstractContainerScreen<?> screen = p.shownOn(e.getContainerScreen());
            if (screen != null) {
                SharpText.begin();
                try {
                    p.draw(e, screen);
                } finally {
                    SharpText.end();
                }
            }
        }
    }

    private void draw(ContainerScreenEvent.Render.Background e, AbstractContainerScreen<?> screen) {
        Player player = Minecraft.getInstance().player;
        ItemStack worn = gear.source(player);
        BackpackSpec spec = gear.spec(worn);
        int size = spec.slots();
        int x0 = x0(screen);
        int y0 = y0();
        grid.layout(screen.getMenu().slots, MenuSlots.range(player, gear.slots).first(), size, x0 + PAD, y0 + HEAD, spec,
                maxRows());
        GuiGraphics g = e.getGuiGraphics();
        int ox = screen.getGuiLeft();
        int oy = screen.getGuiTop() + y0;
        int x = ox + x0;
        int h = HEAD + grid.height() + FOOT;
        g.fill(x, oy, x + WIDTH, oy + h, SURFACE);
        g.fill(x, oy, x + WIDTH, oy + HEAD, HEADER);
        g.fill(x, oy + h - FOOT, x + WIDTH, oy + h, FOOTER);
        outline(g, x, oy, WIDTH, h);
        Font font = Minecraft.getInstance().font;
        g.drawString(font, clip(font, worn.getHoverName(), WIDTH - PAD * 3 - LOCK), x + PAD, oy + 3,
                BackpackGrid.TEXT, false);
        lock(g, lockX(screen), oy + 2, Backpacks.locked(worn));
        grid.render(g, ox, screen.getGuiTop(), e.getMouseX(), e.getMouseY());
        String load = String.format(Locale.ROOT, "%d/%d", gear.used(worn), size)
                + (spec.maxLoadKg() > 0 ? String.format(Locale.ROOT, "  %.1f/%.0f kg", gear.loadKg(worn), spec.maxLoadKg())
                : String.format(Locale.ROOT, "  %.1f kg", gear.loadKg(worn)));
        g.drawString(font, load, x + PAD, oy + h - FOOT + 2, MUTED, false);
    }

    static void foreground(ScreenEvent.Render.Post e) {
        for (BackpackPanel p : PANELS) {
            AbstractContainerScreen<?> screen = p.shownOn(e.getScreen());
            if (screen == null) {
                continue;
            }
            Component tip = p.onLock(screen, e.getMouseX(), e.getMouseY())
                    ? Component.translatable(Backpacks.locked(p.gear.source(Minecraft.getInstance().player))
                    ? "wflib.backpack.lock.on" : "wflib.backpack.lock.off")
                    : p.grid.pouchTip(e.getMouseX() - screen.getGuiLeft(), e.getMouseY() - screen.getGuiTop());
            if (tip != null) {
                e.getGuiGraphics().renderTooltip(Minecraft.getInstance().font, tip, e.getMouseX(), e.getMouseY());
            }
        }
    }

    private int lockX(AbstractContainerScreen<?> screen) {
        return screen.getGuiLeft() + x0(screen) + WIDTH - PAD - LOCK;
    }

    private boolean onLock(AbstractContainerScreen<?> screen, double mx, double my) {
        int x = lockX(screen);
        int y = screen.getGuiTop() + y0() + 2;
        return mx >= x && mx < x + LOCK && my >= y && my < y + LOCK + 1;
    }

    static void scrolled(ScreenEvent.MouseScrolled.Pre e) {
        for (BackpackPanel p : PANELS) {
            AbstractContainerScreen<?> s = p.shownOn(e.getScreen());
            if (s != null && p.grid.scrolled(e.getMouseX() - s.getGuiLeft(),
                    e.getMouseY() - s.getGuiTop(), e.getScrollDeltaY(), Screen.hasShiftDown())) {
                e.setCanceled(true);
                return;
            }
        }
    }

    static void pressed(ScreenEvent.MouseButtonPressed.Pre e) {
        for (BackpackPanel p : PANELS) {
            AbstractContainerScreen<?> s = p.shownOn(e.getScreen());
            if (s == null || e.getButton() != 0) {
                continue;
            }
            if (p.onLock(s, e.getMouseX(), e.getMouseY())) {
                PacketDistributor.sendToServer(new BackpackPackets.Action(BackpackPackets.Action.Kind.TOGGLE_LOCK, p.gear));
                e.setCanceled(true);
                return;
            }
            if (p.grid.pressed(e.getMouseX() - s.getGuiLeft(), e.getMouseY() - s.getGuiTop())) {
                e.setCanceled(true);
                return;
            }
        }
    }

    static void dragged(ScreenEvent.MouseDragged.Pre e) {
        for (BackpackPanel p : PANELS) {
            if (e.getScreen() instanceof AbstractContainerScreen<?> s && p.grid.dragged(e.getMouseY() - s.getGuiTop())) {
                e.setCanceled(true);
            }
        }
    }

    static void released(ScreenEvent.MouseButtonReleased.Pre e) {
        for (BackpackPanel p : PANELS) {
            if (e.getScreen() instanceof AbstractContainerScreen<?> && p.grid.released()) {
                e.setCanceled(true);
            }
        }
    }

    static void outline(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + 1, OUTLINE);
        g.fill(x, y + h - 1, x + w, y + h, OUTLINE);
        g.fill(x, y, x + 1, y + h, OUTLINE);
        g.fill(x + w - 1, y, x + w, y + h, OUTLINE);
    }

    /** Padlock 9x10: shackle closed when locked, raised + open right post when not. */
    static void lock(GuiGraphics g, int x, int y, boolean locked) {
        int c = locked ? LOCKED : MUTED;
        int lift = locked ? 0 : 1;
        g.fill(x, y + 5, x + 9, y + 10, c);
        g.fill(x + 1, y + 1 - lift, x + 8, y + 2 - lift, c);
        g.fill(x + 1, y + 1 - lift, x + 2, y + 5, c);
        g.fill(x + 7, y + 1 - lift, x + 8, y + (locked ? 5 : 2), c);
    }

    static Component clip(Font font, Component text, int room) {
        if (font.width(text) <= room) {
            return text;
        }
        return Component.literal(font.plainSubstrByWidth(text.getString(), Math.max(0, room - font.width("..."))) + "...");
    }
}
