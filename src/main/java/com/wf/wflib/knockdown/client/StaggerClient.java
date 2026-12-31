package com.wf.wflib.knockdown.client;

import com.wf.wflib.core.api.WFNetwork;
import com.wf.wflib.knockdown.StaggerPacket;
import com.wf.wflib.knockdown.StaggerRun;
import com.wf.wflib.ragdoll.api.Ragdolls;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/** Own player: the run moves the body, no movement input. Others: drawn over their streamed position. */
public final class StaggerClient {

    /** Others are drawn this far behind their newest position, ticks. */
    private static final int LERP = 2;
    /** Falling body: ticks for the server's verdict to arrive before control returns anyway. */
    private static final int VERDICT = 30;
    /** Share of the body's lean the view takes. */
    private static final float VIEW = 0.6F;

    private static final List<Waiting> WAITING = new ArrayList<>();
    private static int lost;

    private static final class Waiting {
        final StaggerPacket packet;
        int ticks = LERP;

        Waiting(StaggerPacket packet) {
            this.packet = packet;
        }
    }

    private StaggerClient() {
    }

    public static void start(StaggerPacket packet) {
        LocalPlayer self = Minecraft.getInstance().player;
        if (self == null) {
            return;
        }
        if (packet.id() != self.getId()) {
            WAITING.add(new Waiting(packet));
            return;
        }
        WFNetwork.sendToServer(new StaggerPacket.Begun(packet.shove()));
        self.setSprinting(false);
        lost = 0;
        shove(self, packet, new Vec3(self.getX() - self.xo, 0, self.getZ() - self.zo));
    }

    private static void shove(Player player, StaggerPacket packet, Vec3 moving) {
        StaggerRun.of(true).computeIfAbsent(player.getId(), k -> new StaggerRun(player, moving)).steps.shove(packet.x(), packet.z());
    }

    public static void onTick(ClientTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.isPaused()) {
            return;
        }
        WAITING.removeIf(w -> {
            if (--w.ticks > 0) {
                return false;
            }
            if (level.getEntity(w.packet.id()) instanceof Player p) {
                shove(p, w.packet, Vec3.ZERO);
            }
            return true;
        });
        for (Iterator<Map.Entry<Integer, StaggerRun>> it = StaggerRun.of(true).entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, StaggerRun> e = it.next();
            boolean on = level.getEntity(e.getKey()) instanceof Player p && p.isAlive() && !p.isPassenger() && !p.isInWater()
                    && !Ragdolls.active(p) && (p == mc.player ? drive(mc.player, e.getValue()) : e.getValue().glide());
            if (!on) {
                it.remove();
            }
        }
    }

    private static boolean drive(LocalPlayer self, StaggerRun run) {
        run.follow(self);
        if (!run.tick() || run.steps.lost() && ++lost > VERDICT) {
            return false;
        }
        if (!run.over()) {
            self.setDeltaMovement(run.steps.stepX(), self.getDeltaMovement().y, run.steps.stepZ());
        }
        return true;
    }

    private static @Nullable StaggerRun own() {
        LocalPlayer self = Minecraft.getInstance().player;
        return self == null ? null : StaggerRun.of(true).get(self.getId());
    }

    public static void onInput(MovementInputUpdateEvent event) {
        StaggerRun run = own();
        if (run == null || run.over()) {
            return;
        }
        Input in = event.getInput();
        in.forwardImpulse = 0.0F;
        in.leftImpulse = 0.0F;
        in.up = in.down = in.left = in.right = false;
        in.jumping = in.shiftKeyDown = false;
    }

    public static void onCamera(ViewportEvent.ComputeCameraAngles event) {
        StaggerRun run = own();
        if (run == null) {
            return;
        }
        float pt = (float) event.getPartialTick(), yaw = event.getYaw() * Mth.DEG_TO_RAD;
        double share = Math.toDegrees(VIEW * run.weight(pt)), x = run.steps.lean(0, pt) * share, z = run.steps.lean(1, pt) * share;
        event.setPitch((float) (event.getPitch() - Mth.sin(yaw) * x + Mth.cos(yaw) * z));
        event.setRoll((float) (event.getRoll() - Mth.cos(yaw) * x - Mth.sin(yaw) * z));
    }

    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        StaggerRun.of(true).clear();
        WAITING.clear();
    }
}
