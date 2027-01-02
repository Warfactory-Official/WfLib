package com.wf.wflib.emote.client;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.ui.api.RadialScreen;
import com.wf.wflib.ui.api.Signals;
import com.wf.wflib.ui.api.Subject;
import com.wf.wflib.ui.api.UiContext;
import com.wf.wflib.ui.api.UiLayouts;
import com.wf.wflib.ui.api.WidgetDef;
import com.wf.wflib.ui.api.input.RadialPick;
import com.wf.wflib.ui.api.widget.Item;
import com.wf.wflib.ui.api.widget.Point;
import com.wf.wflib.ui.api.widget.Radial;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

import static com.wf.wflib.ui.api.Ui.*;

/** Hold the key and let go over an emote, or tap it and click one. */
final class EmoteWheel {
    private static final ResourceLocation LAYOUT = Ids.of(WFLib.MODID, "emote_wheel");
    private static final int PAGE = 8;
    private static final RadialPick PICK = new RadialPick();

    /** @param emote null: next page */
    private record Slot(@Nullable ResourceLocation emote, String name, ItemStack icon) {
    }

    private record Menu(List<Slot> slots) {
        String hovered() {
            int i = PICK.hovered;
            return i < 0 || i >= slots.size() ? "" : slots.get(i).name;
        }
    }

    private static final Subject<Slot> SLOT = Subject.register("emote_slot", Slot.class);
    private static final Subject<Menu> MENU = Subject.register("emote_menu", Menu.class);

    private EmoteWheel() {
    }

    static void register() {
        Signals.items(MENU, "slots", Menu::slots, SLOT);
        Signals.text(MENU, "name", 64, Menu::hovered);
        WidgetDef cell = new Item(e -> ((Slot) e).icon, 30, false);
        WidgetDef idle = text("{tr:gui.wflib.emote}", "#FFC8C8C0", true, "1");
        UiLayouts.register(layout(LAYOUT, stack(
                place("ui.width / 2", "ui.height / 2", Point.CENTER,
                        new Radial("emote_menu.slots", 42, 95, 2F, 5.5F, "#98101410", "#E04A5448", PICK, cell, null, idle)),
                place("ui.width / 2", "ui.height / 2 + 110", Point.TOP, text("{emote_menu.name}", "#FFF2F2EA", true, "1.1")))));
    }

    static void open(int page) {
        List<EmoteClient.Offered> all = EmoteClient.offered();
        boolean paged = all.size() > PAGE;
        int per = paged ? PAGE - 1 : PAGE;
        List<Slot> slots = new ArrayList<>();
        all.stream().skip((long) page * per).limit(per).forEach(e -> slots.add(new Slot(e.id(), e.name(), e.icon())));
        if (paged) {
            slots.add(new Slot(null, Component.translatable("gui.wflib.emote.more").getString(), new ItemStack(Items.ARROW)));
        }
        Menu menu = new Menu(slots);
        UiContext context = subject -> subject == MENU ? menu : null;
        RadialScreen.open(UiLayouts.get(LAYOUT), context, Component.translatable("gui.wflib.emote"), PICK,
                page == 0 ? EmoteClient.WHEEL : null, i -> {
                    ResourceLocation emote = slots.get(i).emote;
                    if (emote != null) {
                        EmoteClient.ask(emote);
                    } else {
                        open((page + 1) * per < all.size() ? page + 1 : 0);
                    }
                });
    }
}
