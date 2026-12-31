package com.wf.wflib.knockdown;

import com.mojang.logging.LogUtils;
import com.wf.ahf.stance.AhfStance;
import com.wf.wflib.core.api.Clientless;
import com.wf.wflib.core.api.WFNetwork;
import com.wf.wflib.platform.world.Actors;
import com.wf.wflib.ragdoll.api.Ragdolls;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * One player's recovery steps on the server. The owner's client moves the body and reports nothing about the run; its
 * moves are held against this copy. Bodies without a client are moved here.
 */
final class StaggerServer {

    private static final Logger LOGGER = LogUtils.getLogger();
    /** Shove waits this long for the feet to touch down / for the victim's answer, ticks. */
    private static final int LANDING = 10, ANSWER = 20;
    /** Moves still on their way when the run ends, ticks. */
    private static final int GRACE = 5;
    /** Share of the run's way missing: made up for at once; let pass; summed over runs until made up for. */
    private static final double MISSING = 0.6, SLACK = 0.2, DEBT = 1.0;
    /** Off the run when it ends, runs shorter than this are not measured, one tick's move that is no walking; blocks. */
    private static final double STRAY = 1.0, SHORT = 0.25, JUMP = 3.0;
    private static final double DEBT_FADES = 0.9995;

    private static final class Shove {
        final double x, z;
        int number, age;

        Shove(double x, double z) {
            this.x = x;
            this.z = z;
        }
    }

    private final ServerPlayer player;
    private final boolean puppet;
    private final List<Shove> landing = new ArrayList<>(), sent = new ArrayList<>();
    private int shoves;
    private StaggerRun run;
    private Vec3 start, last;
    /** Furthest the owner got the run's way, blocks. */
    private double best;
    private double strayed, debt;
    private int after = -1;
    /** Something else moved or held the body. */
    private boolean disturbed;

    StaggerServer(ServerPlayer player) {
        this.player = player;
        puppet = player instanceof FakePlayer || player instanceof Clientless;
    }

    void shove(double x, double z) {
        landing.add(new Shove(x, z));
    }

    void disturb() {
        disturbed = true;
    }

    boolean idle() {
        return run == null && landing.isEmpty() && sent.isEmpty() && debt < 0.05;
    }

    void begun(int number) {
        for (Iterator<Shove> it = sent.iterator(); it.hasNext(); ) {
            Shove s = it.next();
            if (s.number == number) {
                it.remove();
                apply(s);
                return;
            }
        }
    }

    private boolean stands() {
        return !KnockdownServer.exempt(player) && !player.isInWater() && !player.onClimbable() && !Ragdolls.active(player)
                && !AhfStance.posture(player).lying();
    }

    /** True: the feet did not catch the body, it goes over now. */
    boolean tick() {
        debt *= DEBT_FADES;
        if (!stands()) {
            cancel();
            return false;
        }
        if (player.onGround() || run != null) {
            for (Shove s : landing) {
                s.number = ++shoves;
                s.age = 0;
                if (puppet) {
                    apply(s);
                } else {
                    sent.add(s);
                    WFNetwork.sendToPlayer(player, new StaggerPacket(player.getId(), (float) s.x, (float) s.z, s.number));
                }
            }
            landing.clear();
        }
        landing.removeIf(s -> ++s.age > LANDING);
        for (Iterator<Shove> it = sent.iterator(); it.hasNext(); ) {
            Shove s = it.next();
            if (++s.age > ANSWER) {
                it.remove();
                apply(s);
            }
        }
        if (run == null) {
            return false;
        }
        if (puppet) {
            drive();
        } else {
            watch();
        }
        if (run != null && run.steps.lost()) {
            Steps s = run.steps;
            Ragdolls.toppled(player, s.floor(), CartTable.HEIGHT, s.speed(0), s.speed(1));
            return true;
        }
        return false;
    }

    private void apply(Shove s) {
        if (!stands()) {
            return;
        }
        if (run == null || after >= 0) {
            run = new StaggerRun(player, puppet ? Vec3.ZERO : Actors.movement(player));
            StaggerRun.of(false).put(player.getId(), run);
            start = last = player.position();
            best = strayed = 0;
            after = -1;
            disturbed = false;
        }
        run.steps.shove(s.x, s.z);
        PacketDistributor.sendToPlayersTrackingEntity(player, new StaggerPacket(player.getId(), (float) s.x, (float) s.z, 0));
    }

    private void drive() {
        run.follow(player);
        if (!run.tick()) {
            end();
        } else if (!run.over()) {
            player.setDeltaMovement(0, player.getDeltaMovement().y, 0);
            player.move(MoverType.SELF, new Vec3(run.steps.stepX(), -0.1, run.steps.stepZ()));
            if (player instanceof Clientless body) {
                body.letGo();
            }
        }
    }

    private void watch() {
        Vec3 at = player.position();
        disturbed |= at.distanceToSqr(last) > JUMP * JUMP || !player.level().getEntities(player, player.getBoundingBox().inflate(1),
                e -> !(e instanceof LivingEntity) && e.getBbWidth() > 1).isEmpty();
        last = at;
        if (after < 0 && !run.glide()) {
            end();
            return;
        }
        double x = run.steps.x() - start.x, z = run.steps.z() - start.z, way = Math.hypot(x, z);
        if (way > 0) {
            best = Math.max(best, ((at.x - start.x) * x + (at.z - start.z) * z) / way);
        }
        if (run.over() && after < 0) {
            after = 0;
            strayed = Math.hypot(at.x - run.steps.x(), at.z - run.steps.z());
        }
        if (after >= 0 && ++after > GRACE) {
            settle(way);
            end();
        }
    }

    private void settle(double way) {
        double missing = 1 - Math.min(1, best / way);
        if (disturbed || way < SHORT) {
            return;
        }
        debt += Math.max(0, missing - SLACK);
        if (missing < MISSING && strayed < STRAY && debt < DEBT) {
            return;
        }
        LOGGER.info("{} did not stagger: {} of the way missing, {} blocks off, {} owed", player.getScoreboardName(),
                missing, strayed, debt);
        debt = 0;
        player.connection.teleport(run.steps.x(), run.steps.floor(), run.steps.z(), player.getYRot(), player.getXRot(),
                RelativeMovement.ROTATION);
    }

    private void end() {
        StaggerRun.of(false).remove(player.getId());
        run = null;
        after = -1;
    }

    void cancel() {
        landing.clear();
        sent.clear();
        if (run != null) {
            end();
        }
    }
}
