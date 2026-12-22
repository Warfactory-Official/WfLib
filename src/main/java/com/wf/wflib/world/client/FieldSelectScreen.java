package com.wf.wflib.world.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** Density field picker: router targets + registry functions, substring filter. */
/** Filterable id list; choosing returns to parent. */
public final class FieldSelectScreen extends Screen {

    private final Screen parent;
    private final List<String> ids;
    private final String current;
    private final Consumer<String> pick;
    private EditBox filter;
    private FieldList list;

    FieldSelectScreen(Screen parent, List<String> ids, String current, Consumer<String> pick) {
        this(Component.literal("Density field"), parent, ids, current, pick);
    }

    public FieldSelectScreen(Component title, Screen parent, List<String> ids, String current, Consumer<String> pick) {
        super(title);
        this.parent = parent;
        this.ids = ids;
        this.current = current;
        this.pick = pick;
    }

    @Override
    protected void init() {
        filter = addRenderableWidget(new EditBox(font, width / 2 - 150, 8, 300, 18, Component.literal("filter")));
        filter.setHint(Component.literal("filter"));
        filter.setResponder(s -> list.refill(s));
        list = addRenderableWidget(new FieldList(minecraft, width, height - 64, 32, 14));
        list.refill("");
        addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> onClose())
                .bounds(width / 2 - 50, height - 26, 100, 20).build());
        setInitialFocus(filter);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    private void choose(String id) {
        pick.accept(id);
        onClose();
    }

    private final class FieldList extends ObjectSelectionList<FieldList.Row> {

        FieldList(Minecraft mc, int w, int h, int y, int itemHeight) {
            super(mc, w, h, y, itemHeight);
        }

        void refill(String text) {
            String q = text.toLowerCase(Locale.ROOT);
            clearEntries();
            for (String id : ids) {
                if (q.isEmpty() || id.contains(q)) {
                    Row row = new Row(id);
                    addEntry(row);
                    if (id.equals(current)) {
                        setSelected(row);
                    }
                }
            }
            setScrollAmount(0);
        }

        @Override
        public int getRowWidth() {
            return 360;
        }

        final class Row extends ObjectSelectionList.Entry<Row> {

            final String id;

            Row(String id) {
                this.id = id;
            }

            @Override
            public Component getNarration() {
                return Component.literal(id);
            }

            @Override
            public void render(GuiGraphics g, int index, int top, int left, int w, int h, int mouseX, int mouseY,
                    boolean hovered, float partialTick) {
                g.drawString(font, id, left + 2, top + 2, id.equals(current) ? 0xFFFFD060 : 0xFFFFFFFF, false);
            }

            @Override
            public boolean mouseClicked(double mouseX, double mouseY, int button) {
                choose(id);
                return true;
            }
        }
    }
}
