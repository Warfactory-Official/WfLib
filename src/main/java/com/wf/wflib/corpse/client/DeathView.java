package com.wf.wflib.corpse.client;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.corpse.api.CorpseEntity;
import com.wf.wflib.corpse.api.client.OwnSight;
import com.wf.wflib.platform.gfx.ScreenPost;
import com.wf.wflib.platform.gui.BlankScreen;
import com.wf.wflib.platform.gui.HudPainter;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.ragdoll.api.client.RagdollView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleSupplier;

/**
 * Own sight, hearing and eyes from passing out to death: one state, so dying goes on from what a downed player already
 * sees. Death: eyes on the corpse's head, colour drains, black closes in; then the death screen out of the black.
 */
public final class DeathView {
    /** Seconds from a death on one's feet: colour gone; black starts, is shut. Less when already dim. */
    private static final float GREY = 2.0F, CLOSING = 0.6F, SHUT = 4.2F;
    /** Least closing time; black before the death screen; death screen out of the black. Seconds. */
    private static final float SHUT_LEAST = 1.4F, BLACK = 0.5F, SCREEN_IN = 0.9F;
    /** The kill message precedes the health that shows the player dead. Seconds. */
    private static final float UNSYNCED = 0.5F;
    /** Younger => logged in dead: no fall to show. Ticks. */
    private static final int LIVED = 40;
    /** Passing out: eyes shut this long, then half open. Seconds. */
    private static final float FAINT = 2.2F;
    /** Time constants, seconds. */
    private static final float SINK = 0.55F, WAKE = 1.1F;
    /** More shut => no HUD, no hand. */
    private static final float VEILED = 0.2F;
    private static final float BREATH = 0.05F, BREATH_SECONDS = 3.8F;

    private static final ScreenPost POST = new ScreenPost(Ids.of(WFLib.MODID, "shaders/post/wf_death.json"));
    private static DoubleSupplier depth = () -> OwnSight.AWAKE;
    private static final List<HudPainter> OVERLAYS = new ArrayList<>(List.of(HudPainter.CHAT));
    private static @Nullable LocalPlayer dead;
    private static long since, faintedAt, last;
    private static boolean down, lying;
    /** As shown; {@code from}: at death. */
    private static Look now = Look.CLEAR, from = Look.CLEAR;
    private static float breath;
    private static long screenAt;

    private record Look(float grey, float close, float blur, float deaf) {
        private static final Look CLEAR = new Look(0, 0, 0, 0), GONE = new Look(1, 1, 0.5F, 1), FAINTING = new Look(0.7F, 1, 1, 0.95F);

        private static Look lying(float depth) {
            return new Look(0.55F + 0.35F * depth, 0.45F + 0.35F * depth, 0.55F + 0.45F * depth, 0.6F + 0.3F * depth);
        }

        private Look toward(Look to, float g, float c, float b, float d) {
            return new Look(grey + (to.grey - grey) * g, close + (to.close - close) * c, blur + (to.blur - blur) * b, deaf + (to.deaf - deaf) * d);
        }
    }

    private DeathView() {
    }

    public static void downed(DoubleSupplier by) {
        depth = by;
    }

    public static void overlay(HudPainter overlay) {
        OVERLAYS.add(overlay);
    }

    /** Passed out, or died so: the eyes only move with the body. */
    public static boolean limp() {
        return down || active() && from.close > VEILED;
    }

    private static boolean veiled() {
        return down || active() || now.close > VEILED;
    }

    public static float shut() {
        return now.close;
    }

    static float deafness(Minecraft mc) {
        return now.deaf;
    }

    public static boolean active() {
        return dead != null && dead == Minecraft.getInstance().player && (dead.isDeadOrDying() || age() < UNSYNCED);
    }

    private static float age() {
        return seconds(since);
    }

    private static float seconds(long at) {
        return (System.nanoTime() - at) * 1.0e-9F;
    }

    private static float lead() {
        return CLOSING * (1 - from.close);
    }

    private static float closing() {
        return Math.max(SHUT_LEAST, (SHUT - CLOSING) * (1 - from.close));
    }

    static void onScreen(ScreenEvent.Opening e) {
        LocalPlayer self = Minecraft.getInstance().player;
        if (e.getNewScreen() instanceof DeathScreen screen && self != null && self != dead && self.tickCount >= LIVED) {
            dead = self;
            since = System.nanoTime();
            from = now;
            e.setNewScreen(new Falling(screen));
        }
    }

    static void onScreenDrawn(ScreenEvent.Render.Post e) {
        float t = seconds(screenAt) / SCREEN_IN;
        if (e.getScreen() instanceof DeathScreen && t < 1 && active()) {
            HudPainter.darken(e, (1 - t) * (1 - t));
        }
    }

    static void onGui(RenderGuiEvent.Pre e) {
        if (dead != null && !active()) {
            dead = null;
            RagdollView.follow(null, null);
        }
        float dt = Math.min(seconds(last), 0.1F);
        last = System.nanoTime();
        if (dead != null) {
            float t = age(), c = Math.clamp((t - lead()) / closing(), 0, 1);
            now = from.toward(Look.GONE, Math.clamp(t / GREY, 0, 1), c, c, c);
        } else {
            sink(dt);
        }
        wear();
        if (now.close + now.grey + now.blur > 0.01F) {
            POST.set("Grey", now.grey).set("Close", now.close).set("Blur", now.blur).apply();
        } else {
            POST.close();
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof Falling) {
            e.setCanceled(true);
        } else if (dead == null && veiled() && !e.isCanceled()) {
            e.setCanceled(true);
            HudPainter.paint(e, OVERLAYS);
        }
    }

    private static void sink(float dt) {
        float d = (float) depth.getAsDouble();
        boolean was = down;
        down = d >= 0;
        if (down && !was) {
            faintedAt = System.nanoTime();
            breath = 0;
        }
        Look to = !down ? Look.CLEAR : seconds(faintedAt) < FAINT ? Look.FAINTING : Look.lying(Math.min(d, 1));
        if (to != Look.CLEAR && to != Look.FAINTING) {
            breath += dt / BREATH_SECONDS * 2 * (float) Math.PI;
            to = new Look(to.grey, to.close + BREATH * (float) Math.sin(breath), to.blur, to.deaf);
        }
        float k = 1 - (float) Math.exp(-dt / (down ? SINK : WAKE));
        now = now.toward(to, k, k, k, k);
    }

    /** A downed player's eyes are on their own body, as they will be on the corpse. */
    private static void wear() {
        LocalPlayer self = Minecraft.getInstance().player;
        if (dead != null || self == null) {
            lying = false;
        } else if (lying != down) {
            lying = down;
            RagdollView.follow(down ? self : null, down ? self : null);
        }
    }

    static void onHand(RenderHandEvent e) {
        if (veiled()) {
            e.setCanceled(true);
        }
    }

    static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) {
        dead = null;
        down = lying = false;
        now = Look.CLEAR;
        RagdollView.follow(null, null);
        POST.close();
    }

    /** Own newest body; one seen for longer than this death is from an earlier one. */
    private static @Nullable CorpseEntity body(LocalPlayer self, int ticks) {
        CorpseEntity newest = null;
        for (Entity e : self.clientLevel.entitiesForRendering()) {
            if (e instanceof CorpseEntity c && c.tickCount <= ticks + 2 && (newest == null || c.getId() > newest.getId())
                    && c.owner().filter(self.getUUID()::equals).isPresent()) {
                newest = c;
            }
        }
        return newest;
    }

    private static final class Falling extends BlankScreen {
        private final Screen next;
        private int ticks;
        private boolean found;

        private Falling(Screen next) {
            this.next = next;
        }

        @Override
        public void tick() {
            if (!active()) {
                minecraft.setScreen(null);
                return;
            }
            ticks++;
            CorpseEntity body = found ? null : body(dead, ticks);
            if (body != null) {
                found = true;
                RagdollView.follow(dead, body);
            }
            if (age() >= lead() + closing() + BLACK) {
                screenAt = System.nanoTime();
                minecraft.setScreen(next);
            }
        }
    }
}
