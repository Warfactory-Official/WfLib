package com.wf.wflib.corpse.client;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.corpse.api.CorpseEntity;
import com.wf.wflib.platform.gfx.ScreenPost;
import com.wf.wflib.platform.gui.BlankScreen;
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

/** Own death: eyes on the corpse's head, colour drains, black closes in; then the death screen over black. */
public final class DeathView {
    /** Seconds from death: colour gone; black starts, is shut; death screen. */
    private static final float GREY = 2.0F, CLOSING = 0.6F, SHUT = 4.2F, END = 4.5F;
    /** The kill message precedes the health that shows the player dead. Seconds. */
    private static final float UNSYNCED = 0.5F;
    /** Younger => logged in dead: no fall to show. Ticks. */
    private static final int LIVED = 40;

    private static final ScreenPost POST = new ScreenPost(Ids.of(WFLib.MODID, "shaders/post/wf_death.json"));
    private static @Nullable LocalPlayer dead;
    private static long since;

    private DeathView() {
    }

    public static boolean active() {
        return dead != null && dead == Minecraft.getInstance().player && (dead.isDeadOrDying() || age() < UNSYNCED);
    }

    private static float age() {
        return (System.nanoTime() - since) * 1.0e-9F;
    }

    static void onScreen(ScreenEvent.Opening e) {
        LocalPlayer self = Minecraft.getInstance().player;
        if (e.getNewScreen() instanceof DeathScreen screen && self != null && self != dead && self.tickCount >= LIVED) {
            dead = self;
            since = System.nanoTime();
            e.setNewScreen(new Falling(screen));
        }
    }

    static void onGui(RenderGuiEvent.Pre e) {
        if (!active()) {
            if (dead != null) {
                clear();
            }
            return;
        }
        float t = age();
        POST.set("Grey", Math.clamp(t / GREY, 0, 1)).set("Close", Math.clamp((t - CLOSING) / (SHUT - CLOSING), 0, 1)).apply();
        if (Minecraft.getInstance().screen instanceof Falling) {
            e.setCanceled(true);
        }
    }

    static void onHand(RenderHandEvent e) {
        if (active()) {
            e.setCanceled(true);
        }
    }

    static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) {
        clear();
    }

    private static void clear() {
        dead = null;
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
            if (age() >= END) {
                minecraft.setScreen(next);
            }
        }
    }
}
