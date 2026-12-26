package com.wf.wflib.build.plan.client;

import com.wf.wflib.build.BuildSystem;
import com.wf.wflib.build.api.BlueprintFormat.BlueprintException;
import com.wf.wflib.build.plan.BlueprintActionPacket;
import com.wf.wflib.build.plan.BlueprintActionPacket.Op;
import com.wf.wflib.build.plan.BlueprintArea;
import com.wf.wflib.build.plan.BlueprintCode;
import com.wf.wflib.build.plan.BlueprintConfig;
import com.wf.wflib.build.plan.BlueprintItem;
import com.wf.wflib.build.plan.BlueprintRef;
import com.wf.wflib.build.plan.BlueprintSpot;
import com.wf.wflib.build.plan.BlueprintViewPacket;
import com.wf.wflib.core.api.WFNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Blank blueprint: trim the area, save it or paste a code. Written: its materials, and its code to share. */
public final class BlueprintScreen extends Screen {

    static final int WIDTH = 220;
    static final int HEIGHT = 192;
    private static final int BUTTONS = 162;
    private static final int SITE = 108;
    private static final int COLUMNS = 9;
    private static final int PAPER = 0xFF1B325D;
    private static final int GRID = 0x30A8C4F0;
    private static final int FAINT = 0xFF7F9CCB;
    private static final int LINE = 0xFFA8C4F0;
    private static final int TEXT = 0xFFE4ECF8;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int WASH = 0x40FFFFFF;
    private static final int WARN = 0xFFFFD27A;

    private BlueprintViewPacket view;
    private Component message;
    private String name = "";
    private boolean written;
    private final List<InkButton> site = new ArrayList<>();
    private InkButton save;
    private int left;
    private int top;

    BlueprintScreen(BlueprintViewPacket view) {
        super(Component.translatable("item.wflib.building_blueprint"));
        this.view = view;
        this.message = view.message();
    }

    InteractionHand hand() {
        return view.hand();
    }

    int left() {
        return left;
    }

    int top() {
        return top;
    }

    void show(BlueprintViewPacket packet) {
        view = packet;
        message = packet.message();
    }

    private ItemStack stack() {
        return minecraft.player.getItemInHand(view.hand());
    }

    private void send(Op op, int arg, String text, byte[] code) {
        WFNetwork.sendToServer(new BlueprintActionPacket(view.hand(), op, arg, text, code));
    }

    private InkButton button(String key, int x, int y, int width, Runnable press) {
        return addRenderableWidget(new InkButton(left + x, top + y, width, 20, Component.translatable(key), press));
    }

    @Override
    protected void init() {
        left = (width - WIDTH) / 2;
        top = (height - HEIGHT) / 2;
        written = stack().has(BuildSystem.BLUEPRINT);
        if (written) {
            button("wflib.blueprint.copy", 10, BUTTONS, 98, () -> send(Op.COPY, 0, "", new byte[0]));
            button("wflib.blueprint.erase", 112, BUTTONS, 98, () -> send(Op.ERASE, 0, "", new byte[0]));
            site.clear();
            site.add(addRenderableWidget(new InkButton(left + 10, top + SITE, 44, 16, Component.translatable("wflib.blueprint.turn"),
                    () -> send(Op.TURN, 0, "", new byte[0]))));
            for (Direction.Axis axis : Direction.Axis.values()) {
                Direction way = Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE);
                for (int out = 0; out < 2; out++) {
                    int arg = way.ordinal() * 2 + out;
                    site.add(addRenderableWidget(stepper(left + axisX(axis) + 10 + out * 18, top + SITE, out, Op.MOVE, arg)));
                }
            }
            return;
        }
        EditBox box = new EditBox(font, left + 12, top + 31, 196, 10, Component.translatable("wflib.blueprint.name"));
        box.setMaxLength(BlueprintCode.MAX_NAME);
        box.setBordered(false);
        box.setTextColor(TEXT);
        box.setHint(Component.translatable("wflib.blueprint.name").withColor(FAINT));
        box.setValue(name);
        box.setResponder(text -> name = text);
        addRenderableWidget(box);
        for (Direction face : Direction.values()) {
            int x = left + 10 + face.ordinal() % 2 * 102;
            int y = top + 66 + face.ordinal() / 2 * 18;
            for (int out = 0; out < 2; out++) {
                int arg = face.ordinal() * 2 + out;
                addRenderableWidget(stepper(x + 62 + out * 18, y, out, Op.RESIZE, arg));
            }
        }
        save = button("wflib.blueprint.save", 10, BUTTONS, 98, () -> send(Op.SCAN, 0, name, new byte[0]));
        button("wflib.blueprint.paste", 112, BUTTONS, 98, this::paste);
    }

    private InkButton stepper(int x, int y, int out, Op op, int arg) {
        return new InkButton(x, y, 16, 16, Component.literal(out == 0 ? "-" : "+"),
                () -> send(op, hasShiftDown() ? arg + BlueprintActionPacket.BIG : arg, "", new byte[0]));
    }

    private static int axisX(Direction.Axis axis) {
        return 64 + axis.ordinal() * 51;
    }

    private void paste() {
        try {
            byte[] code = BlueprintCode.fromText(minecraft.keyboardHandler.getClipboard(), BlueprintConfig.limits());
            BlueprintCode.decode(code, BlueprintConfig.limits());
            send(Op.PASTE, 0, "", code);
        } catch (BlueprintException e) {
            message = Component.literal(e.getMessage());
        }
    }

    @Override
    public void tick() {
        if (!stack().is(BuildSystem.BLUEPRINT_ITEM.get())) {
            onClose();
        } else if (written != stack().has(BuildSystem.BLUEPRINT)) {
            rebuildWidgets();
        } else if (!written) {
            BlueprintArea area = stack().get(BuildSystem.AREA);
            save.active = area != null && area.closed();
        } else {
            site.forEach(button -> button.active = stack().has(BuildSystem.SPOT));
        }
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
    }

    /** Hands not drawn (third person, hidden GUI) => flat in the window. */
    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        if (!BlueprintSheet.drawn()) {
            paint(graphics, mouseX, mouseY, partial);
        }
        for (int i = 0; i < view.bill().size(); i++) {
            int x = materialX(i);
            int y = materialY(i);
            if (mouseX >= x && mouseX < x + 16 && mouseY >= y && mouseY < y + 16) {
                BlueprintViewPacket.Material material = view.bill().get(i);
                setTooltipForNextRenderPass(Component.literal(material.count() + " x ").append(new ItemStack(material.item()).getHoverName()));
            }
        }
    }

    void paint(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        int from = left - BlueprintSheet.TAIL;
        int to = left + WIDTH + BlueprintSheet.TAIL;
        graphics.fill(from, top, to, top + HEIGHT, PAPER);
        for (int x = left - BlueprintSheet.TAIL / 10 * 10; x < to; x += 10) {
            graphics.fill(x, top, x + 1, top + HEIGHT, GRID);
        }
        for (int y = 10; y < HEIGHT; y += 10) {
            graphics.fill(from, top + y, to, top + y + 1, GRID);
        }
        graphics.renderOutline(left + 4, top + 4, WIDTH - 8, HEIGHT - 8, LINE);
        graphics.hLine(left + 4, left + WIDTH - 5, top + 22, LINE);
        for (GuiEventListener child : children()) {
            if (child instanceof Renderable widget) {
                widget.render(graphics, mouseX, mouseY, partial);
            }
        }
        graphics.drawString(font, written ? stack().getHoverName() : title, left + 10, top + 9, TEXT);
        BlueprintRef ref = stack().get(BuildSystem.BLUEPRINT);
        if (ref != null) {
            graphics.drawString(font, BlueprintItem.size(ref), left + 10, top + 28, LINE);
            materials(graphics);
            BlueprintSpot spot = stack().get(BuildSystem.SPOT);
            graphics.drawString(font, spot == null ? Component.translatable("wflib.blueprint.no_spot") : BlueprintItem.place(spot),
                    left + 10, top + SITE - 12, LINE);
            for (Direction.Axis axis : Direction.Axis.values()) {
                graphics.drawString(font, axis.getName().toUpperCase(Locale.ROOT), left + axisX(axis), top + SITE + 4, spot == null ? FAINT : TEXT);
            }
        } else {
            graphics.hLine(left + 10, left + WIDTH - 11, top + 42, getFocused() instanceof EditBox ? TEXT : FAINT);
            area(graphics);
        }
        graphics.drawWordWrap(font, message, left + 10, top + 136, WIDTH - 20, WARN);
    }

    private void area(GuiGraphics graphics) {
        BlueprintArea area = stack().get(BuildSystem.AREA);
        Component line = Component.translatable("wflib.blueprint.no_area");
        if (area != null && area.closed()) {
            BoundingBox box = area.box();
            line = Component.translatable("wflib.blueprint.area", box.getXSpan(), box.getYSpan(), box.getZSpan());
        }
        graphics.drawString(font, line, left + 10, top + 52, LINE);
        for (Direction face : Direction.values()) {
            graphics.drawString(font, Component.translatable("wflib.blueprint.face." + face.getName()),
                    left + 10 + face.ordinal() % 2 * 102, top + 70 + face.ordinal() / 2 * 18, TEXT);
        }
    }

    private void materials(GuiGraphics graphics) {
        for (int i = 0; i < view.bill().size(); i++) {
            BlueprintViewPacket.Material material = view.bill().get(i);
            int x = materialX(i);
            int y = materialY(i);
            ItemStack icon = new ItemStack(material.item());
            graphics.renderOutline(x - 2, y - 2, 20, 20, FAINT);
            graphics.renderItem(icon, x, y);
            graphics.renderItemDecorations(font, icon, x, y, amount(material.count()));
        }
        int more = view.kinds() - view.bill().size();
        if (more > 0) {
            graphics.drawString(font, Component.translatable("wflib.blueprint.more", more), left + WIDTH - 10 - font.width(Component.translatable("wflib.blueprint.more", more)), top + 9, LINE);
        }
    }

    private int materialX(int i) {
        return left + 12 + i % COLUMNS * 22;
    }

    private int materialY(int i) {
        return top + 43 + i / COLUMNS * 22;
    }

    private static String amount(int count) {
        return count < 1000 ? Integer.toString(count) : count < 1_000_000 ? count / 1000 + "k" : count / 1_000_000 + "M";
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static final class InkButton extends AbstractButton {
        private final Runnable press;

        InkButton(int x, int y, int width, int height, Component label, Runnable press) {
            super(x, y, width, height, label);
            this.press = press;
        }

        @Override
        public void onPress() {
            press.run();
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
            Minecraft mc = Minecraft.getInstance();
            int ink = active ? WHITE : FAINT;
            if (active && (isHovered() || isFocused() && mc.getLastInputType().isKeyboard())) {
                graphics.fill(getX() + 1, getY() + 1, getX() + width - 1, getY() + height - 1, WASH);
            }
            graphics.renderOutline(getX(), getY(), width, height, ink);
            graphics.drawString(mc.font, getMessage(), getX() + (width - mc.font.width(getMessage()) + 1) / 2, getY() + (height - 8) / 2, ink, false);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
