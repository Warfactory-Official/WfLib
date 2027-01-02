package com.wf.wflib.probe.client;

import com.wf.gemrender.ui.Canvas;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.probe.api.ProbeAction;
import com.wf.wflib.probe.ProbeJobPacket;
import java.util.Locale;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import com.wf.wflib.platform.ids.Ids;

/** Progress of the player's channelled action, under the crosshair; the reason it stopped, briefly. */
public final class ProbeJobOverlay implements LayeredDraw.Layer {

    private static final int BAR_WIDTH = 100;
    private static final int BAR_HEIGHT = 4;
    private static final int BELOW_CROSSHAIR = 14;
    private static final int NOTICE_TICKS = 40;
    static final ResourceLocation STOP =
            Ids.of(WFLib.MODID, "stop");

    @Nullable
    private static ProbeAction pending;
    @Nullable
    private static Component label;
    private static long startTick;
    private static int total;
    @Nullable
    private static Component notice;
    private static long noticeUntil;

    /** The row G just sent; its label titles the bar if the server starts it. */
    static void sent(ProbeAction action) {
        pending = action;
    }

    public static boolean running() {
        return label != null;
    }

    public static void accept(ProbeJobPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        long now = mc.level == null ? 0 : mc.level.getGameTime();
        if (packet.ticks() > 0) {
            label = pending != null && pending.id().equals(packet.action()) && pending.arg() == packet.arg()
                    ? pending.label() : Component.translatable("probe.wflib.job.working");
            startTick = now;
            total = packet.ticks();
            notice = null;
        } else {
            label = null;
            if (packet.ticks() < 0) {
                notice = packet.message();
                noticeUntil = now + NOTICE_TICKS;
            }
        }
        pending = null;
    }

    @Override
    public void render(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.options.hideGui) {
            return;
        }
        Font font = mc.font;
        float cx = graphics.guiWidth() / 2;
        int y = graphics.guiHeight() / 2 + BELOW_CROSSHAIR;
        long now = mc.level.getGameTime();
        if (label == null && (notice == null || now >= noticeUntil)) {
            return;
        }
        Canvas canvas = Canvas.shared().begin(graphics);
        try {
            draw(canvas, font, cx, y, now, delta.getGameTimeDeltaPartialTick(false));
        } finally {
            canvas.end();
        }
    }

    private static void draw(Canvas canvas, Font font, float cx, int y, long now, float partialTick) {
        ProbeTheme theme = ProbeTheme.current();
        if (label != null) {
            float t = Mth.clamp((now - startTick + partialTick) / total, 0, 1);
            centred(canvas, font, label, cx, y, theme.jobText());
            float x0 = cx - BAR_WIDTH / 2f;
            int by = y + font.lineHeight + 2;
            canvas.fill(x0 - 1, by - 1, x0 + BAR_WIDTH + 1, by + BAR_HEIGHT + 1, theme.jobTrack());
            canvas.fill(x0, by, x0 + Math.round(BAR_WIDTH * t), by + BAR_HEIGHT, theme.jobFill());
            float left = Math.max(0, total * (1 - t)) / 20.0f;
            centred(canvas, font, Component.translatable("probe.wflib.job.remaining",
                    String.format(Locale.ROOT, "%.1f", left)), cx, by + BAR_HEIGHT + 3, theme.jobNote());
        } else {
            centred(canvas, font, notice, cx, y, theme.alert());
        }
    }

    private static void centred(Canvas canvas, Font font, Component text, float cx, float y, int argb) {
        var sequence = text.getVisualOrderText();
        canvas.text(sequence, cx - font.width(sequence) / 2, y, argb, true);
    }
}
